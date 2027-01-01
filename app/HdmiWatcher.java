package local.kame.cinema;

import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.*;
import local.kame.cinema.Home.Item;

/** No tuning or CEC commands. Observe only inputs made visible by Android TV. */
final class HdmiWatcher extends TvInputManager.TvInputCallback {
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final Home home;
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final TvInputManager manager;
  private final InputRefresh<List<Item>> refresh;
  private boolean registered;

  HdmiWatcher(Home home) {
    this.home = home;
    manager = home.getSystemService(TvInputManager.class);
    refresh =
        new InputRefresh<>(
            worker,
            ui::post,
            this::read,
            home::publishInputs,
            ui::postDelayed,
            ui::removeCallbacks);
  }

  void start() {
    if (worker.isShutdown()) return;
    home.beginInputs();
    if (manager == null) {
      home.publishInputs(null, false);
      return;
    }
    if (!registered) {
      try {
        manager.registerCallback(this, ui);
        registered = true;
      } catch (RuntimeException unavailable) {
        // Timed checks still work on devices that refuse callback registration.
      }
    }
    refresh.start();
  }

  void close() {
    stop();
    worker.shutdownNow();
    ui.removeCallbacksAndMessages(null);
  }

  void stop() {
    refresh.stop();
    if (registered) {
      try {
        manager.unregisterCallback(this);
      } catch (RuntimeException ignored) {
      }
      registered = false;
    }
  }

  @Override
  public void onInputAdded(String id) {
    refresh.changed();
  }

  @Override
  public void onInputRemoved(String id) {
    refresh.changed();
  }

  @Override
  public void onInputUpdated(String id) {
    refresh.changed();
  }

  @Override
  public void onTvInputInfoUpdated(TvInputInfo info) {
    refresh.changed();
  }

  @Override
  public void onInputStateChanged(String id, int state) {
    refresh.changed();
  }

  private List<Item> read() {
    try {
      List<TvInputInfo> all = new ArrayList<>(manager.getTvInputList());
      all.removeIf(t -> !t.isPassthroughInput() || t.isHidden(home));
      Set<String> parents = new HashSet<>();
      for (TvInputInfo t : all) if (t.getParentId() != null) parents.add(t.getParentId());
      List<Item> result = new ArrayList<>();
      for (TvInputInfo t : all) {
        if (parents.contains(t.getId())) continue;
        Item a = new Item();
        a.input = true;
        a.id = t.getId();
        CharSequence name = t.loadCustomLabel(home);
        if (name == null || name.length() == 0) name = t.loadLabel(home);
        a.title = name == null ? "Entrée TV" : name.toString();
        a.state = manager.getInputState(a.id);
        a.extra =
            a.state == TvInputManager.INPUT_STATE_CONNECTED
                ? "Connectée"
                : a.state == TvInputManager.INPUT_STATE_CONNECTED_STANDBY
                    ? "En veille"
                    : "Déconnectée";
        result.add(a);
      }
      return result;
    } catch (RuntimeException changing) {
      // An input may be removed between getTvInputList and getInputState.
      // Never replace a complete snapshot with a truncated one.
      return null;
    }
  }
}
