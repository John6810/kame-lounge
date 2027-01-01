package android.os;

public class SystemClock {
  // The desktop renderer advances to a settled frame on demand.
  private static long now = 100000L;

  public static long uptimeMillis() {
    return now;
  }

  public static void advanceFrame() {
    now += 160L;
  }
}
