package local.kame.cinema;

import static local.kame.cinema.Home.*;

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
  private static final int WORKERS = 3;
  private static final int MEMORY = 24 * 1024 * 1024;
  private final Home home;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final ExecutorService workers = Executors.newFixedThreadPool(WORKERS);
  private final LruCache<String, Bitmap> images =
      new LruCache<String, Bitmap>(MEMORY) {
        protected int sizeOf(String k, Bitmap b) {
          return b.getAllocationByteCount();
        }
      };

  // Only the UI thread manages demand. Workers never accumulate a backlog of old rows.
  private final LinkedHashMap<String, Item> visible = new LinkedHashMap<>();
  private final ArrayDeque<Item> waiting = new ArrayDeque<>();
  private final Set<String> running = new HashSet<>();
  private final LruCache<String, Long> failures = new LruCache<>(64);
  private final LinkedHashMap<String, Item> later = new LinkedHashMap<>();
  private final Runnable idle = this::prefetch;
  private String focus = "";

  Artwork(Home home) {
    this.home = home;
  }

  Bitmap get(String key) {
    return images.get(key);
  }

  void begin(Item selected) {
    ui.removeCallbacks(idle);
    visible.clear();
    focus = selected == null ? "" : selected.art;
    warm(selected);
  }

  void warm(Item m) {
    if (m != null && !m.art.isEmpty() && !m.input) visible.putIfAbsent(m.art, m);
  }

  void display() {
    if (workers.isShutdown()) return;
    // Consume each row once per refresh, even if it exceeds the cache capacity.
    waiting.clear();
    waiting.addAll(visible.values());
    later.keySet().removeAll(visible.keySet());
    pump();
  }

  private void pump() {
    while (running.size() < WORKERS && !waiting.isEmpty()) request(waiting.removeFirst());
    scheduleIdle();
  }

  void preload(List<Item> items) {
    later.clear();
    for (Item m : items) {
      if (later.size() >= 12) break;
      if (!m.art.isEmpty() && !visible.containsKey(m.art)) later.putIfAbsent(m.art, m);
    }
    scheduleIdle();
  }

  private void scheduleIdle() {
    ui.removeCallbacks(idle);
    if (!workers.isShutdown() && running.isEmpty() && !later.isEmpty()) ui.postDelayed(idle, 500);
  }

  private void prefetch() {
    if (workers.isShutdown() || home.isFinishing() || home.isDestroyed()) return;
    // Leave room for the visible rows. Start at most one speculative read per idle period.
    if (images.size() > MEMORY - 4 * 1024 * 1024) {
      later.clear();
      return;
    }
    Iterator<Item> it = later.values().iterator();
    while (it.hasNext()) {
      Item next = it.next();
      it.remove();
      if (request(next)) break;
    }
  }

  private boolean request(Item m) {
    String key = m.art;
    if (running.contains(key) || images.get(key) != null) return false;
    Long retry = failures.get(key);
    if (retry != null && retry > SystemClock.uptimeMillis()) return false;
    running.add(key);
    workers.execute(
        () -> {
          Bitmap result = null;
          try {
            result = fetch(m);
          } catch (Exception ignored) {
          }
          Bitmap bitmap = result;
          if (!workers.isShutdown()) ui.post(() -> complete(key, bitmap));
        });
    return true;
  }

  private void complete(String key, Bitmap bitmap) {
    running.remove(key);
    if (workers.isShutdown() || home.isDestroyed() || home.isFinishing()) return;
    if (bitmap == null) {
      failures.put(key, SystemClock.uptimeMillis() + 30000L);
    } else {
      failures.remove(key);
      images.get(focus);
      images.put(key, bitmap);
      if (visible.containsKey(key)) home.screen.postInvalidateOnAnimation();
    }
    pump();
  }

  void shutdownNow() {
    workers.shutdownNow();
    ui.removeCallbacksAndMessages(null);
    images.evictAll();
  }

  private Bitmap fetch(Item m) throws Exception {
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
    String host = u.getHost();
    if (host == null || u.getUserInfo() != null) return null;
    boolean jf =
        m.pkg.equals(J)
            && "content".equals(u.getScheme())
            && "org.jellyfin.androidtv.integration.provider.ImageProvider".equals(u.getAuthority());
    if (!jf
        && !("https".equals(u.getScheme())
            && (m.pkg.equals(C) && host.matches("(.+\\.)?crunchyroll(cdn)?\\.com")
                || m.pkg.equals(A) && host.matches("(.+\\.)?animationdigitalnetwork\\.com"))))
      return null;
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
        if (!tmp.renameTo(f)) return null;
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
