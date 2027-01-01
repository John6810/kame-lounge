package local.kame.cinema;

import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.CRC32;

/** The file format covers only Kame Lounge preferences. Never serialize arbitrary Java objects. */
final class BackupStore {
  static final String QUICK = "quick", SECOND = "second", UNDO = "undo", PENDING = "pending";
  static final String DAMAGED = "damaged";
  static final int LIMIT = 2 * 1024 * 1024, MAX_ITEMS = 4096, ALL = -1;
  private static final int MAGIC = 0x4b414d45, VERSION = 3;
  private static final int FLAG = 1, NUMBER = 2, TEXT = 3, LIST = 4;
  private static final Map<String, Integer> PROFILE = new TreeMap<>(), GLOBAL = new TreeMap<>();
  private static final Set<String> ADDED_24 =
      new HashSet<>(Arrays.asList("landing24", "sources24", "anime24", "together24"));
  private static final Set<String> ADDED_25 =
      new HashSet<>(Arrays.asList("keepPins25", "mediaLinks25"));
  private static final Set<String> HISTORY =
      new HashSet<>(Arrays.asList("recent", "hiddenResume23", "sources24", "anime24", "mediaLinks25"));

  // These bit positions are part of the v3 journal format. An undo must have
  // exactly the same scope as the restore, even after an application restart.
  static final int DISPLAY = 1, HOME = 2, SHORTCUTS = 4, TITLES = 8, LOCAL_HISTORY = 16;
  static final int GROUPS = DISPLAY | HOME | SHORTCUTS | TITLES | LOCAL_HISTORY;

  private static int category(String key) {
    if (HISTORY.contains(key)) return LOCAL_HISTORY;
    switch (key) {
      case "large": case "motion": case "compact": case "roomy": case "cinema": case "theme":
        return DISPLAY;
      case "rows22": case "listOnly": case "landing24":
        return HOME;
      case "fav": case "pins22": case "pinNames23": case "keepPins25":
        return SHORTCUTS;
      case "list22":
        return TITLES;
      default:
        throw new IllegalArgumentException(key);
    }
  }

  static {
    for (String k : Arrays.asList("large", "motion", "compact", "roomy", "cinema", "listOnly"))
      PROFILE.put(k, FLAG);
    for (String k : Arrays.asList("fav", "recent", "rows22", "pins22", "pinNames23", "theme"))
      PROFILE.put(k, TEXT);
    PROFILE.put("list22", LIST);
    PROFILE.put("hiddenResume23", LIST);
    PROFILE.put("landing24", TEXT);
    PROFILE.put("sources24", LIST);
    PROFILE.put("anime24", LIST);
    PROFILE.put("keepPins25", FLAG);
    PROFILE.put("mediaLinks25", LIST);
    GLOBAL.putAll(PROFILE);
    GLOBAL.put("together24", LIST);
    GLOBAL.put("profile22", NUMBER);
    GLOBAL.put("homeOnWake", FLAG);
    for (int i = 1; i < HomeLayout.PROFILES; i++) GLOBAL.put("name" + i, TEXT);
  }

  interface Files {
    void put(String name, byte[] bytes) throws IOException;

    byte[] get(String name) throws IOException;

    void remove(String name) throws IOException;

    // Same-directory atomic rename. Failure must leave both files unchanged.
    void move(String from, String to) throws IOException;

    void copy(String from, String to) throws IOException;

    boolean exists(String name);
  }

  static final class Snapshot {
    final long time;
    final int version, scope, groups;
    final boolean light;
    final List<Map<String, Object>> slots = new ArrayList<>();

    Snapshot(long time, int version, int scope, boolean light) {
      this(time, version, scope, light, GROUPS);
    }

    private Snapshot(long time, int version, int scope, boolean light, int groups) {
      this.time = time;
      this.version = version;
      this.scope = scope;
      this.light = light;
      this.groups = groups;
    }

    String activeName() {
      Map<String, Object> common = slots.get(0);
      return name((int) common.getOrDefault("profile22", 0));
    }

    String name(int id) {
      Map<String, Object> common = slots.get(0);
      return id == 0 ? "Commun" : (String) common.getOrDefault("name" + id, "Profil " + id);
    }

    // Omitted fields must stay untouched on import, rollback and undo alike.
    Map<String, Integer> fields(int slot) {
      if (scope != ALL && scope != slot) return Collections.emptyMap();
      Map<String, Integer> keys = new TreeMap<>(slot == 0 && scope == ALL ? GLOBAL : PROFILE);
      if (version < 2) keys.keySet().removeAll(ADDED_24);
      if (version < 3) keys.keySet().removeAll(ADDED_25);
      if (light) keys.keySet().removeAll(HISTORY);
      if (scope != ALL) keys.keySet().removeIf(k -> (category(k) & groups) == 0);
      return keys;
    }

    Snapshot select(int source, int destination) throws IOException {
      return select(source, destination, groups);
    }

    Snapshot choose(int selection) throws IOException {
      return select(scope, scope, selection);
    }

    private Snapshot select(int source, int destination, int selection) throws IOException {
      check(source == HomeLayout.profile(source) && destination == HomeLayout.profile(destination));
      check(scope == ALL || scope == source);
      check(selection > 0 && (selection & groups) == selection);
      check(!light || (selection & ~LOCAL_HISTORY) != 0);
      Snapshot single = new Snapshot(time, version, destination, light, selection);
      for (int i = 0; i < HomeLayout.PROFILES; i++) {
        Map<String, Object> data = new TreeMap<>();
        if (i == destination) {
          data.putAll(slots.get(source));
          // Defaults depend on the source slot. Moving an implicit default
          // across the Commun boundary must not invert the user's choices.
          if ((source == 0) != (destination == 0)) {
            data.putIfAbsent("listOnly", source != 0);
            if (version >= 2) data.putIfAbsent("landing24", source == 0 ? "resume" : "last");
          }
          data.keySet().retainAll(single.fields(i).keySet());
        }
        single.slots.add(data);
      }
      return single;
    }
  }

  private final Files files;
  private final SharedPreferences[] prefs;

  BackupStore(Files files, SharedPreferences[] prefs) {
    this.files = files;
    this.prefs = prefs;
  }

  static final class Limit extends IOException {
    Limit(String detail) {
      super(detail);
    }
  }

  static final class BadJournal extends IOException {
    BadJournal(IOException cause) {
      super("Journal de récupération illisible", cause);
    }
  }

  private static boolean fitsText(String text) {
    int bytes = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      bytes += c >= 1 && c <= 127 ? 1 : c <= 2047 ? 2 : 3;
      if (bytes > 65535) return false;
    }
    return true;
  }

  static boolean fits(Set<String> entries) {
    if (entries.size() > MAX_ITEMS) return false;
    for (String s : entries) if (!fitsText(s)) return false;
    return true;
  }

  Snapshot capture() {
    return capture(ALL, false);
  }

  Snapshot capture(int scope, boolean light) {
    return capture(new Snapshot(System.currentTimeMillis(), VERSION, scope, light));
  }

  private Snapshot before(Snapshot target) {
    return capture(new Snapshot(System.currentTimeMillis(), target.version, target.scope,
        target.light, target.groups));
  }

  // Defaults without a stored value must compare equal to the same explicit setting.
  private static Object effective(Snapshot snapshot, String key) {
    Object value = snapshot.slots.get(snapshot.scope).get(key);
    if (value != null) return value;
    switch (key) {
      case "large":
      case "motion":
      case "compact":
        return true;
      case "roomy":
      case "cinema":
      case "keepPins25":
        return false;
      case "listOnly":
        return snapshot.scope != 0;
      case "landing24":
        return snapshot.scope == 0 ? "resume" : "last";
      case "theme":
        return "gold";
      case "rows22":
        return new HomeLayout("", "").encodeRows();
      case "pins22":
      case "pinNames23":
      case "recent":
        return "";
      default:
        return PROFILE.get(key) == LIST ? Collections.emptySet() : null;
    }
  }

  // Counts refer to preference fields, not numbers of list entries.
  int[] differences(Snapshot selected) throws IOException {
    check(selected.scope != ALL);
    Snapshot current = before(selected);
    int[] changes = new int[Integer.bitCount(GROUPS)];
    int slot = selected.scope;
    for (String key : selected.fields(slot).keySet()) {
      Object a = effective(current, key), b = effective(selected, key);
      if (!Objects.equals(a, b)) changes[Integer.numberOfTrailingZeros(category(key))]++;
    }
    return changes;
  }

  int estimate(int scope, boolean light) throws IOException {
    return encode(capture(scope, light)).length;
  }

  // Dry run only. Restore will capture current settings again just before
  // writing, so a change made during the confirmation is never lost from undo.
  int[] preflight(Snapshot incoming) throws IOException {
    int incomingBytes = encode(incoming).length;
    return new int[] {incomingBytes, undoBytes(incoming).length};
  }

  private byte[] undoBytes(Snapshot incoming) throws IOException {
    try {
      return encode(before(incoming));
    } catch (Limit ex) {
      throw new Limit("Annulation impossible. " + ex.getMessage());
    }
  }

  private Snapshot capture(Snapshot snapshot) {
    for (int i = 0; i < HomeLayout.PROFILES; i++) {
      Map<String, Object> data = new TreeMap<>();
      snapshot.slots.add(data);
      Map<String, Integer> fields = snapshot.fields(i);
      if (fields.isEmpty()) continue;
      Map<String, ?> values = prefs[i].getAll();
      for (String key : fields.keySet()) {
        Object value = values.get(key);
        // A pre-2.2 list may still be awaiting migration. Keep the 2.1 file keys untouched.
        if (key.equals("list22") && value == null)
          value = values.containsKey("list") ? values.get("list") : Collections.emptySet();
        if (value instanceof Set<?>) value = new TreeSet<>((Set<?>) value);
        if (value != null) data.put(key, value);
      }
    }
    return snapshot;
  }

  private static void check(boolean ok) throws IOException {
    if (!ok) throw new IOException("Sauvegarde " + Brand.NAME + " incompatible ou endommagée");
  }

  static byte[] read(InputStream input) throws IOException {
    check(input != null);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    for (int n; (n = input.read(buffer)) != -1; ) {
      check(n > 0);
      if (bytes.size() + n > LIMIT) throw new Limit("La copie dépasse 2 Mio.");
      bytes.write(buffer, 0, n);
    }
    return bytes.toByteArray();
  }

  static byte[] encode(Snapshot snapshot) throws IOException {
    check(snapshot.slots.size() == HomeLayout.PROFILES);
    check(snapshot.scope == ALL || snapshot.scope == HomeLayout.profile(snapshot.scope));
    ByteArrayOutputStream raw = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(raw);
    out.writeInt(MAGIC);
    out.writeShort(VERSION);
    out.writeLong(snapshot.time);
    // A one-profile file contains no other profile names or shared settings.
    out.writeByte(snapshot.scope + 1);
    out.writeBoolean(snapshot.light);
    // Keep v1's smaller field set for a journal/undo of a legacy restore.
    out.writeByte(snapshot.version);
    out.writeByte(snapshot.groups);
    out.writeByte(snapshot.slots.size());
    for (int i = 0; i < snapshot.slots.size(); i++) {
      Map<String, Object> slot = snapshot.slots.get(i);
      Map<String, Integer> fields = snapshot.fields(i);
      String label = i == 0 ? "Commun" : "Profil " + i;
      out.writeByte(slot.size());
      for (Map.Entry<String, Object> pair : slot.entrySet()) {
        String key = pair.getKey();
        Object value = pair.getValue();
        Integer type = fields.get(key);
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
            if (!fitsText((String) value)) throw new Limit(label + " • Texte trop long.");
            out.writeUTF((String) value);
            break;
          case LIST:
            check(value instanceof Set<?>);
            Set<?> set = (Set<?>) value;
            if (set.size() > MAX_ITEMS)
              throw new Limit(label + " • " + listName(key) + " dépasse 4 096 éléments.");
            out.writeShort(set.size());
            for (Object s : set) {
              check(s instanceof String);
              if (!fitsText((String) s))
                throw new Limit(label + " • Une entrée de " + listName(key) + " est trop longue.");
              out.writeUTF((String) s);
                if (raw.size() > LIMIT) throw tooLarge(snapshot);
            }
            break;
          default:
            throw new IOException();
        }
        if (raw.size() > LIMIT - 4) throw tooLarge(snapshot);
      }
    }
    if (raw.size() > LIMIT - 4) throw tooLarge(snapshot);
    CRC32 crc = new CRC32();
    crc.update(raw.toByteArray());
    out.writeInt((int) crc.getValue());
    byte[] result = raw.toByteArray();
    decode(result); // Never replace a good local copy with a file that cannot be read back.
    return result;
  }

  private static Limit tooLarge(Snapshot snapshot) {
    return new Limit("La copie dépasse 2 Mio. " + (snapshot.scope == ALL
        ? "Essaie un seul profil."
        : "Réduis les listes ou sélectionne moins de catégories à restaurer."));
  }

  private static String listName(String key) {
    switch (key) {
      case "list22":
        return "Ma liste";
      case "hiddenResume23":
        return "Reprises masquées";
      case "together24":
        return "Liste commune";
      case "anime24":
        return "Animes";
      case "mediaLinks25":
        return "Associations de titres";
      default:
        return "Sources";
    }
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

  private static void validate(Map<String, Object> values, boolean requireTitles) throws IOException {
    check(!requireTitles || values.containsKey("list22"));
    int id = (int) values.getOrDefault("profile22", 0);
    check(id == HomeLayout.profile(id));
    check(
        Arrays.asList("last", "first", "resume")
            .contains(values.getOrDefault("landing24", "first")));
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
    check(in.readInt() == MAGIC);
    int version = in.readUnsignedShort();
    check(version >= 1 && version <= VERSION);
    long time = in.readLong();
    int scope = version == 1 ? ALL : in.readUnsignedByte() - 1;
    int light = version == 1 ? 0 : in.readUnsignedByte();
    int schema = version == 1 ? 1 : in.readUnsignedByte();
    int groups = version < 3 ? GROUPS : in.readUnsignedByte();
    check(scope >= ALL && scope < HomeLayout.PROFILES && light <= 1);
    check(schema >= 1 && schema <= version);
    check(groups > 0 && (groups & ~GROUPS) == 0);
    check(scope != ALL || groups == GROUPS);
    check(light == 0 || (groups & ~LOCAL_HISTORY) != 0);
    Snapshot snapshot = new Snapshot(time, schema, scope, light == 1, groups);
    check(snapshot.time > 0 && snapshot.time < 253402300800000L);
    check(in.readUnsignedByte() == HomeLayout.PROFILES);
    for (int i = 0; i < HomeLayout.PROFILES; i++) {
      Map<String, Object> data = new TreeMap<>();
      Map<String, Integer> fields = snapshot.fields(i);
      int size = in.readUnsignedByte();
      check(size <= fields.size());
      for (int j = 0; j < size; j++) {
        String key = text(in);
        int type = in.readUnsignedByte();
        check(!data.containsKey(key) && fields.getOrDefault(key, -1) == type);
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
      if (!fields.isEmpty()) validate(data, fields.containsKey("list22"));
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
      Map<String, Integer> fields = snapshot.fields(i);
      if (fields.isEmpty()) continue;
      SharedPreferences.Editor editor = prefs[i].edit();
      Map<String, Object> slot = snapshot.slots.get(i);
      for (String key : fields.keySet()) {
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

  // Neither a corrupt slot nor a missing file can evict the last readable copy.
  long date(String key) throws IOException {
    return date(key, ALL, false);
  }

  long date(String key, int scope, boolean light) throws IOException {
    if (!files.exists(key)) return 0;
    byte[] bytes;
    try {
      bytes = files.get(key);
    } catch (Limit oversized) {
      return -1;
    }
    try {
      Snapshot s = decode(bytes);
      return s.scope == scope && s.light == light && s.groups == GROUPS ? s.time : -1;
    } catch (IOException corrupt) {
      return -1;
    }
  }

  long saveQuick() throws IOException {
    return saveLocal(ALL, false);
  }

  // Neither a profile-only copy nor an export fallback may rotate the two
  // full backups or overwrite a full profile with a light export.
  static String localKey(int scope, boolean light) throws IOException {
    check(scope == HomeLayout.profile(scope) || (scope == ALL && light));
    return (light ? "light-" : "profile-") + (scope == ALL ? "all" : String.valueOf(scope));
  }

  long saveLocal(int scope, boolean light) throws IOException {
    String target = scope == ALL && !light
        ? (date(QUICK) <= date(SECOND) ? QUICK : SECOND) : localKey(scope, light);
    Snapshot copy = capture(scope, light);
    byte[] out = encode(copy);
    files.put(target, out);
    check(Arrays.equals(out, files.get(target)));
    return copy.time;
  }

  private Snapshot journal() throws IOException {
    byte[] bytes;
    try {
      bytes = files.get(PENDING);
    } catch (Limit tooLarge) {
      throw new BadJournal(tooLarge);
    }
    // Permission and transient disk errors are not evidence of corruption.
    try {
      return decode(bytes);
    } catch (IOException corrupt) {
      throw new BadJournal(corrupt);
    }
  }

  void recover() throws IOException {
    if (!files.exists(PENDING)) return;
    apply(journal());
    files.remove(PENDING);
  }

  // Only after explicit confirmation. Never bypass a journal we can still replay.
  void quarantine() throws IOException {
    checkCorrupt();
    files.move(PENDING, DAMAGED);
  }

  private void checkCorrupt() throws IOException {
    try {
      journal();
    } catch (BadJournal corrupt) {
      return;
    }
    throw new IOException("Journal valide. Réessaie la récupération.");
  }

  void restore(byte[] bytes) throws IOException {
    restore(decode(bytes), false);
  }

  void restore(Snapshot incoming, boolean repair) throws IOException {
    // Validate the final selection before moving the old journal or touching preferences.
    incoming = decode(encode(incoming));
    if (!repair) check(!files.exists(PENDING));
    byte[] previous = undoBytes(incoming);
    if (repair) {
      check(incoming.scope == ALL && !incoming.light);
      checkCorrupt();
      // A full disk or a crash while preparing the replacement must leave
      // recovery active. Publish PENDING over the old journal in one rename.
      files.copy(PENDING, DAMAGED);
    }
    files.put(PENDING, previous);
    try {
      check(Arrays.equals(previous, files.get(PENDING)));
      apply(incoming);
      // Single commit point. Before the rename we can replay PENDING and the
      // old UNDO is intact. Afterwards PENDING is gone and UNDO is complete.
      files.move(PENDING, UNDO);
    } catch (IOException | RuntimeException error) {
      recover();
      throw error;
    }
  }
}
