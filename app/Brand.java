package local.kame.cinema;

/** Display strings only. Keep the existing app ID, profile keys and backup format stable. */
final class Brand {
  static final String NAME = "Kame Lounge";
  static final String VERSION = "2.5.1";
  static final String DIAGNOSTIC = "Diagnostic " + NAME;
  static final String BACKUPS = "Sauvegardes " + NAME;

  static String exportName(String stamp) {
    return NAME.replace(' ', '-') + "-" + VERSION + "-" + stamp + ".kame";
  }

  private Brand() {}
}
