package local.kame.cinema;

import android.app.Activity;
import android.content.SharedPreferences;
import java.io.*;
import java.lang.reflect.Proxy;
import java.util.*;

/** Uses the desktop preferences adapter. No Android activity or file picker is launched. */
public final class BackupTest {
  private static final class Memory implements BackupStore.Files {
    final Map<String, byte[]> vault = new HashMap<>();
    String fail;

    public void put(String name, byte[] bytes) throws IOException {
      if (name.equals(fail)) throw new IOException("Disque plein");
      vault.put(name, bytes.clone());
    }

    public byte[] get(String name) throws IOException {
      if (!exists(name)) throw new FileNotFoundException(name);
      return vault.get(name).clone();
    }

    public void remove(String name) {
      vault.remove(name);
    }

    public boolean exists(String name) {
      return vault.containsKey(name);
    }
  }

  interface Case {
    void run() throws IOException;
  }

  static void rejected(Case task) {
    try {
      task.run();
      throw new AssertionError("Une donnée incorrecte a été acceptée.");
    } catch (IOException expected) {
      // Rejection with no changes is the expected outcome.
    }
  }

  private static SharedPreferences failFirstCommit(SharedPreferences delegate) {
    boolean[] fail = {true};
    return (SharedPreferences)
        Proxy.newProxyInstance(
            BackupTest.class.getClassLoader(),
            new Class<?>[] {SharedPreferences.class},
            (proxy, method, args) -> {
              if (!method.getName().equals("edit")) return method.invoke(delegate, args);
              SharedPreferences.Editor target = delegate.edit();
              return Proxy.newProxyInstance(
                  BackupTest.class.getClassLoader(),
                  new Class<?>[] {SharedPreferences.Editor.class},
                  (editor, change, arguments) -> {
                    if (change.getName().equals("commit") && fail[0]) {
                      fail[0] = false;
                      return false;
                    }
                    return change.invoke(target, arguments);
                  });
            });
  }

  public static void main(String[] args) throws Exception {
    if (!BackupTest.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
    Memory files = new Memory();
    Activity context = new Activity();
    SharedPreferences[] prefs = new SharedPreferences[HomeLayout.PROFILES];
    for (int i = 0; i < prefs.length; i++) {
      prefs[i] = context.getSharedPreferences(HomeLayout.file(i), 0);
      prefs[i]
          .edit()
          .putString("fav", "demo.one,demo.two")
          .putString("recent", "demo.profile" + i)
          .putBoolean("large", i > 0)
          .apply();
    }
    HomeLayout layout = new HomeLayout("", "");
    layout.toggle(1);
    layout.togglePin("input:console,1");
    layout.rememberPin("input:console,1", "Console • HDMI 1");
    layout.togglePin("app:demo.two");
    ResumeMasks masks = new ResumeMasks(Collections.emptySet());
    masks.hide(RemoteTest.episode(4));
    prefs[0]
        .edit()
        .putBoolean("homeOnWake", true)
        .putInt("profile22", 3)
        .putString("name3", "Cinéma")
        .putBoolean("asked", false)
        .putStringSet("list", Collections.singleton("ancien titre"))
        .apply();
    prefs[3]
        .edit()
        .putString("theme", "mint")
        .putBoolean("cinema", true)
        .putBoolean("listOnly", true)
        .putStringSet("hiddenResume23", masks.encodeAll())
        .putString("pins22", layout.encodePins())
        .putString("pinNames23", layout.encodePinNames())
        .putString("rows22", layout.encodeRows())
        .putStringSet(
            "list22", new HashSet<>(Arrays.asList("k23-wait:atlas", "k23-choice:édition")))
        .apply();
    BackupStore store = new BackupStore(files, prefs);
    BackupStore.Snapshot original = store.capture();
    assert !original.slots.get(0).containsKey("asked");
    assert original.slots.get(0).get("list22").equals(Collections.singleton("ancien titre"));
    byte[] initial = BackupStore.encode(original);
    assert BackupStore.decode(initial).activeName().equals("Cinéma");
    assert BackupStore.decode(initial).slots.equals(original.slots);
    assert Arrays.equals(initial, BackupStore.read(new ByteArrayInputStream(initial)));

    prefs[0]
        .edit()
        .putBoolean("asked", true)
        .putInt("profile22", 1)
        .putStringSet("list", Collections.singleton("ancienne copie"))
        .apply();
    prefs[1].edit().putString("theme", "ice").apply();
    prefs[2].edit().putBoolean("motion", false).apply();
    prefs[3].edit().clear().apply();
    BackupStore.Snapshot changed = store.capture();
    byte[] invalid = initial.clone();
    invalid[invalid.length - 1] ^= 1;
    rejected(() -> store.restore(invalid));
    rejected(() -> store.restore(Arrays.copyOf(initial, initial.length - 2)));
    rejected(() -> store.restore(Arrays.copyOf(initial, initial.length + 1)));
    rejected(() -> BackupStore.read(new ByteArrayInputStream(new byte[BackupStore.LIMIT + 1])));
    invalid[5] = 2;
    rejected(() -> BackupStore.decode(invalid));
    for (Object[] field :
        new Object[][] {
          {"unknown", "value"},
          {"profile22", 4},
          {"large", "oui"},
          {"theme", "purple"},
          {"name1", "Commun"},
          {"pins22", "malformed"},
          {"rows22", "-NO_SUCH_SHELF"},
          {"pinNames23", "bad"},
          {"hiddenResume23", Collections.singleton("!!!")},
          {"list22", Collections.singleton(1)}
        }) {
      BackupStore.Snapshot broken = store.capture();
      broken.slots.get(0).put((String) field[0], field[1]);
      rejected(() -> BackupStore.encode(broken));
    }
    BackupStore.Snapshot wrongSlot = store.capture();
    wrongSlot.slots.get(2).put("homeOnWake", true);
    rejected(() -> BackupStore.encode(wrongSlot));
    assert changed.slots.equals(store.capture().slots) && files.vault.isEmpty();

    for (String file : Arrays.asList(BackupStore.PENDING, BackupStore.UNDO)) {
      files.fail = file;
      rejected(() -> store.restore(initial));
      assert changed.slots.equals(store.capture().slots) && !files.exists(BackupStore.PENDING);
    }
    files.fail = null;
    SharedPreferences good = prefs[2];
    prefs[2] = failFirstCommit(good);
    rejected(() -> store.restore(initial));
    prefs[2] = good;
    assert changed.slots.equals(store.capture().slots) && !files.exists(BackupStore.PENDING);

    store.restore(initial);
    assert original.slots.equals(store.capture().slots);
    assert prefs[0].getBoolean("asked", false);
    assert prefs[0].getStringSet("list", Collections.emptySet()).contains("ancienne copie");
    store.restore(files.get(BackupStore.UNDO));
    assert changed.slots.equals(store.capture().slots);
    // Simulate process death after the first profile commit and before the global commit.
    files.put(BackupStore.PENDING, initial);
    prefs[3].edit().putString("theme", "rose").apply();
    new BackupStore(files, prefs).recover();
    assert original.slots.equals(store.capture().slots) && !files.exists(BackupStore.PENDING);
    System.out.println(
        "BackupTest OK (4 profils, validation, échec de commit, annulation et reprise)");
  }
}
