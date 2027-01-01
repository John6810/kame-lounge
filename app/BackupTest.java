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

    public void move(String from, String to) throws IOException {
      if (to.equals(fail)) throw new IOException("Renommage impossible");
      vault.put(to, get(from));
      vault.remove(from);
    }

    public void copy(String from, String to) throws IOException {
      put(to, get(from));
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
    invalid[5] = 4;
    rejected(() -> BackupStore.decode(invalid));
    for (Object[] field :
        new Object[][] {
          {"unknown", "value"},
          {"profile22", 4},
          {"large", "oui"},
          {"theme", "purple"},
          {"landing24", "bad"},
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
    profilesAndHistory();
    journalAndRotation();
    limitsAndLegacy();
    effectiveDefaults();
    restoreSelectedGroups();
    scopedCopiesAndFallback();
    legacy24AndRecovery();
    largeProfiles();
    privateFiles();
  }

  static class Fixture {
    final Memory files = new Memory();
    final SharedPreferences[] prefs = new SharedPreferences[HomeLayout.PROFILES];
    final BackupStore store = new BackupStore(files, prefs);

    Fixture() {
      Activity context = new Activity();
      for (int i = 0; i < prefs.length; i++) {
        prefs[i] = context.getSharedPreferences(HomeLayout.file(i), 0);
        prefs[i]
            .edit()
            .clear()
            .putString("theme", "gold")
            .putString("landing24", "last")
            .putString("recent", "demo.private" + i)
            .putStringSet("list22", Collections.singleton("titre " + i))
            .putStringSet("sources24", Collections.singleton("source " + i))
            .putStringSet("anime24", Collections.singleton("anime " + i))
            .putStringSet("hiddenResume23", Collections.singleton("c2VyaWU.ZXBpc29kZQ"))
            .apply();
      }
      prefs[0]
          .edit()
          .putInt("profile22", 3)
          .putString("name1", "Étoile")
          .putBoolean("homeOnWake", true)
          .putStringSet("together24", Collections.singleton("tous"))
          .apply();
    }
  }

  static void profilesAndHistory() throws IOException {
    Fixture f = new Fixture();
    BackupStore.Snapshot full = f.store.capture();
    assert BackupStore.decode(BackupStore.encode(full)).slots.equals(full.slots);
    BackupStore.Snapshot wrong = f.store.capture();
    wrong.slots.get(1).put("together24", Collections.singleton("interdit"));
    rejected(() -> BackupStore.encode(wrong));
    BackupStore.Snapshot light =
        BackupStore.decode(BackupStore.encode(f.store.capture(BackupStore.ALL, true)));
    assert light.light && light.scope == BackupStore.ALL;
    for (Map<String, Object> slot : light.slots) {
      for (String name : Arrays.asList("recent", "hiddenResume23", "sources24", "anime24")) {
        assert !slot.containsKey(name);
      }
    }
    for (int n = 0; n < HomeLayout.PROFILES; n++) {
      BackupStore.Snapshot single =
          BackupStore.decode(BackupStore.encode(f.store.capture(n, true)));
      assert single.light && single.scope == n;
      for (int i = 0; i < HomeLayout.PROFILES; i++) {
        Map<String, Object> slot = single.slots.get(i);
        if (i != n) assert slot.isEmpty();
        else
          assert slot.keySet().equals(new HashSet<>(Arrays.asList("theme", "landing24", "list22")));
      }
      single.slots.get(n).put("recent", "demo.private");
      rejected(() -> BackupStore.encode(single));
    }
    BackupStore.Snapshot single = f.store.capture(1, true);
    rejected(() -> single.select(2, 1));
    rejected(() -> single.select(1, 4));
    f.store.restore(single.select(1, 0), false);
    Map<String, Object> common = f.store.capture().slots.get(0);
    assert common.get("list22").equals(Collections.singleton("titre 1"));
    assert common.get("recent").equals("demo.private0");
    assert common.get("anime24").equals(Collections.singleton("anime 0"));
    assert common.get("together24").equals(Collections.singleton("tous"));
    assert common.get("name1").equals("Étoile");
    assert common.get("homeOnWake").equals(true) && common.get("profile22").equals(3);
    assert f.store.capture().slots.subList(1, 4).equals(full.slots.subList(1, 4));
    f.prefs[2].edit().putString("theme", "rose").apply();
    f.prefs[0].edit().putString("recent", "demo.changed").putBoolean("homeOnWake", false).apply();
    f.store.restore(f.files.get(BackupStore.UNDO));
    common = f.store.capture().slots.get(0);
    assert common.get("list22").equals(Collections.singleton("titre 0"));
    assert common.get("recent").equals("demo.changed") && common.get("homeOnWake").equals(false);
    assert f.prefs[2].getString("theme", "").equals("rose");
    f.store.restore(full.select(0, 3), false);
    assert f.prefs[3].getString("recent", "").equals("demo.private0");
    assert !f.prefs[3].contains("name1") && !f.prefs[3].contains("homeOnWake");
    assert !f.prefs[3].contains("together24");
    System.out.println(
        "BackupTest 2.4 OK (export allégé, confidentialité, restauration et annulation ciblées)");
  }

  static void journalAndRotation() throws IOException {
    Fixture f = new Fixture();
    f.store.saveQuick();
    byte[] gold = f.files.get(BackupStore.QUICK);
    f.prefs[1].edit().putString("theme", "mint").apply();
    f.store.saveQuick();
    byte[] mint = f.files.get(BackupStore.SECOND);
    assert Arrays.equals(gold, f.files.get(BackupStore.QUICK));
    f.files.fail = BackupStore.QUICK;
    rejected(() -> f.store.saveQuick());
    assert Arrays.equals(gold, f.files.get(BackupStore.QUICK));
    assert Arrays.equals(mint, f.files.get(BackupStore.SECOND));
    f.files.fail = null;
    f.prefs[1].edit().putString("theme", "ice").apply();
    f.store.saveQuick();
    assert Arrays.equals(mint, f.files.get(BackupStore.SECOND));
    byte[] broken = Arrays.copyOf(mint, mint.length - 1);
    f.files.put(BackupStore.QUICK, broken);
    assert f.store.date(BackupStore.QUICK) < 0;
    f.store.saveQuick();
    assert f.store.date(BackupStore.QUICK) > 0;
    assert Arrays.equals(mint, f.files.get(BackupStore.SECOND));
    f.store.restore(gold);
    byte[] undo = f.files.get(BackupStore.UNDO);
    f.files.fail = BackupStore.UNDO;
    rejected(() -> f.store.restore(mint));
    assert Arrays.equals(undo, f.files.get(BackupStore.UNDO))
        && !f.files.exists(BackupStore.PENDING);
    assert f.prefs[1].getString("theme", "").equals("gold");
    f.files.fail = null;
    f.files.put(BackupStore.PENDING, gold);
    rejected(() -> f.store.quarantine());
    assert f.files.exists(BackupStore.PENDING);
    f.files.put(BackupStore.PENDING, broken);
    try {
      f.store.recover();
      throw new AssertionError();
    } catch (BackupStore.BadJournal expected) {
    }
    rejected(() -> f.store.restore(mint));
    rejected(() -> f.store.restore(f.store.capture(1, true), true));
    assert f.files.exists(BackupStore.PENDING);
    f.files.fail = BackupStore.DAMAGED;
    rejected(() -> f.store.restore(BackupStore.decode(mint), true));
    assert f.files.exists(BackupStore.PENDING);
    f.files.fail = BackupStore.PENDING;
    rejected(() -> f.store.restore(BackupStore.decode(mint), true));
    assert Arrays.equals(f.files.get(BackupStore.PENDING), broken);
    assert Arrays.equals(f.files.get(BackupStore.UNDO), undo);
    f.files.fail = null;
    f.store.restore(BackupStore.decode(mint), true);
    assert Arrays.equals(f.files.get(BackupStore.DAMAGED), broken);
    assert !f.files.exists(BackupStore.PENDING);
    assert f.prefs[1].getString("theme", "").equals("mint");
    assert Backup.placeholder("com.android.documentsui/.PlaceholderActivity");
    assert !Backup.placeholder("com.android.documentsui/.DocumentsActivity");
    System.out.println(
        "BackupTest 2.4 OK (rotation, échec de publication, journal isolé, sélecteur factice)");
  }

  // Independent v1 fixture in the exact order used by 2.3.
  static byte[] legacy() throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(bytes);
    out.writeInt(0x4b414d45);
    out.writeShort(1);
    out.writeLong(123456L);
    out.writeByte(4);
    for (int i = 0; i < 4; i++) {
      out.writeByte(2);
      out.writeUTF("list22");
      out.writeByte(4);
      out.writeShort(1);
      out.writeUTF("ancien titre " + i);
      out.writeUTF("rows22");
      out.writeByte(3);
      out.writeUTF("PINS,RESUME,NEXT,-PICKS,LIST,ALL,FAVORITES");
    }
    java.util.zip.CRC32 crc = new java.util.zip.CRC32();
    crc.update(bytes.toByteArray());
    out.writeInt((int) crc.getValue());
    return bytes.toByteArray();
  }

  static void limitsAndLegacy() throws IOException {
    Fixture f = new Fixture();
    f.store.restore(legacy());
    assert f.prefs[3].getStringSet("list22", null).equals(Collections.singleton("ancien titre 3"));
    assert f.prefs[1].getString("landing24", "").equals("last");
    assert f.prefs[0].getStringSet("together24", null).equals(Collections.singleton("tous"));
    f.prefs[1].edit().putString("landing24", "first").apply();
    f.store.restore(f.files.get(BackupStore.UNDO));
    assert f.prefs[1].getString("landing24", "").equals("first");
    Set<String> entries = new TreeSet<>();
    for (int i = 0; i < 4096; i++) entries.add("titre " + i);
    assert BackupStore.fits(entries);
    entries.add("nouveau");
    assert !BackupStore.fits(entries);
    f.prefs[3].edit().putStringSet("list22", entries).apply();
    try {
      f.store.saveQuick();
      throw new AssertionError();
    } catch (BackupStore.Limit expected) {
      assert expected.getMessage().contains("Profil 3");
    }
    f.store.restore(BackupStore.decode(legacy()).select(0, 1), false);
    assert f.prefs[3].getStringSet("list22", null).size() == 4097;
    String wide = String.join("", Collections.nCopies(21845, "€"));
    assert BackupStore.fits(Collections.singleton(wide));
    assert !BackupStore.fits(Collections.singleton(wide + "!"));
    Set<String> tooBig = new TreeSet<>();
    for (int i = 0; i < 33; i++) tooBig.add(i + wide.substring(1));
    f.prefs[3].edit().putStringSet("list22", tooBig).apply();
    rejected(() -> f.store.saveQuick());
    System.out.println("BackupTest 2.4 OK (v1, limites UTF, 4 096 entrées, 2 Mio et isolation)");
  }

  static void privateFiles() throws IOException {
    File output = new File("checks-donnees");
    java.nio.file.Files.createDirectories(output.toPath());
    File dir = java.nio.file.Files.createTempDirectory(output.toPath(), "sauvegarde-").toFile();
    Backup.PrivateFiles files = new Backup.PrivateFiles(dir);
    Fixture fixture = new Fixture();
    BackupStore store = new BackupStore(files, fixture.prefs);
    try {
      byte[] old = legacy();
      java.nio.file.Files.write(new File(files.file(BackupStore.QUICK) + ".bak").toPath(), old);
      assert files.exists(BackupStore.QUICK) && Arrays.equals(old, files.get(BackupStore.QUICK));
      store.saveQuick();
      byte[] original = files.get(BackupStore.SECOND);
      store.restore(old);
      store.restore(files.get(BackupStore.UNDO));
      assert store.capture().slots.equals(BackupStore.decode(original).slots);
      byte[] corrupt = Arrays.copyOf(old, old.length - 1);
      files.put(BackupStore.PENDING, corrupt);
      store.restore(BackupStore.decode(original), true);
      assert Arrays.equals(corrupt, files.get(BackupStore.DAMAGED));
      assert !files.exists(BackupStore.PENDING);
    } finally {
      for (File file : Objects.requireNonNull(dir.listFiles()))
        java.nio.file.Files.delete(file.toPath());
      java.nio.file.Files.delete(dir.toPath());
    }
    System.out.println("BackupTest 2.4 OK (fichiers PC, .bak 2.3 et remplacement atomique)");
  }

  static void effectiveDefaults() throws IOException {
    for (int[] pair : new int[][] {{0,3},{3,0},{1,2}}) {
      int from = pair[0], to = pair[1];
      Fixture f = new Fixture();
      f.prefs[from].edit().remove("landing24").remove("listOnly")
          .putString("theme","ice").putBoolean("cinema",true).apply();
      f.prefs[to].edit().remove("landing24").remove("listOnly").apply();
      BackupStore.Snapshot all = f.store.capture();
      BackupStore.Snapshot copy = all.select(from, to);
      assert f.store.differences(copy)[1] == (from != 0 && to != 0 ? 0 : 2);
      f.store.restore(copy, false);
      assert f.prefs[to].getBoolean("listOnly",to!=0)==(from!=0);
      assert f.prefs[to].getString("landing24",to==0 ? "resume" : "last")
          .equals(from==0 ? "resume" : "last");
      assert f.prefs[to].getString("theme","").equals("ice") && f.prefs[to].getBoolean("cinema",false);
      assert !f.prefs[from].contains("landing24");
      assert !f.prefs[from].contains("listOnly");
      f.store.restore(f.files.get(BackupStore.UNDO));
      assert !f.prefs[to].contains("landing24") && !f.prefs[to].contains("listOnly");
      assert all.slots.equals(f.store.capture().slots);
    }
    Fixture f = new Fixture();
    f.prefs[3].edit().putString("landing24","first").putBoolean("listOnly",false).apply();
    f.store.restore(f.store.capture(3,true).select(3,0),false);
    assert f.prefs[0].getString("landing24","").equals("first");
    assert !f.prefs[0].getBoolean("listOnly",true);
    System.out.println("BackupTest 2.5 OK (copie croisée, valeurs implicites et explicites, annulation)");
  }

  static void restoreSelectedGroups() throws IOException {
    Fixture f = new Fixture();
    f.prefs[0].edit().putString("theme","ice").putString("landing24","resume")
        .putBoolean("keepPins25",true).putStringSet("mediaLinks25",Collections.singleton("demo")).apply();
    BackupStore.Snapshot target = f.store.capture().select(0,3);
    int[] changes = f.store.differences(target);
    assert changes.length==Backup.CATEGORIES.length && changes[0]==1
        && changes[1]>0 && changes[2]==1 && changes[3]==1 && changes[4]>0;
    rejected(() -> target.choose(0));
    rejected(() -> target.choose(32));
    rejected(() -> f.store.capture().choose(BackupStore.HOME));
    rejected(() -> f.store.capture(3,true).choose(BackupStore.LOCAL_HISTORY));
    for (int group = 1; group <= BackupStore.GROUPS; group++) {
      BackupStore.Snapshot before = f.store.capture();
      BackupStore.Snapshot grouped = target.choose(group);
      int[] sizes = f.store.preflight(grouped);
      assert sizes[0] == BackupStore.encode(grouped).length && sizes[1] > 0;
      f.store.restore(grouped,false);
      for (String key : target.fields(3).keySet()) {
        Map<String,Object> expected = (grouped.fields(3).containsKey(key) ? target : before).slots.get(3);
        assert Objects.equals(expected.get(key),f.prefs[3].getAll().get(key)) : key;
      }
      for (int i=0;i<3;i++) assert before.slots.get(i).equals(f.store.capture().slots.get(i));
      byte[] undo = f.files.get(BackupStore.UNDO);
      assert undo.length==sizes[1] && BackupStore.decode(undo).groups==group;
      f.store.restore(undo);
      assert before.slots.equals(f.store.capture().slots);
    }
    BackupStore.Snapshot display = target.choose(BackupStore.DISPLAY);
    rejected(() -> display.choose(BackupStore.HOME));
    display.slots.get(3).put("keepPins25",true);
    rejected(() -> f.store.preflight(display));
    f.store.restore(target.choose(BackupStore.DISPLAY),false);
    f.prefs[3].edit().putString("landing24","first").apply();
    f.store.restore(f.files.get(BackupStore.UNDO));
    assert f.prefs[3].getString("theme","").equals("gold");
    assert f.prefs[3].getString("landing24","").equals("first");
    // Simulate process death before publication of a profile-only transaction.
    f.files.put(BackupStore.PENDING,f.files.get(BackupStore.UNDO));
    f.prefs[3].edit().putString("landing24","resume").apply();
    new BackupStore(f.files,f.prefs).recover();
    assert f.prefs[3].getString("theme","").equals("ice");
    assert f.prefs[3].getString("landing24","").equals("resume");
    System.out.println("BackupTest 2.5 OK (31 sélections, journal et annulation limités aux catégories choisies)");
  }

  static void scopedCopiesAndFallback() throws IOException {
    Fixture f = new Fixture();
    f.store.saveQuick();
    f.store.saveQuick();
    byte[] a=f.files.get(BackupStore.QUICK), b=f.files.get(BackupStore.SECOND);
    Set<String> keys = new HashSet<>();
    for(int id=0;id<4;id++){
      f.prefs[id].edit().putStringSet("mediaLinks25",Collections.singleton("demo-link"))
          .putBoolean("keepPins25",true).apply();
      assert Backup.scopeOf(235+id)==id;
      for(boolean light : new boolean[]{false,true}){
        String key = BackupStore.localKey(id,light);
        assert keys.add(key);
        int size = f.store.estimate(id,light);
        assert !f.files.exists(key);
        long date = f.store.saveLocal(id,light);
        assert f.store.date(key,id,light)==date && f.store.date(key,id,!light)<0;
        assert f.files.get(key).length==size;
        BackupStore.Snapshot snapshot = BackupStore.decode(f.files.get(key));
        assert snapshot.scope==id && snapshot.light==light;
        for(int i=0;i<4;i++) if (i!=id) assert snapshot.slots.get(i).isEmpty();
        Map<String,Object> values=snapshot.slots.get(id);
        assert values.get("keepPins25").equals(true);
        assert !values.containsKey("name1") && !values.containsKey("profile22")
            && !values.containsKey("together24");
        assert values.containsKey("mediaLinks25")!=light;
        assert values.containsKey("recent")!=light;
      }
    }
    assert Backup.scopeOf(234)==BackupStore.ALL && Backup.scopeOf(232)==BackupStore.ALL;
    f.store.saveLocal(BackupStore.ALL,true);
    assert keys.add(BackupStore.localKey(BackupStore.ALL,true));
    rejected(() -> f.store.saveLocal(7,true));
    assert Arrays.equals(a,f.files.get(BackupStore.QUICK)) && Arrays.equals(b,f.files.get(BackupStore.SECOND));
    String key=BackupStore.localKey(3,false);
    byte[] good=f.files.get(key);
    f.files.fail=key;
    rejected(() -> f.store.saveLocal(3,false));
    assert Arrays.equals(good,f.files.get(key));
    System.out.println("BackupTest 2.5 OK (copies privées par profil, repli allégé séparé, protection des copies complètes)");
  }

  static byte[] legacy24() throws IOException {
    // Wire format written by 2.4. No category byte or 2.5 keys.
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    DataOutputStream out=new DataOutputStream(bytes);
    out.writeInt(0x4b414d45);
    out.writeShort(2);
    out.writeLong(123456L);
    out.writeByte(0);
    out.writeBoolean(false);
    out.writeByte(2);
    out.writeByte(4);
    for(int id=0;id<4;id++){
      out.writeByte(2);
      out.writeUTF("list22");
      out.writeByte(4);
      out.writeShort(0);
      out.writeUTF("landing24");
      out.writeByte(3);
      out.writeUTF("first");
    }
    java.util.zip.CRC32 crc=new java.util.zip.CRC32();
    crc.update(bytes.toByteArray());
    out.writeInt((int)crc.getValue());
    return bytes.toByteArray();
  }

  static void legacy24AndRecovery() throws IOException {
    for (byte[] bytes:new byte[][]{legacy(),legacy24()}) {
      Fixture f=new Fixture();
      f.prefs[1].edit().putBoolean("keepPins25",true)
          .putStringSet("mediaLinks25",Collections.singleton("restant")).apply();
      BackupStore.Snapshot old=BackupStore.decode(bytes);
      assert old.version==(bytes[5]&255);
      f.store.restore(bytes);
      assert f.prefs[1].getString("landing24","").equals(old.version==1 ? "last" : "first");
      assert f.prefs[1].getBoolean("keepPins25",false);
      assert f.prefs[1].getStringSet("mediaLinks25",null).contains("restant");
      f.prefs[1].edit().putBoolean("keepPins25",false).apply();
      f.store.restore(f.files.get(BackupStore.UNDO));
      assert !f.prefs[1].getBoolean("keepPins25",true);
      f.prefs[1].edit().putString("landing24","resume").apply();
      f.store.restore(old.select(0,1).choose(BackupStore.HOME),false);
      assert f.prefs[1].getString("landing24","").equals(old.version==1 ? "resume" : "first");
      assert !f.prefs[1].getBoolean("listOnly",true);
    }
    System.out.println("BackupTest 2.5 OK (formats 2.3 et 2.4, préservation des réglages modernes)");
  }

  static void largeProfiles() throws IOException {
    Fixture f = new Fixture();
    f.store.saveQuick();
    byte[] small = f.files.get(BackupStore.QUICK);
    BackupStore.Snapshot target = BackupStore.decode(small);
    Set<String> entries = new HashSet<>();
    String suffix=String.join("", Collections.nCopies(184, "x"));
    for (int n=0;n<3000;n++) entries.add("titre-"+n+"-"+suffix);
    for (int id=0;id<4;id++) f.prefs[id].edit().putStringSet("list22",entries).apply();
    rejected(()->f.store.estimate(BackupStore.ALL,false));
    try {
      f.store.preflight(target);
      throw new AssertionError();
    } catch (BackupStore.Limit ex) {
      assert ex.getMessage().contains("Annulation");
    }
    assert f.files.vault.size()==1 && Arrays.equals(small,f.files.get(BackupStore.QUICK));
    for(int id=0;id<4;id++){
      int size = f.store.estimate(id,false);
      assert size>0 && size<BackupStore.LIMIT;
      f.store.saveLocal(id,false);
      assert f.files.get(BackupStore.localKey(id,false)).length==size;
    }
    assert f.store.preflight(target.select(1,1))[1] < BackupStore.LIMIT;
    f.store.restore(target.select(1,1),false);
    assert f.prefs[1].getStringSet("list22",null).size()==1;
    assert f.prefs[0].getStringSet("list22",null).size()==3000;
    System.out.println("BackupTest 2.5 OK (4 × 3 000 titres, annulation trop grande détectée avant écriture, copies séparées utilisables)");
  }
}
