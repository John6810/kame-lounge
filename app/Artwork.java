package local.kame.cinema;

import static local.kame.cinema.Home.*;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.util.LruCache;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

final class Artwork {
  private static final Executor WORKERS = ArtworkReads.readers();
  private static final int MEMORY = 24 * 1024 * 1024;
  private final Home home;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ArtworkReads<Bitmap> reads =
      new ArtworkReads<>(WORKERS, ui::post, ui::postDelayed, ui::removeCallbacks, this::complete);
  private final LruCache<String, Bitmap> images =
      new LruCache<String, Bitmap>(MEMORY) {
        protected int sizeOf(String k, Bitmap b) {
          return b.getAllocationByteCount();
        }
      };

  // Only the UI thread manages demand. Workers never accumulate a backlog of old rows.
  private final LinkedHashMap<String, Item> visible = new LinkedHashMap<>();
  private final ArtworkQueue<Item> queue;

  private final LruCache<String, Long> failures = new LruCache<>(64);

  private String focus = "";
  private long nextRetry;
  private final Runnable retry = () -> {
    nextRetry = 0;
    display();
  };

  Artwork(Home home) {
    this.home = home;
    queue =
        new ArtworkQueue<>(
            ArtworkReads.NORMAL,
            m -> m.art,
            this::request,
            idle -> ui.postDelayed(idle, 500),
            ui::removeCallbacks,
            () -> images.size() <= MEMORY - 4 * 1024 * 1024);
  }

  void pause() {
    ui.removeCallbacks(retry);
    nextRetry = 0;
    queue.pause();
  }

  void resume() {
    queue.resume();
    display();
    home.screen.postInvalidateOnAnimation();
  }

  Bitmap get(String key) {
    return images.get(key);
  }

  String status() {
    return String.format(
        Locale.FRANCE, "%.1f / %d Mio", images.size() / 1048576.0, MEMORY / 1048576);
  }

  void begin(Item selected) {
    visible.clear();
    focus = selected == null ? "" : selected.art;
    warm(selected);
  }

  void warm(Item m) {
    if (m != null && !m.art.isEmpty() && !m.input) visible.putIfAbsent(m.art, m);
  }

  void display() {
    queue.display(visible, focus);
  }

  void preload(List<Item> items) {
    queue.preload(items, visible.keySet());
  }

  private boolean request(Item m) {
    String key = m.art;
    if (home.isFinishing() || home.isDestroyed() || images.get(key) != null)
      return false;
    Long retry = failures.get(key);
    if (retry != null && retry > SystemClock.uptimeMillis()) {
      retryVisible(key, retry);
      return false;
    }
    Context app = home.getApplicationContext();
    if (reads.start(key, () -> fetch(app, m))) return true;
    // The physical pool is still full. Do not retain a queued row, only revisit
    // what is visible when capacity might have returned.
    retryVisible(key, SystemClock.uptimeMillis() + 2000L);
    return false;
  }

  private void retryVisible(String key, long at) {
    if (!queue.isActive() || !visible.containsKey(key) || (nextRetry != 0 && nextRetry <= at))
      return;
    nextRetry = at;
    ui.removeCallbacks(retry);
    ui.postAtTime(retry, at);
  }

  private void complete(String key, Bitmap bitmap) {
    if (home.isDestroyed() || home.isFinishing()) return;
    if (bitmap == null) {
      long at = SystemClock.uptimeMillis() + 30000L;
      failures.put(key, at);
      retryVisible(key, at);
    } else {
      failures.remove(key);
      images.get(focus);
      images.put(key, bitmap);
      if (queue.isActive() && visible.containsKey(key)) home.screen.postInvalidateOnAnimation();
    }
    queue.complete(key);
  }

  void shutdownNow() {
    pause();
    reads.close();
    ui.removeCallbacksAndMessages(null);
    images.evictAll();
  }

  private static Bitmap fetch(Context home, Item m) throws Exception {
    if (m.app) {
      PackageManager pm = home.getPackageManager();
      Drawable d = pm.getApplicationBanner(m.pkg);
      if (d == null) d = pm.getApplicationIcon(m.pkg);
      Bitmap b =
          Bitmap.createBitmap(
              d.getIntrinsicWidth() > d.getIntrinsicHeight() ? 320 : 180,
              180,
              Bitmap.Config.ARGB_8888);
      d.setBounds(0, 0, b.getWidth(), 180);
      d.draw(new Canvas(b));
      return b;
    }
    Uri u = Uri.parse(m.art);
    String owner = m.imageProvider();
    if (!Item.acceptsImage(owner, u)) return null;
    boolean jf = J.equals(owner);
    File f =
        new File(
            home.getCacheDir(),
            android.util.Base64.encodeToString(
                java.security.MessageDigest.getInstance("SHA-256").digest(m.art.getBytes("UTF-8")),
                11));
    if (!f.exists() || System.currentTimeMillis() - f.lastModified() > 86400000L) {
      HttpURLConnection conn = null;
      File tmp = File.createTempFile("img", ".part", home.getCacheDir());
      try {
        if (!jf) {
          conn = (HttpURLConnection) new URL(m.art).openConnection();
          conn.setConnectTimeout(4000);
          conn.setReadTimeout(4500);
          conn.setInstanceFollowRedirects(false);
          if (conn.getResponseCode() != 200) return null;
        }
        try (InputStream is =
                jf ? home.getContentResolver().openInputStream(u) : conn.getInputStream();
            FileOutputStream os = new FileOutputStream(tmp)) {
          byte[] buf = new byte[16384];
          int n, total = 0;
          while ((n = is.read(buf)) != -1) {
            if (Thread.currentThread().isInterrupted() || (total += n) > 4194304) return null;
            os.write(buf, 0, n);
          }
        }
        if (Thread.currentThread().isInterrupted() || !tmp.renameTo(f)) return null;
      } finally {
        tmp.delete();
        if (conn != null) conn.disconnect();
      }
    }
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    BitmapFactory.decodeFile(f.getPath(), o);
    if (o.outWidth <= 0 || o.outHeight <= 0) {
      f.delete();
      return null;
    }
    o.inJustDecodeBounds = false;
    o.inSampleSize = 1;
    while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 768) o.inSampleSize *= 2;
    Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
    if (b == null) f.delete();
    return b;
  }

  void trimCache() {
    File[] files = home.getCacheDir().listFiles((dir, name) -> name.matches("[A-Za-z0-9_-]{43}"));
    if (files == null) return;
    Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
    long size = 0;
    for (File f : files) if ((size += f.length()) > 67108864) f.delete();
  }
}
