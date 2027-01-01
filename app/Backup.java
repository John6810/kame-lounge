package local.kame.cinema;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.util.AtomicFile;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Storage Access Framework is optional. All four profiles also work without a file picker. */
final class Backup {
  private static final int EXPORT = 232, IMPORT = 233;
  // A restore already under way must finish even if Android recreates Home.
  private static final ExecutorService io = Executors.newSingleThreadExecutor();
  private static volatile int restored;
  private final int initialRevision = restored;
  private final Home home;
  private AlertDialog dialog;
  private Runnable deferredResult;
  private int generation;
  private boolean busy, closed, writing, needsRecovery;

  Backup(Home home) {
    this.home = home;
  }

  private static final class PrivateFiles implements BackupStore.Files {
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
      try (InputStream input = new AtomicFile(file(name)).openRead()) {
        return BackupStore.read(input);
      }
    }

    public void put(String name, byte[] bytes) throws IOException {
      // Older versions of AtomicFile write the first copy directly to its final path.
      // Publish a recovery journal only after the staging file is complete and verified.
      boolean journal = BackupStore.PENDING.equals(name);
      String writeTo = journal ? "staging" : name;
      AtomicFile target = new AtomicFile(file(writeTo));
      FileOutputStream output = target.startWrite();
      try {
        output.write(bytes);
        output.getFD().sync();
        target.finishWrite(output);
      } catch (IOException | RuntimeException e) {
        target.failWrite(output);
        throw e;
      }
      if (!Arrays.equals(bytes, get(writeTo))) throw new IOException("Copie incomplète");
      if (journal && (exists(name) || !file(writeTo).renameTo(file(name))))
        throw new IOException("Journal non enregistré");
    }

    public void remove(String name) throws IOException {
      new AtomicFile(file(name)).delete();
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
                  if (restore) needsRecovery = false;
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
                  deferredResult = null;
                  dismiss();
                  home.screen.invalidate();
                  if (retry)
                    home.toast("Récupération en attente. Libère de l’espace puis appuie sur OK.");
                  else if (restore)
                    home.toast("Restauration impossible. Les réglages précédents sont conservés.");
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

  void open() {
    if (busy || closed) return;
    if (needsRecovery) {
      recoverIfNeeded();
      return;
    }
    String[] choices = {
      "Sauvegarder sur cette TV",
      "Restaurer la copie de cette TV",
      "Annuler la dernière restauration",
      "Exporter vers un fichier…",
      "Importer depuis un fichier…"
    };
    show(
        new AlertDialog.Builder(home)
            .setTitle("Sauvegardes KAME")
            .setItems(
                choices,
                (dialog, choice) -> {
                  switch (choice) {
                    case 0:
                      confirm(
                          "Sauvegarder les quatre profils ?",
                          "La copie privée remplace la précédente. Elle sera supprimée si tu"
                              + " désinstalles KAME.",
                          "Sauvegarder",
                          () ->
                              run(
                                  "Sauvegarde en cours…",
                                  false,
                                  () -> {
                                    files()
                                        .put(
                                            BackupStore.QUICK,
                                            BackupStore.encode(store().capture()));
                                    return true;
                                  },
                                  saved -> home.toast("Quatre profils sauvegardés sur cette TV.")));
                      break;
                    case 1:
                      preview(() -> files().get(BackupStore.QUICK));
                      break;
                    case 2:
                      preview(() -> files().get(BackupStore.UNDO));
                      break;
                    case 3:
                      confirm(
                          "Exporter les quatre profils ?",
                          "Le fichier n’est pas chiffré. Il contient les noms, listes, réglages et"
                              + " raccourcis des quatre profils. Choisis un emplacement privé.",
                          "Choisir un fichier",
                          () -> pick(true));
                      break;
                    case 4:
                      pick(false);
                      break;
                  }
                })
            .setNegativeButton("Fermer", null));
  }

  private void preview(Callable<byte[]> source) {
    run(
        "Vérification de la copie…",
        false,
        () -> {
          byte[] bytes = source.call();
          BackupStore.Snapshot snapshot = BackupStore.decode(bytes);
          String date =
              new SimpleDateFormat("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE)
                  .format(new Date(snapshot.time));
          String message =
              "Copie du "
                  + date
                  + ". Profil actif après restauration • "
                  + snapshot.activeName()
                  + ".\n\n"
                  + "Les listes, favoris, épingles et réglages des quatre profils seront remplacés,"
                  + " y compris le retour au réveil. Une copie permettra d’annuler cette action.";
          return (Runnable)
              () ->
                  confirm(
                      "Restaurer cette copie ?",
                      message,
                      "Restaurer",
                      () ->
                          run(
                              "Restauration des quatre profils…",
                              true,
                              () -> {
                                try {
                                  store().restore(bytes);
                                } finally {
                                  // A new activity can be created while the old one is rolling back
                                  // a failed write.
                                  restored++;
                                }
                                return true;
                              },
                              applied -> {
                                home.afterRestore();
                                home.toast(
                                    "Profils restaurés. Annulation disponible dans Sauvegardes.");
                              }));
        },
        Runnable::run);
  }

  private void pick(boolean export) {
    Intent intent =
        new Intent(export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            .setType(export ? "application/octet-stream" : "*/*");
    if (export) {
      String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date());
      intent.putExtra(Intent.EXTRA_TITLE, "KAME-2.3-" + stamp + ".kame");
    }
    try {
      home.startActivityForResult(intent, export ? EXPORT : IMPORT);
    } catch (RuntimeException missingPicker) {
      home.toast("Sélecteur de fichiers indisponible. Utilise la copie sur cette TV.");
    }
  }

  boolean result(int request, int result, Intent data) {
    if (request != EXPORT && request != IMPORT) return false;
    if (result != Activity.RESULT_OK) return true;
    if (busy) {
      // Activity recreation can deliver the picker result before the journal check completes.
      deferredResult = () -> result(request, result, data);
      return true;
    }
    if (needsRecovery) {
      home.toast("Termine la récupération avant de choisir un fichier.");
      return true;
    }
    Uri uri = data == null ? null : data.getData();
    if (uri == null || !"content".equals(uri.getScheme())) {
      home.toast("Emplacement non pris en charge.");
      return true;
    }
    if (request == IMPORT) {
      preview(
          () -> {
            try (InputStream input = home.getContentResolver().openInputStream(uri)) {
              return BackupStore.read(input);
            }
          });
    } else {
      run(
          "Export en cours…",
          false,
          () -> {
            byte[] bytes = BackupStore.encode(store().capture());
            try (OutputStream output = home.getContentResolver().openOutputStream(uri, "wt")) {
              if (output == null) throw new IOException();
              output.write(bytes);
            }
            return true;
          },
          exported -> home.toast("Fichier KAME exporté."));
    }
    return true;
  }
}
