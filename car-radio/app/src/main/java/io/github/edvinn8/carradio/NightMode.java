package io.github.edvinn8.carradio;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.location.Location;
import android.location.LocationManager;

import java.util.Calendar;
import java.util.Locale;

/**
 * Decides whether the night screen is shown. Three modes:
 * MANUAL (the moon/sun button), SYSTEM (Android's dark theme; on some head units it follows the
 * headlights) and SUN (dark between sunset and sunrise, computed on the device from the date
 * and the last known location). In the automatic modes the button still works: it overrides
 * the automatic choice until the next automatic switch.
 */
public final class NightMode {
    public static final String MANUAL = "manual";
    public static final String SYSTEM = "system";
    public static final String SUN = "sun";

    /** Used for sunrise/sunset until the device shares a location. */
    public static final double DEFAULT_LAT = 44.8125, DEFAULT_LNG = 20.4612; // Belgrade

    private static final String PREFS = "settings";
    private static final String KEY_MODE = "night_mode";
    private static final String KEY_MANUAL_NIGHT = "night_manual";
    private static final String KEY_OVERRIDE = "night_override";
    private static final String KEY_OVERRIDE_AUTO = "night_override_auto_state";
    private static final String KEY_LAT = "location_lat";
    private static final String KEY_LNG = "location_lng";

    private final Context context;
    private final SharedPreferences prefs;

    public NightMode(Context context) {
        this.context = context;
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public String getMode() {
        String mode = prefs.getString(KEY_MODE, MANUAL);
        return "schedule".equals(mode) ? SUN : mode; // 0.5.x had a fixed schedule instead.
    }

    public void setMode(String mode) {
        prefs.edit().putString(KEY_MODE, mode).remove(KEY_OVERRIDE).remove(KEY_OVERRIDE_AUTO).apply();
    }

    /** Whether the night screen should show right now. */
    public boolean isNight() {
        String mode = getMode();
        if (MANUAL.equals(mode)) return prefs.getBoolean(KEY_MANUAL_NIGHT, false);
        boolean auto = automaticState(mode);
        if (prefs.contains(KEY_OVERRIDE)) {
            // An override lasts until the automatic state flips (e.g. at sunset).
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
        return today().isNight(now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE));
    }

    // ---- Sunrise / sunset --------------------------------------------------------------------

    public SunTimes today() {
        return SunTimes.forDay(Calendar.getInstance(), getLatitude(), getLongitude());
    }

    public boolean hasDeviceLocation() { return prefs.contains(KEY_LAT); }

    public double getLatitude() { return prefs.getFloat(KEY_LAT, (float) DEFAULT_LAT); }

    public double getLongitude() { return prefs.getFloat(KEY_LNG, (float) DEFAULT_LNG); }

    public boolean hasLocationPermission() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Stores the device's last known location, if allowed. Cheap: no GPS fix is requested;
     * a head unit's navigation keeps this fresh. A rough position is all sunrise/sunset needs.
     */
    @SuppressWarnings("MissingPermission")
    public void refreshLocation() {
        if (!hasLocationPermission()) return;
        LocationManager lm = (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return;
        Location best = null;
        for (String provider : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(provider);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException | IllegalArgumentException ignored) {
                // Provider not usable; try the next one.
            }
        }
        if (best != null) {
            prefs.edit().putFloat(KEY_LAT, (float) best.getLatitude())
                    .putFloat(KEY_LNG, (float) best.getLongitude()).apply();
        }
    }

    public static String format(int minutes) {
        return minutes < 0 ? "–" : String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }
}
