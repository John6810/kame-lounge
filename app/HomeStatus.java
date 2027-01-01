package local.kame.cinema;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;

/** Enabled service and wake preference are separate facts. */
final class HomeStatus {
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
