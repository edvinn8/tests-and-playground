package io.github.edvinn8.carradio;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "Start with the car": opens CC Radio when the head unit starts, and can play the last station.
 * Also logs power events (start-up, shutdown, screen, ignition, network) to the button debugger,
 * so we can see how the head unit behaves when the car is turned off and on.
 */
final class CarStart {
    static final String EXTRA_STARTED_BY_CAR = "started_by_car";

    private static final String PREFS = "car";
    private static final String KEY_START = "start_with_car";
    private static final String KEY_AUTOPLAY = "autoplay";
    private static final String KEY_LAST_START = "last_start";
    /** Units often send several start-up signals; act on the first. */
    private static final long DEBOUNCE_MS = 60_000;

    /** Start-up signals. The QUICKBOOT ones come from units that "boot" from a deep sleep. */
    static final String[] START_ACTIONS = {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON",
    };

    /**
     * Logged while the app runs. Besides Android's own, a few ignition ("ACC") names seen on
     * some aftermarket head units; which one, if any, this unit sends is what the log will show.
     */
    static final String[] WATCH_ACTIONS = {
            Intent.ACTION_SCREEN_ON,
            Intent.ACTION_SCREEN_OFF,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_SHUTDOWN,
            "android.intent.action.REBOOT",
            Intent.ACTION_POWER_CONNECTED,
            Intent.ACTION_POWER_DISCONNECTED,
            Intent.ACTION_DREAMING_STARTED,
            Intent.ACTION_DREAMING_STOPPED,
            "android.intent.action.ACC_ON",
            "android.intent.action.ACC_OFF",
            "com.microntek.acc_on",
            "com.microntek.acc_off",
            "com.microntek.bootcheck",
            "com.fyt.boot.ACCON",
            "com.fyt.boot.ACCOFF",
            "com.syu.ms.acc_on",
            "com.syu.ms.acc_off",
            "autochips.intent.action.QB_POWERON",
            "autochips.intent.action.QB_POWEROFF",
            "com.cayboy.action.ACC_ON",
            "com.cayboy.action.ACC_OFF",
    };

    private CarStart() {}

    static boolean isEnabled(Context c) { return prefs(c).getBoolean(KEY_START, false); }
    static void setEnabled(Context c, boolean on) { prefs(c).edit().putBoolean(KEY_START, on).apply(); }
    static boolean isAutoplay(Context c) { return prefs(c).getBoolean(KEY_AUTOPLAY, true); }
    static void setAutoplay(Context c, boolean on) { prefs(c).edit().putBoolean(KEY_AUTOPLAY, on).apply(); }

    /** Android 10+ lets an app open its screen at start-up only with "Display over other apps". */
    static boolean canOpenScreen(Context c) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(c);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Start-up signals, from the manifest. */
    public static final class Receiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = String.valueOf(intent.getAction());
            ButtonLog.addPersistent(context, ButtonLog.SRC_POWER, "received " + action
                    + " " + ButtonLog.describe(intent.getExtras()));
            if (isStartSignal(action)) onCarStarted(context, this::goAsync);
        }
    }

    interface AsyncSource {
        BroadcastReceiver.PendingResult goAsync();
    }

    /** A start-up or ignition-on signal: the car was started. */
    static boolean isStartSignal(String action) {
        for (String a : START_ACTIONS) if (a.equals(action)) return true;
        String lower = action.toLowerCase(Locale.ROOT);
        return lower.contains("acc_on") || lower.endsWith("accon") || lower.endsWith("qb_poweron");
    }

    /** Opens CC Radio (and plays, if set), once per start-up even if several signals arrive. */
    static void onCarStarted(Context context, AsyncSource async) {
        if (!isEnabled(context)) return;
        long now = System.currentTimeMillis();
        long last = prefs(context).getLong(KEY_LAST_START, 0);
        if (Math.abs(now - last) < DEBOUNCE_MS) return;
        prefs(context).edit().putLong(KEY_LAST_START, now).apply();

        if (canOpenScreen(context)) {
            ButtonLog.addPersistent(context, ButtonLog.SRC_POWER, "start with the car: opening CC Radio");
            context.startActivity(new Intent(context, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_STARTED_BY_CAR, true));
        } else if (isAutoplay(context)) {
            // Not allowed to open the screen: play in the background instead.
            ButtonLog.addPersistent(context, ButtonLog.SRC_POWER,
                    "start with the car: no permission to open the screen, playing in the background");
            playLast(context, async == null ? null : async.goAsync());
        } else {
            ButtonLog.addPersistent(context, ButtonLog.SRC_POWER,
                    "start with the car: no permission to open the screen, nothing to do");
        }
    }

    /** Plays the last station without the app's screen. */
    private static void playLast(Context context, BroadcastReceiver.PendingResult pending) {
        Runnable done = () -> {
            if (pending != null) pending.finish();
        };
        Context app = context.getApplicationContext();
        StationStore store = new StationStore(app);
        List<Station> last = store.getLastPlaylist();
        if (last.isEmpty()) {
            done.run();
            return;
        }
        SessionToken token = new SessionToken(app, new ComponentName(app, PlaybackService.class));
        ListenableFuture<MediaController> future = new MediaController.Builder(app, token).buildAsync();
        future.addListener(() -> {
            try {
                MediaController controller = future.get();
                List<MediaItem> items = new ArrayList<>();
                for (Station s : last) items.add(s.toMediaItem());
                controller.setMediaItems(items, Math.min(store.getLastIndex(), last.size() - 1), C.TIME_UNSET);
                controller.prepare();
                controller.play();
                controller.release(); // The service keeps playing.
            } catch (Exception e) {
                ButtonLog.addPersistent(app, ButtonLog.SRC_POWER, "background play failed: " + e);
            } finally {
                done.run();
            }
        }, new Handler(Looper.getMainLooper())::post);
    }

    /** Logs power and network events while the playback service runs. */
    static final class Watcher {
        private final Context context;
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                String action = String.valueOf(intent.getAction());
                ButtonLog.addPersistent(c, ButtonLog.SRC_POWER, action
                        + " " + ButtonLog.describe(intent.getExtras()));
                // The unit woke from sleep with the app still running: same as a start-up.
                if (isStartSignal(action)) onCarStarted(c, null);
            }
        };
        private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network n) {
                ButtonLog.addPersistent(context, ButtonLog.SRC_POWER, "network available");
            }

            @Override
            public void onLost(Network n) {
                ButtonLog.addPersistent(context, ButtonLog.SRC_POWER, "network lost");
            }
        };

        Watcher(Context context) {
            this.context = context.getApplicationContext();
        }

        void start() {
            ButtonLog.addPersistent(context, ButtonLog.SRC_POWER, "playback service started");
            IntentFilter filter = new IntentFilter();
            for (String action : WATCH_ACTIONS) filter.addAction(action);
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    cm.registerDefaultNetworkCallback(network);
                } catch (RuntimeException e) {
                    ButtonLog.add(ButtonLog.SRC_POWER, "network watch failed: " + e);
                }
            }
        }

        void stop() {
            ButtonLog.addPersistent(context, ButtonLog.SRC_POWER, "playback service stopped");
            context.unregisterReceiver(receiver);
            ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
            if (cm != null) {
                try {
                    cm.unregisterNetworkCallback(network);
                } catch (RuntimeException ignored) {
                    // Was not registered.
                }
            }
        }
    }
}
