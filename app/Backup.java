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
              .setTitle(Brand.BACKUPS)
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
                  if (failure instanceof BackupStore.Limit) {
                    if (current == generation)
                      show(new AlertDialog.Builder(home).setTitle("Taille de la sauvegarde")
                          .setMessage(failure.getMessage()).setPositiveButton("Fermer", null));
                  }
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
                        "Échec de la copie. Vérifie le fichier " + Brand.NAME + " et l’espace disponible.");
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
        Brand.BACKUPS,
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
    String[] choices = new String[HomeLayout.PROFILES + 1];
    choices[0] = "Les quatre profils et les options communes";
    for (int i = 0; i < HomeLayout.PROFILES; i++) choices[i + 1] = "Un profil • " + home.profileName(i);
    menu("Sauvegarder sur cette TV", choices, index -> saveLocal(index - 1, false));
  }

  private static String size(int bytes) {
    return String.format(Locale.FRANCE, "%,d octets", bytes);
  }

  private void checkSpace(int bytes) throws BackupStore.Limit {
    long space = files().dir.getUsableSpace();
    if (space > 0 && space < bytes)
      throw new BackupStore.Limit("Espace local insuffisant. Il faut au moins " + size(bytes) + ".");
  }

  private void saveLocal(int scope, boolean light) {
    boolean all = scope == BackupStore.ALL;
    String title = all ? "Les quatre profils" : "Profil • " + home.profileName(scope);
    String detail = all && !light
        ? "La plus ancienne des deux copies complètes sera remplacée si nécessaire."
        : "Cette copie remplace uniquement celle du même type dans son emplacement dédié.";
    String privacy = all
        ? "Les noms, les options communes et Soirée à deux sont inclus."
        : "Sans nom, options communes ni Soirée à deux.";
    run("Calcul de la taille…", false, () -> {
      int bytes = store().estimate(scope, light);
      checkSpace(bytes);
      return bytes;
    }, bytes -> confirm(
        title + (light ? " • Allégé" : " • Complet"),
        size(bytes) + " sur 2 Mio. " + privacy
            + (light ? " Sans historiques locaux." : " Historiques locaux inclus.")
            + "\n\n" + detail + " La désinstallation supprime les copies privées.",
        "Sauvegarder",
        () -> run("Sauvegarde en cours…", false,
            () -> store().saveLocal(scope, light),
            time -> home.toast("Copie privée vérifiée • " + date(time)))));
  }

  private static final class LocalCopy {
    final String key;
    final int scope;
    final boolean light;
    final long time;

    LocalCopy(BackupStore store, String key, int scope, boolean light) throws IOException {
      this.key = key;
      this.scope = scope;
      this.light = light;
      this.time = store.date(key, scope, light);
    }
  }

  private void localCopies() {
    boolean recovery = needsRecovery;
    run(
        "Vérification des copies…",
        false,
        () -> {
          BackupStore s = store();
          List<LocalCopy> entries = new ArrayList<>();
          entries.add(new LocalCopy(s, BackupStore.QUICK, BackupStore.ALL, false));
          entries.add(new LocalCopy(s, BackupStore.SECOND, BackupStore.ALL, false));
          if (entries.get(0).time < entries.get(1).time) Collections.swap(entries, 0, 1);
          if (!recovery) {
            for (boolean light : new boolean[] {false, true}) {
              for (int scope = light ? BackupStore.ALL : 0; scope < HomeLayout.PROFILES; scope++) {
                LocalCopy extra = new LocalCopy(s, BackupStore.localKey(scope, light), scope, light);
                if (extra.time != 0) entries.add(extra);
              }
            }
          }
          return entries;
        },
        entries -> {
          String[] labels = new String[entries.size()];
          for (int i = 0; i < entries.size(); i++) {
            LocalCopy entry = entries.get(i);
            String label = entry.scope == BackupStore.ALL
                ? (i == 1 ? "Quatre profils • Précédente" : "Quatre profils")
                : home.profileName(entry.scope);
            String state = entry.time < 0 ? "Copie illisible"
                : entry.time == 0 ? "Emplacement libre" : date(entry.time);
            labels[i] = label + (entry.light ? " • Allégé" : "") + " • " + state;
          }
          menu(
              "Copies privées sur cette TV",
              labels,
              index -> {
                LocalCopy selected = entries.get(index);
                if (selected.time <= 0) {
                  home.toast(
                      selected.time < 0
                          ? "Copie endommagée. Essaie l’autre copie."
                          : "Aucune copie à cet emplacement.");
                } else preview(() -> files().get(selected.key), false);
              });
        });
  }

  private void preview(Callable<byte[]> source, boolean undo) {
    run(
        "Vérification de la copie…",
        false,
        () -> {
          BackupStore.Snapshot snapshot = BackupStore.decode(source.call());
          if (!undo && snapshot.groups != BackupStore.GROUPS)
            throw new IOException("Copie d’annulation réservée à cette TV.");
          return snapshot;
        },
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
    // Keep the original slot first so confirming the suggested target does
    // not accidentally select Commun when restoring a personal profile.
    for (int i = 0; i < names.length; i++) names[i] = home.profileName((source+i)%names.length);
    String origin = snapshot.scope == BackupStore.ALL ? snapshot.name(source) : "Copie individuelle";
    menu(
        origin + " • Quel profil remplacer ?",
        names,
        index -> {
          try {
            int target = (source+index)%names.length;
            BackupStore.Snapshot selected = snapshot.select(source, target);
            run("Comparaison des réglages…", false, () -> store().differences(selected),
                counts -> chooseGroups(selected, counts));
          } catch (IOException invalid) {
            home.toast("Profil incompatible.");
          }
        });
  }

  static final String[] CATEGORIES = {
    "Affichage, cinéma et thème",
    "Rangées, suggestions et retour Home",
    "Favoris et épingles",
    "Ma liste",
    "Historiques et choix des titres"
  };

  private void chooseGroups(BackupStore.Snapshot snapshot, int[] counts) {
    int count = CATEGORIES.length - (snapshot.light ? 1 : 0);
    boolean[] picked = new boolean[count];
    String[] items = new String[count];
    for (int i = 0; i < count; i++) {
      picked[i] = counts[i] > 0;
      items[i] = CATEGORIES[i] + " • " + (counts[i] == 0 ? "identique"
          : counts[i] == 1 ? "1 différence" : counts[i] + " différences");
    }
    show(new AlertDialog.Builder(home)
        .setTitle(home.profileName(snapshot.scope) + " • Que remplacer ?")
        .setMultiChoiceItems(items, picked, (dialog, index, checked) -> picked[index] = checked)
        .setNegativeButton("Annuler", null)
        .setPositiveButton("Vérifier", (dialog, button) -> {
          int groups = 0;
          for (int i = 0; i < picked.length; i++) if (picked[i]) groups |= 1 << i;
          if (groups == 0) {
            home.toast("Aucune catégorie sélectionnée. Aucun changement.");
            return;
          }
          try {
            confirmRestore(snapshot.choose(groups), false);
          } catch (IOException invalid) {
            home.toast("Sélection incompatible.");
          }
        }));
  }

  private void confirmRestore(BackupStore.Snapshot snapshot, boolean undo) {
    run("Vérification de la restauration et de l’annulation…", false, () -> {
      int[] sizes = store().preflight(snapshot);
      checkSpace(sizes[1]);
      return sizes;
    }, sizes -> confirmRestoreReady(snapshot, undo, sizes));
  }

  private void confirmRestoreReady(BackupStore.Snapshot snapshot, boolean undo, int[] sizes) {
    boolean repair = needsRecovery;
    String what =
        snapshot.scope == BackupStore.ALL
            ? "Les quatre profils et les options communes seront remplacés. Profil actif après"
                + " restauration • "
                + snapshot.activeName()
                + "."
            : "Seul le profil « "
                + home.profileName(snapshot.scope)
                + " » sera modifié. Les noms, les autres profils et les options communes sont conservés.";
    if (snapshot.scope != BackupStore.ALL) {
      List<String> groups = new ArrayList<>();
      for (int i = 0; i < CATEGORIES.length; i++) {
        int mask = 1 << i;
        if ((snapshot.groups & mask) != 0 && !(snapshot.light && mask == BackupStore.LOCAL_HISTORY))
          groups.add(CATEGORIES[i]);
      }
      what += "\n" + String.join(" • ", groups) + ".";
    }
    if (snapshot.light) what += " Les historiques locaux sont conservés.";
    if (snapshot.version == 1) what += " Les options ajoutées depuis la 2.4 sont conservées.";
    else if (snapshot.version == 2) what += " Les options ajoutées en 2.5 sont conservées.";
    if (repair) what += " Le journal endommagé sera isolé. L’état actuel peut être incomplet.";
    confirm(
        undo ? "Annuler la dernière restauration ?" : "Restaurer cette copie ?",
        "Copie du "
            + date(snapshot.time)
            + ".\n\n"
            + what
            + "\n\nCopie • " + size(sizes[0]) + "     Annulation • " + size(sizes[1])
            + "\nL’état précédent sera conservé pour annuler cette action.",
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
                        + " préférées, les associations de titres et le classement des animes."
                  : "Le fichier exclut les applis récentes, les reprises masquées, les plateformes"
                        + " préférées, les associations de titres et le classement des animes.";
          run("Calcul de la taille…", false,
              () -> store().estimate(scopeOf(request), request != EXPORT),
              bytes -> confirm(
              "Exporter vers un emplacement privé ?",
              size(bytes) + " sur 2 Mio. " + scope
                  + "\n\n"
                  + history
                  + "\n\n"
                  + "Le fichier n’est pas chiffré. Il contient les listes, réglages et raccourcis.",
              "Choisir un fichier",
              () -> pick(request)));
        });
  }

  static int scopeOf(int request) {
    return request >= SINGLE ? request - SINGLE : BackupStore.ALL;
  }

  private void fallback(int request, String detail) {
    boolean exporting = request != IMPORT;
    confirm(
        "Fichiers sur cette TV",
        detail
            + (exporting ? " Une copie privée du même type peut être conservée sur cette TV."
                         : " Tu peux consulter les copies privées sur cette TV.")
            + " Ces copies disparaissent à la désinstallation.",
        exporting ? "Préparer une copie privée" : "Voir les copies de la TV",
        () -> {
          if (exporting) saveLocal(scopeOf(request), request != EXPORT);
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
      intent.putExtra(Intent.EXTRA_TITLE, Brand.exportName(stamp));
    }
    try {
      ComponentName target = intent.resolveActivity(home.getPackageManager());
      if (target != null && placeholder(target.flattenToString())) {
        fallback(request, "Le sélecteur annoncé par Android est un écran de remplacement.");
        return;
      }
      home.startActivityForResult(intent, request);
    } catch (RuntimeException missingPicker) {
      fallback(request, "Sélecteur de fichiers indisponible.");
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
          request,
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
            int scope = scopeOf(request);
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
            if (verified) home.toast("Fichier " + Brand.NAME + " exporté et vérifié.");
            else
              fallback(
                  request,
                  "Impossible de vérifier le fichier après écriture. Ne compte pas sur cette"
                      + " copie.");
          });
    }
    return true;
  }
}
