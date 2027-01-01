package local.kame.cinema;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Enabled service and wake preference are separate facts. */
final class HomeStatus {
  // Service and activity run on the same main thread. Only the two latest
  // timestamps and outcomes survive the process, outside the profile backups.
  static final String FILE = "home_status25";
  static final String EXTRA = "local.kame.cinema.RETURN_REQUEST";
  private static final long RECEIPT_MS = 15000L;
  private static final String[] KEYS = {"home", "wake"};
  private static final Attempt[] latest = new Attempt[KEYS.length];
  private static long sequence = System.nanoTime();

  static Attempt begin(HomeKeyService service, boolean wake) {
    SharedPreferences store = null;
    try {
      store = service.getSharedPreferences(FILE, 0);
    } catch (RuntimeException unavailable) {
      // Recording is optional while storage is unavailable.
    }
    return new Attempt(store, wake);
  }

  static final class Attempt {
    final long token = ++sequence;
    final long started = SystemClock.uptimeMillis();
    final long date = System.currentTimeMillis();
    final int index;
    private final SharedPreferences store;

    Attempt(SharedPreferences store, boolean wake) {
      this.store = store;
      index = wake ? 1 : 0;
      latest[index] = this;
      save("demandé");
    }

    private void save(String outcome) {
      if (store == null) return;
      String name = KEYS[index];
      try {
        store.edit().putLong(name, date).putString(name + ".state", outcome).apply();
      } catch (RuntimeException unavailable) {
        // A diagnostic write must never block a launch or a focus callback.
      }
    }

    private boolean expired() {
      return SystemClock.uptimeMillis() - started > RECEIPT_MS
          || System.currentTimeMillis() - date > RECEIPT_MS;
    }

    void finish(boolean success) {
      if (latest[index] != this) return;
      latest[index] = null;
      if (success && expired()) return;
      save(success ? "confirmé" : "échec");
    }
  }

  static final class Receipts {
    private final Attempt[] received = new Attempt[KEYS.length];

    void receive(Intent intent) {
      if (intent == null || !intent.hasCategory(Intent.CATEGORY_HOME)) return;
      try {
        receive(intent.getLongExtra(EXTRA, 0));
      } catch (RuntimeException invalidExtras) {
        // A caller's extras must never prevent Home from opening.
      }
    }

    void receive(long token) {
      for (Attempt a : latest)
        if (a != null && a.token == token) received[a.index] = a;
    }

    void confirm() {
      for (int i = 0; i < received.length; i++) {
        if (received[i] != null) received[i].finish(true);
        received[i] = null;
      }
    }
  }

  static String lastReturn(Home home) {
    return describe(home, 0);
  }

  static String lastWake(Home home) {
    return describe(home, 1);
  }

  private static String describe(Home home, int index) {
    String key = KEYS[index];
    long date;
    String result;
    try {
      SharedPreferences store = home.getSharedPreferences(FILE, 0);
      date = store.getLong(key, 0);
      result = store.getString(key + ".state", "non confirmé");
    } catch (RuntimeException unavailable) {
      return "À vérifier";
    }
    if (date <= 0) return "Aucun essai";
    Attempt a = latest[index];
    if ("demandé".equals(result)
        && (a == null || a.date != date || a.expired()))
      result = "non confirmé";
    return new SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date(date)) + " · " + result;
  }

  static String service(Home home) {
    if (home.hdmi == null) return "À vérifier"; // Desktop harness, no system service.
    try {
      AccessibilityManager manager = home.getSystemService(AccessibilityManager.class);
      if (manager == null) return "À vérifier";
      for (AccessibilityServiceInfo entry :
          manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
        if (entry == null || entry.getResolveInfo() == null) continue;
        ServiceInfo info = entry.getResolveInfo().serviceInfo;
        if (info != null
            && home.getPackageName().equals(info.packageName)
            && HomeKeyService.class.getName().equals(info.name)) return "Actif";
      }
      return "Désactivé";
    } catch (RuntimeException unavailable) {
      return "À vérifier";
    }
  }

  static String summary(Home home) {
    String status = home.status.isEmpty() ? "À vérifier" : home.status;
    return "Service Home "
        + status.toLowerCase(java.util.Locale.FRANCE)
        + ". Retour au réveil "
        + (home.global.getBoolean(HomeKeyService.WAKE, false) ? "activé" : "désactivé")
        + ". OK ouvre les réglages d’accessibilité.";
  }

  static void open(Home home) {
    if (home.hdmi == null) return;
    try {
      home.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    } catch (RuntimeException unavailable) {
      home.toast("Ouvre Accessibilité depuis les réglages de la TV");
    }
  }
}
