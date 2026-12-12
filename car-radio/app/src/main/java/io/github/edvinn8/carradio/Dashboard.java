package io.github.edvinn8.carradio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shows the playing station on the car's instrument cluster (the MFD's AUDIO screen).
 *
 * <p>MTC head units with a CAN decoder forward {@code com.microntek.canbusdisplay} broadcasts to
 * the cluster: "radio" shows an FM frequency, "music" a track number. Plain broadcasts, no
 * permission. Internet stations have no frequency, so each gets one: set by the user, read from
 * the name ("Radio X 98.5"), or a stable made-up one.
 *
 * <p>Only sent while CC Radio has the audio: on play, on station change, and "off" on stop,
 * when another source takes over ({@code com.microntek.bootcheck}) or at power-off.
 */
final class Dashboard {
    private static final String TAG = "Dashboard";
    static final String ACTION_DISPLAY = "com.microntek.canbusdisplay";
    /** MTC: sent when a source app takes over; extra "class" = its package, or "poweroff". */
    private static final String ACTION_SOURCE = "com.microntek.bootcheck";

    static final String MODE_OFF = "off";
    static final String MODE_FREQUENCY = "frequency";
    static final String MODE_TRACK = "track";

    private static final String PREFS = "dashboard";
    private static final String KEY_MODE = "mode";
    private static final String KEY_FREQ_PREFIX = "freq_";

    /** FM band in the decoder's units (10 kHz): 87.50 to 108.00 MHz. */
    static final int FREQ_MIN = 8750;
    static final int FREQ_MAX = 10800;
    private static final int FREQ_STEP = 10; // 0.1 MHz
    /** "98.5", "104,1" or "98.55" in a station name. */
    private static final Pattern NAME_FREQ = Pattern.compile("(?<![\\d.,])(\\d{2,3})[.,](\\d{1,2})(?![\\d])");

    private final Context context;
    private final Player player;
    private final SharedPreferences prefs;
    /** The mode we last switched the cluster to, or null if we are not showing anything. */
    private String shownMode;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onPlayWhenReadyChanged(boolean playWhenReady, int reason) {
            update();
        }

        @Override
        public void onMediaItemTransition(MediaItem mediaItem, int reason) {
            if (shownMode != null) sendStation();
            else update();
        }
    };

    private final BroadcastReceiver sourceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            String owner = intent.getStringExtra("class");
            if (owner == null || owner.equals(c.getPackageName())) return;
            // Another source (or power-off): give the cluster back before it sends its own.
            Log.i(TAG, "source changed to " + owner);
            hide();
        }
    };

    /** Settings changes: the mode, or a station's frequency. Kept as a field (weakly held by prefs). */
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener = (p, key) -> {
        if (KEY_MODE.equals(key)) {
            hide();
            update();
        } else if (key != null && key.startsWith(KEY_FREQ_PREFIX) && shownMode != null) {
            sendStation();
        }
    };

    Dashboard(Context context, Player player) {
        this.context = context;
        this.player = player;
        this.prefs = prefs(context);
    }

    void start() {
        player.addListener(playerListener);
        prefs.registerOnSharedPreferenceChangeListener(prefsListener);
        // Exported: the MTC system sends it.
        ContextCompat.registerReceiver(context, sourceReceiver, new IntentFilter(ACTION_SOURCE),
                ContextCompat.RECEIVER_EXPORTED);
    }

    void stop() {
        hide();
        player.removeListener(playerListener);
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        context.unregisterReceiver(sourceReceiver);
    }

    // ---- Settings ------------------------------------------------------------------------------

    static String mode(Context c) {
        return prefs(c).getString(KEY_MODE, MODE_FREQUENCY);
    }

    static void setMode(Context c, String mode) {
        prefs(c).edit().putString(KEY_MODE, mode).apply();
    }

    /** The frequency shown for a station (10 kHz units, e.g. 9850). */
    static int frequency(Context c, String stationId, String name) {
        int set = prefs(c).getInt(KEY_FREQ_PREFIX + stationId, 0);
        if (set > 0) return set;
        int fromName = frequencyInName(name);
        return fromName > 0 ? fromName : madeUpFrequency(stationId);
    }

    /** True if the user set this station's frequency (not worked out automatically). */
    static boolean hasOwnFrequency(Context c, String stationId) {
        return prefs(c).getInt(KEY_FREQ_PREFIX + stationId, 0) > 0;
    }

    /** Sets the station's frequency, or with 0 goes back to the automatic one. */
    static void setFrequency(Context c, String stationId, int frequency) {
        SharedPreferences.Editor edit = prefs(c).edit();
        if (frequency > 0) edit.putInt(KEY_FREQ_PREFIX + stationId, frequency);
        else edit.remove(KEY_FREQ_PREFIX + stationId);
        edit.apply();
    }

    /** "98.5" from 9850; "98.55" when it has hundredths. */
    static String formatMhz(int frequency) {
        return frequency % 10 == 0
                ? String.format(Locale.ROOT, "%d.%d", frequency / 100, frequency / 10 % 10)
                : String.format(Locale.ROOT, "%d.%02d", frequency / 100, frequency % 100);
    }

    /** 9850 from "98.5" or "98,5"; 0 if it's not a number in the FM band. */
    static int parseMhz(String text) {
        try {
            double mhz = Double.parseDouble(text.trim().replace(',', '.'));
            int frequency = (int) Math.round(mhz * 100);
            return frequency >= FREQ_MIN && frequency <= FREQ_MAX ? frequency : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** A real FM frequency written in the station's name, e.g. "Naxi Radio 96.9", or 0. */
    static int frequencyInName(String name) {
        if (name == null || name.isEmpty()) return 0;
        Matcher m = NAME_FREQ.matcher(name);
        while (m.find()) {
            int frequency = parseMhz(m.group(1) + "." + m.group(2));
            if (frequency > 0) return frequency;
        }
        return 0;
    }

    /** The same made-up frequency for a station every time, on a 0.1 MHz step. */
    static int madeUpFrequency(String stationId) {
        int steps = (FREQ_MAX - FREQ_MIN) / FREQ_STEP + 1;
        return FREQ_MIN + Math.floorMod(String.valueOf(stationId).hashCode(), steps) * FREQ_STEP;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Sending -------------------------------------------------------------------------------

    /** Shows or clears the cluster to match the player and the setting. */
    private void update() {
        boolean active = player.getPlayWhenReady() && player.getCurrentMediaItem() != null;
        String mode = mode(context);
        if (!active || MODE_OFF.equals(mode)) {
            hide();
        } else if (shownMode == null) {
            shownMode = mode;
            send(MODE_TRACK.equals(mode) ? "music-on" : "radio-on");
            sendStation();
        }
    }

    private void hide() {
        if (shownMode == null) return;
        send(MODE_TRACK.equals(shownMode) ? "music-off" : "radio-off");
        shownMode = null;
    }

    private void sendStation() {
        MediaItem item = player.getCurrentMediaItem();
        if (item == null || shownMode == null) return;
        Intent intent = new Intent(ACTION_DISPLAY);
        if (MODE_TRACK.equals(shownMode)) {
            intent.putExtra("type", "music")
                    .putExtra("all", player.getMediaItemCount())
                    .putExtra("cur", player.getCurrentMediaItemIndex() + 1)
                    .putExtra("time", (int) Math.max(0, Math.min(Integer.MAX_VALUE, player.getCurrentPosition())));
        } else {
            CharSequence title = item.mediaMetadata.title;
            intent.putExtra("type", "radio")
                    .putExtra("group", 0) // FM1
                    .putExtra("fre", frequency(context, item.mediaId, title == null ? "" : title.toString()));
        }
        send(intent);
    }

    private void send(String type) {
        send(new Intent(ACTION_DISPLAY).putExtra("type", type));
    }

    private void send(@NonNull Intent intent) {
        String text = ButtonLog.describe(intent.getExtras());
        Log.i(TAG, text);
        ButtonLog.add(ButtonLog.SRC_DASHBOARD, text);
        context.sendBroadcast(intent);
    }
}
