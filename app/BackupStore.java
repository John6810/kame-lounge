package local.kame.cinema;

import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;

/** The file format covers only KAME preferences. Never serialize arbitrary Java objects. */
final class BackupStore {
  static final String QUICK = "quick", UNDO = "undo", PENDING = "pending";
  static final int LIMIT = 2 * 1024 * 1024;
  private static final int MAGIC = 0x4b414d45, VERSION = 1, MAX_ITEMS = 4096;
  private static final int FLAG = 1, NUMBER = 2, TEXT = 3, LIST = 4;
  private static final Map<String, Integer> PROFILE = new TreeMap<>(), GLOBAL = new TreeMap<>();

  static {
    for (String k : Arrays.asList("large", "motion", "compact", "roomy", "cinema", "listOnly"))
      PROFILE.put(k, FLAG);
    for (String k : Arrays.asList("fav", "recent", "rows22", "pins22", "pinNames23", "theme"))
      PROFILE.put(k, TEXT);
    PROFILE.put("list22", LIST);
    PROFILE.put("hiddenResume23", LIST);
    GLOBAL.putAll(PROFILE);
    GLOBAL.put("profile22", NUMBER);
    GLOBAL.put("homeOnWake", FLAG);
    for (int i = 1; i < HomeLayout.PROFILES; i++) GLOBAL.put("name" + i, TEXT);
  }

  interface Files {
    void put(String name, byte[] bytes) throws IOException;

    byte[] get(String name) throws IOException;

    void remove(String name) throws IOException;

    boolean exists(String name);
  }

  static final class Snapshot {
    final long time;
    final List<Map<String, Object>> slots = new ArrayList<>();

    Snapshot(long time) {
      this.time = time;
    }

    String activeName() {
      Map<String, Object> common = slots.get(0);
      int id = (int) common.getOrDefault("profile22", 0);
      return id == 0 ? "Commun" : (String) common.getOrDefault("name" + id, "Profil " + id);
    }
  }

  private final Files files;
  private final SharedPreferences[] prefs;

  BackupStore(Files files, SharedPreferences[] prefs) {
    this.files = files;
    this.prefs = prefs;
  }

  private static Map<String, Integer> keys(int slot) {
    return slot == 0 ? GLOBAL : PROFILE;
  }

  Snapshot capture() {
    Snapshot snapshot = new Snapshot(System.currentTimeMillis());
    for (int i = 0; i < HomeLayout.PROFILES; i++) {
      Map<String, ?> values = prefs[i].getAll();
      Map<String, Object> data = new TreeMap<>();
      for (String key : keys(i).keySet()) {
        Object value = values.get(key);
        // A pre-2.2 list may still be awaiting migration. Keep the 2.1 file keys untouched.
        if (key.equals("list22") && value == null)
          value = values.containsKey("list") ? values.get("list") : Collections.emptySet();
        if (value instanceof Set<?>) value = new TreeSet<>((Set<?>) value);
        if (value != null) data.put(key, value);
      }
      snapshot.slots.add(data);
    }
    return snapshot;
  }

  private static void check(boolean ok) throws IOException {
    if (!ok) throw new IOException("Sauvegarde KAME incompatible ou endommagée");
  }

  static byte[] read(InputStream input) throws IOException {
    check(input != null);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    for (int n; (n = input.read(buffer)) != -1; ) {
      check(n > 0 && bytes.size() + n <= LIMIT);
      bytes.write(buffer, 0, n);
    }
    return bytes.toByteArray();
  }

  static byte[] encode(Snapshot snapshot) throws IOException {
    check(snapshot.slots.size() == HomeLayout.PROFILES);
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeInt(MAGIC);
    out.writeShort(VERSION);
    out.writeLong(snapshot.time);
    out.writeByte(snapshot.slots.size());
    for (int i = 0; i < snapshot.slots.size(); i++) {
      Map<String, Object> slot = snapshot.slots.get(i);
      out.writeByte(slot.size());
      for (Map.Entry<String, Object> pair : slot.entrySet()) {
        String key = pair.getKey();
        Object value = pair.getValue();
        Integer type = keys(i).get(key);
        check(type != null);
        out.writeUTF(key);
        out.writeByte(type);
        switch (type) {
          case FLAG:
            check(value instanceof Boolean);
            out.writeBoolean((boolean) value);
            break;
          case NUMBER:
            check(value instanceof Integer);
            out.writeInt((int) value);
            break;
          case TEXT:
            check(value instanceof String);
            out.writeUTF((String) value);
            break;
          case LIST:
            check(value instanceof Set<?> && ((Set<?>) value).size() <= MAX_ITEMS);
            Set<?> set = (Set<?>) value;
            out.writeShort(set.size());
            for (Object s : set) {
              check(s instanceof String);
              out.writeUTF((String) s);
              check(raw.size() <= LIMIT);
            }
            break;
          default:
            throw new IOException();
        }
        check(raw.size() <= LIMIT - 4);
      }
    }
    CRC32 crc = new CRC32();
    crc.update(raw.toByteArray());
    out.writeInt((int) crc.getValue());
    byte[] result = raw.toByteArray();
    decode(result); // Never replace a good local copy with a file that cannot be read back.
    return result;
  }

  private static String text(DataInputStream in) throws IOException {
    String s = in.readUTF();
    for (int j = 0; j < s.length(); ) {
      int c = s.codePointAt(j);
      check(
          (c >= 32 || c == 9 || c == 10 || c == 13)
              && (c < 0xd800 || c > 0xdfff)
              && c != 0xfffe
              && c != 0xffff);
      j += Character.charCount(c);
    }
    return s;
  }

  private static String unpack(String value) throws IOException {
    try {
      String s = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
      check(
          Base64.getUrlEncoder()
              .withoutPadding()
              .encodeToString(s.getBytes(StandardCharsets.UTF_8))
              .equals(value));
      return s;
    } catch (IllegalArgumentException ex) {
      throw new IOException("Valeur incorrecte", ex);
    }
  }

  private static void validate(Map<String, Object> values) throws IOException {
    check(values.containsKey("list22"));
    int id = (int) values.getOrDefault("profile22", 0);
    check(id == HomeLayout.profile(id));
    check(
        Arrays.asList("gold", "ice", "mint", "rose")
            .contains(values.getOrDefault("theme", "gold")));
    Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    names.add("Commun");
    for (int n = 1; n < HomeLayout.PROFILES; n++) {
      String label = (String) values.getOrDefault("name" + n, "Profil " + n);
      check(label.length() <= 18 && !label.trim().isEmpty() && names.add(label));
    }
    String rows = (String) values.getOrDefault("rows22", "");
    String pins = (String) values.getOrDefault("pins22", "");
    HomeLayout layout = new HomeLayout(rows, pins);
    check((rows.isEmpty() || layout.encodeRows().equals(rows)) && layout.encodePins().equals(pins));
    for (String pin : layout.pins) check(!pin.endsWith(":") && pin.length() <= 4096);
    String pinNames = (String) values.getOrDefault("pinNames23", "");
    layout.loadPinNames(pinNames);
    check(layout.encodePinNames().equals(pinNames));
    for (Object entry : (Set<?>) values.getOrDefault("hiddenResume23", Collections.emptySet())) {
      String s = (String) entry;
      int sep = s.indexOf('.');
      check(sep > 0 && !unpack(s.substring(0, sep)).isEmpty());
      check(!unpack(s.substring(sep + 1)).isEmpty());
    }
    for (String key : Arrays.asList("fav", "recent")) {
      String apps = (String) values.getOrDefault(key, "");
      if (apps.isEmpty()) continue;
      Set<String> seen = new HashSet<>();
      for (String pkg : apps.split(",", -1))
        check(pkg.matches("[A-Za-z0-9._]+") && seen.add(pkg) && seen.size() <= MAX_ITEMS);
    }
  }

  static Snapshot decode(byte[] bytes) throws IOException {
    check(bytes != null && bytes.length >= 19 && bytes.length <= LIMIT);
    CRC32 crc = new CRC32();
    crc.update(bytes, 0, bytes.length - 4);
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    check(in.readInt() == MAGIC && in.readUnsignedShort() == VERSION);
    Snapshot snapshot = new Snapshot(in.readLong());
    check(snapshot.time > 0 && snapshot.time < 253402300800000L);
    check(in.readUnsignedByte() == HomeLayout.PROFILES);
    for (int i = 0; i < HomeLayout.PROFILES; i++) {
      Map<String, Object> data = new TreeMap<>();
      int size = in.readUnsignedByte();
      check(size <= keys(i).size());
      for (int j = 0; j < size; j++) {
        String key = text(in);
        int type = in.readUnsignedByte();
        check(!data.containsKey(key) && keys(i).getOrDefault(key, -1) == type);
        switch (type) {
          case FLAG:
            int b = in.readUnsignedByte();
            check(b == 0 || b == 1);
            data.put(key, b == 1);
            break;
          case NUMBER:
            data.put(key, in.readInt());
            break;
          case TEXT:
            data.put(key, text(in));
            break;
          case LIST:
            int count = in.readUnsignedShort();
            check(count <= MAX_ITEMS);
            Set<String> entries = new TreeSet<>();
            for (int n = 0; n < count; n++) check(entries.add(text(in)));
            data.put(key, entries);
            break;
          default:
            throw new IOException();
        }
      }
      validate(data);
      snapshot.slots.add(data);
    }
    check(in.readInt() == (int) crc.getValue() && in.read() == -1);
    return snapshot;
  }

  @SuppressWarnings("unchecked")
  private void apply(Snapshot snapshot) throws IOException {
    boolean success = true;
    // The global file (including the active profile) is committed last.
    for (int i = HomeLayout.PROFILES - 1; i >= 0; i--) {
      SharedPreferences.Editor editor = prefs[i].edit();
      Map<String, Object> slot = snapshot.slots.get(i);
      for (String key : keys(i).keySet()) {
        Object value = slot.get(key);
        if (value == null) editor.remove(key);
        else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof String) editor.putString(key, (String) value);
        else editor.putStringSet(key, new HashSet<>((Set<String>) value));
      }
      success &= editor.commit();
    }
    check(success);
  }

  void recover() throws IOException {
    if (files.exists(PENDING)) {
      apply(decode(files.get(PENDING)));
      files.remove(PENDING);
    }
  }

  void restore(byte[] bytes) throws IOException {
    Snapshot incoming = decode(bytes);
    check(!files.exists(PENDING));
    byte[] previous = encode(capture());
    files.put(PENDING, previous);
    try {
      apply(incoming);
      files.put(UNDO, previous);
      files.remove(PENDING);
    } catch (IOException | RuntimeException error) {
      recover();
      throw error;
    }
  }
}
