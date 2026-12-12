package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.SharedPreferences;

/** Small display options from Settings. */
final class DisplayPrefs {
    private static final String PREFS = "display";
    private static final String KEY_SHOW_COUNTRY = "show_country";
    private static final String KEY_SHOW_VOLUME = "show_volume";

    private DisplayPrefs() {}

    /** The flag and country under the playing station's name. */
    static boolean showCountry(Context c) { return prefs(c).getBoolean(KEY_SHOW_COUNTRY, true); }

    static void setShowCountry(Context c, boolean on) { prefs(c).edit().putBoolean(KEY_SHOW_COUNTRY, on).apply(); }

    /** The volume buttons on the day and night screens (some head units control volume only themselves). */
    static boolean showVolume(Context c) { return prefs(c).getBoolean(KEY_SHOW_VOLUME, true); }

    static void setShowVolume(Context c, boolean on) { prefs(c).edit().putBoolean(KEY_SHOW_VOLUME, on).apply(); }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
