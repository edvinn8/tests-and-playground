package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import java.util.Calendar;

/**
 * Decides whether the night screen is shown. Three modes:
 * MANUAL (the moon/sun button), SYSTEM (Android's dark theme; on some head units it follows the
 * headlights) and SCHEDULE (night between two times of day). In the automatic modes the button
 * still works: it overrides the automatic choice until the next automatic switch.
 */
public final class NightMode {
    public static final String MANUAL = "manual";
    public static final String SYSTEM = "system";
    public static final String SCHEDULE = "schedule";

    private static final String PREFS = "settings";
    private static final String KEY_MODE = "night_mode";
    private static final String KEY_MANUAL_NIGHT = "night_manual";
    private static final String KEY_START = "night_start_minutes";
    private static final String KEY_END = "night_end_minutes";
    private static final String KEY_OVERRIDE = "night_override";
    private static final String KEY_OVERRIDE_AUTO = "night_override_auto_state";

    private final Context context;
    private final SharedPreferences prefs;

    public NightMode(Context context) {
        this.context = context;
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getMode() { return prefs.getString(KEY_MODE, MANUAL); }

    public void setMode(String mode) {
        prefs.edit().putString(KEY_MODE, mode).remove(KEY_OVERRIDE).remove(KEY_OVERRIDE_AUTO).apply();
    }

    /** Minutes after midnight. Default night: 20:00 to 07:00. */
    public int getStartMinutes() { return prefs.getInt(KEY_START, 20 * 60); }

    public int getEndMinutes() { return prefs.getInt(KEY_END, 7 * 60); }

    public void setSchedule(int startMinutes, int endMinutes) {
        prefs.edit().putInt(KEY_START, startMinutes).putInt(KEY_END, endMinutes)
                .remove(KEY_OVERRIDE).remove(KEY_OVERRIDE_AUTO).apply();
    }

    /** Whether the night screen should show right now. */
    public boolean isNight() {
        String mode = getMode();
        if (MANUAL.equals(mode)) return prefs.getBoolean(KEY_MANUAL_NIGHT, false);
        boolean auto = automaticState(mode);
        if (prefs.contains(KEY_OVERRIDE)) {
            // An override lasts until the automatic state flips (e.g. the next sunset time).
            if (prefs.getBoolean(KEY_OVERRIDE_AUTO, auto) == auto) return prefs.getBoolean(KEY_OVERRIDE, auto);
            prefs.edit().remove(KEY_OVERRIDE).remove(KEY_OVERRIDE_AUTO).apply();
        }
        return auto;
    }

    /** The moon/sun button. */
    public void setNightByUser(boolean night) {
        String mode = getMode();
        if (MANUAL.equals(mode)) {
            prefs.edit().putBoolean(KEY_MANUAL_NIGHT, night).apply();
        } else {
            prefs.edit().putBoolean(KEY_OVERRIDE, night)
                    .putBoolean(KEY_OVERRIDE_AUTO, automaticState(mode)).apply();
        }
    }

    private boolean automaticState(String mode) {
        if (SYSTEM.equals(mode)) {
            int uiMode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return uiMode == Configuration.UI_MODE_NIGHT_YES;
        }
        Calendar now = Calendar.getInstance();
        int minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        return inWindow(minutes, getStartMinutes(), getEndMinutes());
    }

    /** True if minutes falls in [start, end), where the window may wrap past midnight. */
    static boolean inWindow(int minutes, int start, int end) {
        if (start == end) return false;
        return start < end ? minutes >= start && minutes < end : minutes >= start || minutes < end;
    }

    public static String format(int minutes) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }
}
