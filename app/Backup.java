package local.kame.cinema;

import android.app.*;
import android.content.*;
import android.net.Uri;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Storage Access Framework is optional. All four profiles also work without a file picker. */
final class Backup {
  private static final int EXPORT = 232, IMPORT = 233, LIGHT = 234, SINGLE = 235;
  // A restore already under way must finish even if Android recreates Home.
  private static final ExecutorService io = Executors.newSingleThreadExecutor();
  private static volatile int restored;
  private final int initialRevision = restored;
  private final Home home;
  private AlertDialog dialog;
  private Runnable deferredResult;
  private int generation;
  private boolean busy, closed, writing, needsRecovery, corruptJournal;

  Backup(Home home) {
    this.home = home;
  }

  static final class PrivateFiles implements BackupStore.Files {
    final File dir;

    PrivateFiles(File dir) {
      this.dir = dir;
    }

    File file(String name) {
      return new File(dir, "kame23-" + name + ".kame");
    }

    public boolean exists(String name) {
      File f = file(name);
      return f.exists() || new File(f.getPath() + ".bak").exists();
    }

    public byte[] get(String name) throws IOException {
      recoverLegacy(name);
      try (InputStream input = new FileInputStream(file(name))) {
        return BackupStore.read(input);
      }
    }

    public void put(String name, byte[] bytes) throws IOException {
      // The I/O queue is serial. Do not publish even a first copy before readback.
      String writeTo = "pending-write";
      try (FileOutputStream output = new FileOutputStream(file(writeTo))) {
        output.write(bytes);
        output.getFD().sync();
      }
      if (!Arrays.equals(bytes, get(writeTo))) throw new IOException("Copie incomplète");
      move(writeTo, name);
    }

    private void replace(File from, File to) throws IOException {
      Files.move(
          from.toPath(),
          to.toPath(),
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING);
    }

    private void recoverLegacy(String name) throws IOException {
      // Older versions of Android AtomicFile prefer .bak after an interruption.
      File legacy = new File(file(name).getPath() + ".bak");
      if (legacy.exists()) replace(legacy, file(name));
    }

    public void move(String from, String to) throws IOException {
      recoverLegacy(from);
      recoverLegacy(to);
      replace(file(from), file(to));
    }

    public void copy(String from, String to) throws IOException {
      // A damaged journal can exceed the parser limit. Copy without buffering it all in RAM.
      recoverLegacy(from);
      String temp = "damaged-write";
      try (InputStream input = new FileInputStream(file(from));
          FileOutputStream output = new FileOutputStream(file(temp))) {
        byte[] buffer = new byte[8192];
        for (int n; (n = input.read(buffer)) != -1; ) output.write(buffer, 0, n);
        output.getFD().sync();
      }
      move(temp, to);
    }

    public void remove(String name) throws IOException {
      recoverLegacy(name);
      Files.deleteIfExists(file(name).toPath());
      if (exists(name)) throw new IOException("Journal encore présent");
    }
  }

  private PrivateFiles files() {
    File dir = home.getFilesDir();
    if (dir == null) throw new IllegalStateException();
    return new PrivateFiles(dir);
  }

  private BackupStore store() {
    SharedPreferences[] prefs = new SharedPreferences[HomeLayout.PROFILES];
    for (int i = 0; i < prefs.length; i++)
      prefs[i] = home.getSharedPreferences(HomeLayout.file(i), Context.MODE_PRIVATE);
    return new BackupStore(files(), prefs);
  }

  boolean restoring() {
    return writing || needsRecovery;
  }

  boolean retryNeeded() {
    return needsRecovery && !busy;
  }

  void pause() {
    generation++;
    if (!busy) dismiss();
  }

  void close() {
    closed = true;
    deferredResult = null;
    dismiss();
  }

  private void dismiss() {
    if (dialog != null) dialog.dismiss();
    dialog = null;
  }

  private void show(AlertDialog.Builder builder) {
    dismiss();
    if (!closed && !home.isFinishing() && !home.isDestroyed()) dialog = builder.show();
  }

  private void confirm(String title, String detail, String action, Runnable yes) {
    show(
        new AlertDialog.Builder(home)
            .setTitle(title)
            .setMessage(detail)
            .setNegativeButton("Annuler", null)
            .setPositiveButton(action, (d, which) -> yes.run()));
  }

  private <T> void run(String message, boolean restore, Callable<T> job, Consumer<T> done) {
    if (busy || closed) return;
    busy = true;
    writing = restore;
    int current = generation;
    if (message != null)
      show(
          new AlertDialog.Builder(home)
              .setTitle("Sauvegardes KAME")
              .setMessage(message)
              .setCancelable(false));
    io.execute(
        () -> {
          try {
            T value = job.call();
            home.runOnUiThread(
                () -> {
                  if (closed) return;
                  busy = writing = false;
                  if (restore) needsRecovery = corruptJournal = false;
                  dismiss();
                  if (current == generation || restore) done.accept(value);
                  Runnable deferred = deferredResult;
                  deferredResult = null;
                  if (deferred != null && current == generation) deferred.run();
                });
          } catch (Exception failure) {
            boolean pending;
            try {
              pending = files().exists(BackupStore.PENDING);
            } catch (RuntimeException unavailable) {
              pending = restore;
            }
            boolean retry = pending;
            home.runOnUiThread(
                () -> {
                  if (closed) return;
                  busy = writing = false;
                  needsRecovery = retry;
                  if (failure instanceof BackupStore.BadJournal) corruptJournal = true;
                  if (!retry) corruptJournal = false;
                  deferredResult = null;
                  dismiss();
                  home.screen.invalidate();
                  if (failure instanceof BackupStore.Limit) home.toast(failure.getMessage());
                  else if (retry && corruptJournal)
                    home.toast("Journal illisible. Appuie sur OK pour choisir une solution.");
                  else if (retry)
                    home.toast("Récupération en attente. Appuie sur OK pour voir les options.");
                  else if (restore)
                    home.toast("Restauration impossible. Vérifie la copie et l’espace disponible.");
                  else if (failure instanceof FileNotFoundException)
                    home.toast("Aucune copie disponible à cet emplacement.");
                  else
                    home.toast(
                        "Échec de la copie. Vérifie le fichier KAME et l’espace disponible.");
                });
          }
        });
  }

  void recoverIfNeeded() {
    run(
        null,
        true,
        () -> {
          if (!files().exists(BackupStore.PENDING)) return false;
          store().recover();
          restored++;
          return true;
        },
        recovered -> {
          if (recovered || restored != initialRevision) home.afterRestore();
          if (recovered) home.toast("Les réglages précédant l’interruption ont été récupérés.");
        });
  }

  private void menu(String title, String[] choices, java.util.function.IntConsumer action) {
    show(
        new AlertDialog.Builder(home)
            .setTitle(title)
            .setItems(choices, (dialog, index) -> action.accept(index))
            .setNegativeButton("Fermer", null));
  }

  private static String date(long time) {
    return new SimpleDateFormat("dd/MM/yyyy 'à' HH:mm:ss", Locale.FRANCE).format(new Date(time));
  }

  void open() {
    if (busy || closed) return;
    if (needsRecovery) {
      recovery();
      return;
    }
    menu(
        "Sauvegardes KAME",
        new String[] {
          "Sauvegarder sur cette TV",
          "Restaurer une copie de cette TV",
          "Annuler la dernière restauration",
          "Exporter vers un fichier…",
          "Importer depuis un fichier…"
        },
        choice -> {
          switch (choice) {
            case 0:
              saveLocal();
              break;
            case 1:
              localCopies();
              break;
            case 2:
              preview(() -> files().get(BackupStore.UNDO), true);
              break;
            case 3:
              exports();
              break;
            case 4:
              pick(IMPORT);
              break;
          }
        });
  }

  private void recovery() {
    String[] choices =
        corruptJournal
            ? new String[] {
              "Réessayer la récupération",
              "Ouvrir les réglages Android",
              "Restaurer une copie de cette TV",
              "Isoler le journal et garder les réglages actuels"
            }
            : new String[] {"Réessayer la récupération", "Ouvrir les réglages Android"};
    menu(
        corruptJournal ? "Journal illisible" : "Récupération interrompue",
        choices,
        index -> {
          if (index == 0) recoverIfNeeded();
          else if (index == 1) {
            try {
              home.startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
            } catch (RuntimeException unavailable) {
              home.toast("Réglages Android indisponibles.");
            }
          } else if (index == 2) localCopies();
          else
            confirm(
                "Garder les réglages actuels ?",
                "Une restauration interrompue peut avoir laissé des profils incomplets. Le journal"
                    + " illisible sera conservé à part. Tu pourras ensuite importer un fichier ou"
                    + " utiliser une copie de cette TV.",
                "Garder",
                () ->
                    run(
                        "Mise à l’écart du journal…",
                        true,
                        () -> {
                          store().quarantine();
                          restored++;
                          return true;
                        },
                        ok -> {
                          home.afterRestore();
                          home.toast("Journal isolé. Vérifie les quatre profils.");
                        }));
        });
  }

  private void saveLocal() {
    confirm(
        "Sauvegarder les quatre profils ?",
        "KAME garde deux copies privées sur cette TV et remplace la plus ancienne. Elles"
            + " contiennent aussi les historiques locaux et seront supprimées à la"
            + " désinstallation.",
        "Sauvegarder",
        () ->
            run(
                "Sauvegarde en cours…",
                false,
                () -> store().saveQuick(),
                time -> home.toast("Copie vérifiée • " + date(time))));
  }

  private void localCopies() {
    run(
        "Vérification des copies…",
        false,
        () -> {
          BackupStore s = store();
          return new long[] {s.date(BackupStore.QUICK), s.date(BackupStore.SECOND)};
        },
        times -> {
          String[] names = {BackupStore.QUICK, BackupStore.SECOND};
          int first = times[0] >= times[1] ? 0 : 1;
          String[] labels = new String[2];
          for (int i = 0; i < 2; i++) {
            long time = times[first ^ i];
            labels[i] =
                time < 0
                    ? "Copie illisible"
                    : time == 0
                        ? "Emplacement libre"
                        : (i == 0 ? "Dernière copie • " : "Copie précédente • ") + date(time);
          }
          menu(
              "Copies privées sur cette TV",
              labels,
              index -> {
                int selected = first ^ index;
                if (times[selected] <= 0) {
                  home.toast(
                      times[selected] < 0
                          ? "Copie endommagée. Essaie l’autre copie."
                          : "Aucune copie à cet emplacement.");
                } else preview(() -> files().get(names[selected]), false);
              });
        });
  }

  private void preview(Callable<byte[]> source, boolean undo) {
    run(
        "Vérification de la copie…",
        false,
        () -> BackupStore.decode(source.call()),
        snapshot -> {
          if (undo || needsRecovery) {
            if (needsRecovery && (snapshot.scope != BackupStore.ALL || snapshot.light)) {
              home.toast("Choisis une copie complète des quatre profils.");
              return;
            }
            confirmRestore(snapshot, undo);
          } else if (snapshot.scope != BackupStore.ALL) {
            destination(snapshot, snapshot.scope);
          } else {
            String[] options = new String[HomeLayout.PROFILES + 1];
            options[0] = "Les quatre profils et les options communes";
            for (int i = 0; i < HomeLayout.PROFILES; i++)
              options[i + 1] = "Un profil • " + snapshot.name(i);
            menu(
                "Copie du " + date(snapshot.time),
                options,
                choice -> {
                  if (choice == 0) confirmRestore(snapshot, false);
                  else destination(snapshot, choice - 1);
                });
          }
        });
  }

  private void destination(BackupStore.Snapshot snapshot, int source) {
    String[] names = new String[HomeLayout.PROFILES];
    for (int i = 0; i < names.length; i++) names[i] = home.profileName(i);
    String origin = snapshot.scope == BackupStore.ALL ? snapshot.name(source) : "Profil du fichier";
    menu(
        origin + " • Quel profil remplacer ?",
        names,
        target -> {
          try {
            confirmRestore(snapshot.select(source, target), false);
          } catch (IOException invalid) {
            home.toast("Profil incompatible.");
          }
        });
  }

  private void confirmRestore(BackupStore.Snapshot snapshot, boolean undo) {
    boolean repair = needsRecovery;
    String what =
        snapshot.scope == BackupStore.ALL
            ? "Les quatre profils et les options communes seront remplacés. Profil actif après"
                + " restauration • "
                + snapshot.activeName()
                + "."
            : "Seul le contenu de « "
                + home.profileName(snapshot.scope)
                + " » sera remplacé. Les noms, les autres profils et les options communes sont"
                + " conservés.";
    if (snapshot.light) what += " Les historiques locaux sont conservés.";
    if (snapshot.version == 1) what += " Les options ajoutées en 2.4 sont conservées.";
    if (repair) what += " Le journal endommagé sera isolé. L’état actuel peut être incomplet.";
    confirm(
        undo ? "Annuler la dernière restauration ?" : "Restaurer cette copie ?",
        "Copie du "
            + date(snapshot.time)
            + ".\n\n"
            + what
            + "\n\nL’état précédent sera conservé pour annuler cette action.",
        undo ? "Rétablir" : "Restaurer",
        () ->
            run(
                "Restauration en cours…",
                true,
                () -> {
                  try {
                    store().restore(snapshot, repair);
                  } finally {
                    restored++;
                  }
                  return true;
                },
                ok -> {
                  home.afterRestore();
                  home.toast("Restauration terminée. Annulation disponible dans Sauvegardes.");
                }));
  }

  private void exports() {
    int active = home.profile;
    menu(
        "Exporter un fichier non chiffré",
        new String[] {
          "Profil actif • " + home.profileName(active) + " • Allégé",
          "Quatre profils • Allégé",
          "Quatre profils • Complet"
        },
        choice -> {
          int request = choice == 0 ? SINGLE + active : choice == 1 ? LIGHT : EXPORT;
          String scope =
              choice == 0
                  ? "Seul le profil actif sera exporté, sans nom, liste commune ni option commune."
                  : "Le fichier contiendra les noms et les données des quatre profils ainsi que les"
                      + " options communes.";
          String history =
              choice == 2
                  ? "Le fichier inclut les applis récentes, les reprises masquées, les plateformes"
                        + " préférées et le classement des animes."
                  : "Le fichier exclut les applis récentes, les reprises masquées, les plateformes"
                        + " préférées et le classement des animes.";
          confirm(
              "Exporter vers un emplacement privé ?",
              scope
                  + "\n\n"
                  + history
                  + "\n\n"
                  + "Le fichier n’est pas chiffré. Il contient les listes, réglages et raccourcis.",
              "Choisir un fichier",
              () -> pick(request));
        });
  }

  private void fallback(boolean exporting, String detail) {
    confirm(
        "Fichiers sur cette TV",
        detail
            + " Certains téléviseurs ne proposent pas de sélecteur fonctionnel. Les deux copies"
            + " privées restent disponibles sans réseau et disparaissent à la désinstallation.",
        exporting ? "Sauvegarder sur cette TV" : "Voir les copies de la TV",
        () -> {
          if (exporting) saveLocal();
          else localCopies();
        });
  }

  static boolean placeholder(String component) {
    String name = component.toLowerCase(Locale.ROOT);
    return name.contains("placeholder")
        || name.contains("frameworkpackagestubs")
        || name.contains("documentsui/.stub")
        || name.contains("documentsuistub")
        || name.contains("documentsui.stub")
        || name.contains("stubdocumentsui");
  }

  private void pick(int request) {
    boolean export = request != IMPORT;
    Intent intent =
        new Intent(export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            .setType(export ? "application/octet-stream" : "*/*");
    if (export) {
      String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
      intent.putExtra(Intent.EXTRA_TITLE, "KAME-2.4-" + stamp + ".kame");
    }
    try {
      ComponentName target = intent.resolveActivity(home.getPackageManager());
      if (target != null && placeholder(target.flattenToString())) {
        fallback(export, "Le sélecteur annoncé par Android est un écran de remplacement.");
        return;
      }
      home.startActivityForResult(intent, request);
    } catch (RuntimeException missingPicker) {
      fallback(export, "Sélecteur de fichiers indisponible.");
    }
  }

  private byte[] readUri(Uri uri) throws IOException {
    try (InputStream input = home.getContentResolver().openInputStream(uri)) {
      return BackupStore.read(input);
    }
  }

  boolean result(int request, int result, Intent data) {
    if (request < EXPORT || request >= SINGLE + HomeLayout.PROFILES) return false;
    if (busy) {
      // Scope and privacy are in the request code, even when Home was recreated.
      deferredResult = () -> result(request, result, data);
      return true;
    }
    if (needsRecovery) {
      home.toast("Termine la récupération avant de choisir un fichier.");
      return true;
    }
    Uri uri = data == null ? null : data.getData();
    if (result != Activity.RESULT_OK || uri == null || !"content".equals(uri.getScheme())) {
      fallback(
          request != IMPORT,
          result != Activity.RESULT_OK
              ? "Choix annulé ou sélecteur indisponible."
              : "Emplacement non pris en charge.");
      return true;
    }
    if (request == IMPORT) {
      preview(() -> readUri(uri), false);
    } else {
      run(
          "Export en cours…",
          false,
          () -> {
            int scope = request >= SINGLE ? request - SINGLE : BackupStore.ALL;
            byte[] bytes = BackupStore.encode(store().capture(scope, request != EXPORT));
            try (OutputStream output = home.getContentResolver().openOutputStream(uri, "wt")) {
              if (output == null) throw new IOException();
              output.write(bytes);
            }
            try {
              return Arrays.equals(bytes, readUri(uri));
            } catch (IOException | RuntimeException unreadable) {
              return false;
            }
          },
          verified -> {
            if (verified) home.toast("Fichier KAME exporté et vérifié.");
            else
              fallback(
                  true,
                  "Impossible de vérifier le fichier après écriture. Ne compte pas sur cette"
                      + " copie.");
          });
    }
    return true;
  }
}
