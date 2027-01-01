package local.kame.cinema;

import android.content.Context;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Handler;
import android.os.Looper;
import java.util.*;
import java.util.concurrent.*;
import local.kame.cinema.Home.Item;

/** No tuning or CEC commands. Observe only inputs made visible by Android TV. */
final class HdmiWatcher extends TvInputManager.TvInputCallback {
  // Process-wide cap also applies when Android recreates Home during a stuck call.
  private static final Executor READERS = InputRefresh.readers();
  private final Handler ui = new Handler(Looper.getMainLooper());
  private final Home home;
  private TvInputManager manager;
  private final InputRefresh<List<Item>> refresh;
  private boolean registered, closed;

  HdmiWatcher(Home home) {
    this.home = home;
    Context app = home.getApplicationContext();
    refresh =
        new InputRefresh<>(
            READERS,
            ui::post,
            () -> read(app),
            home::publishInputs,
            ui::postDelayed,
            ui::removeCallbacks);
  }

  void start() {
    if (closed) return;
    home.beginInputs();
    if (!registered) {
      try {
        manager = home.getApplicationContext().getSystemService(TvInputManager.class);
        if (manager == null) {
          refresh.stop();
          home.publishInputs(null, false);
          return;
        }
        manager.registerCallback(this, ui);
        registered = true;
      } catch (RuntimeException unavailable) {
        // Timed checks still work on devices that refuse callback registration.
      }
    }
    refresh.start();
  }

  void close() {
    closed = true;
    stop();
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
    ui.removeCallbacksAndMessages(null);
  }

  @Override
  public void onInputAdded(String id) {
    refresh.changed();
  }

  @Override
  public void onInputRemoved(String id) {
    if (refresh.removed()) home.inputRemoved(id);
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

  private static List<Item> read(Context app) {
    try {
      TvInputManager manager = app.getSystemService(TvInputManager.class);
      if (manager == null) return null;
      List<TvInputInfo> all = new ArrayList<>(manager.getTvInputList());
      all.removeIf(t -> !t.isPassthroughInput() || t.isHidden(app));
      Set<String> parents = new HashSet<>();
      for (TvInputInfo t : all) if (t.getParentId() != null) parents.add(t.getParentId());
      List<Item> result = new ArrayList<>();
      for (TvInputInfo t : all) {
        if (parents.contains(t.getId())) continue;
        Item a = new Item();
        a.input = true;
        a.id = t.getId();
        CharSequence name = t.loadCustomLabel(app);
        if (name == null || name.length() == 0) name = t.loadLabel(app);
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
