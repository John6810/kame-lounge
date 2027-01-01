package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;

import android.graphics.Canvas;
import android.graphics.Paint;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;

/** Check the real display strings after layout, including truncation on the TV canvas. */
public final class BrandTest {
  private static List<String> rendered() {
    List<String> labels = new ArrayList<>();
    Canvas frame = new Canvas() {
      @Override public void drawText(String value, float x, float y, Paint paint) {
        labels.add(value);
        super.drawText(value, x, y, paint);
      }
    };
    try {
      h.screen.onDraw(frame);
      return labels;
    } finally {
      frame.dispose();
    }
  }

  public static void main(String[] args) throws Exception {
    if (!BrandTest.class.desiredAssertionStatus()) throw new IllegalStateException("Utiliser -ea");
    Element manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new File("AndroidManifest.xml")).getDocumentElement();
    Element app = (Element) manifest.getElementsByTagName("application").item(0);
    Element service = (Element) app.getElementsByTagName("service").item(0);
    assert manifest.getAttribute("package").equals("local.kame.cinema");
    assert manifest.getAttribute("android:versionName").equals(Brand.VERSION);
    assert Brand.NAME.equals("Kame Lounge") && app.getAttribute("android:label").equals(Brand.NAME);
    assert service.getAttribute("android:label").equals("Kame Lounge • Bouton Home");
    assert Brand.exportName("test").equals("Kame-Lounge-" + Brand.VERSION + "-test.kame");
    assert Brand.BACKUPS.equals("Sauvegardes Kame Lounge");

    Usage25Test.start25();
    assert rendered().contains("KL");
    keys(BACK);
    List<String> menu = rendered();
    assert menu.contains("Kame") && menu.contains("Lounge");
    draw("lounge-menu");
    for (boolean large : new boolean[] {false, true}) {
      h.prefs.edit().putBoolean("large", large).apply();
      SalonTest.setting(Home.WAKE);
      assert rendered().contains("Afficher Kame Lounge au réveil");
      SalonTest.setting(Home.DIAG);
      assert rendered().contains("Diagnostic Kame Lounge");
      keys(OK);
      assert rendered().contains("Diagnostic Kame Lounge");
      keys(BACK);
    }
    System.out.println("BrandTest OK (nom Android, service Home, menus, diagnostic et export)");
  }
}
