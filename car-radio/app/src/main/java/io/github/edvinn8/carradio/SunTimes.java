package io.github.edvinn8.carradio;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Sunrise and sunset for a date and place, computed on the device (no internet needed).
 * The standard "Almanac for Computers" algorithm, accurate to a few minutes; the sun is up
 * when its centre is above -0.833° (refraction and the sun's radius included).
 */
public final class SunTimes {
    private static final double ZENITH = 90.833;

    /** Times in minutes after local midnight; -1 if the sun does not rise / set that day. */
    public final int sunriseMinutes;
    public final int sunsetMinutes;
    /** True on days the sun stays up (midnight sun) or down (polar night). */
    public final boolean alwaysUp, alwaysDown;

    private SunTimes(int rise, int set, boolean alwaysUp, boolean alwaysDown) {
        this.sunriseMinutes = rise;
        this.sunsetMinutes = set;
        this.alwaysUp = alwaysUp;
        this.alwaysDown = alwaysDown;
    }

    public static SunTimes forDay(Calendar day, double latitude, double longitude) {
        int dayOfYear = day.get(Calendar.DAY_OF_YEAR);
        Double rise = utcHours(dayOfYear, latitude, longitude, true);
        Double set = utcHours(dayOfYear, latitude, longitude, false);
        if (rise == null || set == null) {
            // cos(H) out of range: the sun never crosses the horizon. Which way depends on the
            // declination relative to the latitude; checking at local noon is enough.
            boolean up = sunAltitudeAtNoon(dayOfYear, latitude) > 0;
            return new SunTimes(-1, -1, up, !up);
        }
        return new SunTimes(toLocalMinutes(day, rise), toLocalMinutes(day, set), false, false);
    }

    /** Whether it is night at the given moment. */
    public boolean isNight(int minutesNow) {
        if (alwaysUp) return false;
        if (alwaysDown) return true;
        if (sunriseMinutes <= sunsetMinutes) {
            return minutesNow < sunriseMinutes || minutesNow >= sunsetMinutes;
        }
        // Wrapped around midnight (far east/west of the time zone's meridian).
        return minutesNow >= sunsetMinutes && minutesNow < sunriseMinutes;
    }

    private static Double utcHours(int dayOfYear, double lat, double lng, boolean rising) {
        double lngHour = lng / 15;
        double t = dayOfYear + ((rising ? 6 : 18) - lngHour) / 24;
        double m = 0.9856 * t - 3.289;
        double l = mod(m + 1.916 * sin(m) + 0.020 * sin(2 * m) + 282.634, 360);
        double ra = mod(Math.toDegrees(Math.atan(0.91764 * tan(l))), 360);
        ra = (ra + (Math.floor(l / 90) * 90 - Math.floor(ra / 90) * 90)) / 15;
        double sinDec = 0.39782 * sin(l);
        double cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (cos(ZENITH) - sinDec * sin(lat)) / (cosDec * cos(lat));
        if (cosH > 1 || cosH < -1) return null;
        double h = rising ? 360 - Math.toDegrees(Math.acos(cosH)) : Math.toDegrees(Math.acos(cosH));
        double localMeanTime = h / 15 + ra - 0.06571 * t - 6.622;
        return mod(localMeanTime - lngHour, 24);
    }

    private static double sunAltitudeAtNoon(int dayOfYear, double lat) {
        double declination = -23.44 * Math.cos(Math.toRadians(360.0 / 365 * (dayOfYear + 10)));
        return 90 - Math.abs(lat - declination);
    }

    private static int toLocalMinutes(Calendar day, double utcHours) {
        TimeZone zone = day.getTimeZone();
        Calendar noon = (Calendar) day.clone();
        noon.set(Calendar.HOUR_OF_DAY, 12);
        double offsetHours = zone.getOffset(noon.getTimeInMillis()) / 3_600_000.0;
        return (int) Math.round(mod(utcHours + offsetHours, 24) * 60) % (24 * 60);
    }

    private static double sin(double deg) { return Math.sin(Math.toRadians(deg)); }
    private static double cos(double deg) { return Math.cos(Math.toRadians(deg)); }
    private static double tan(double deg) { return Math.tan(Math.toRadians(deg)); }
    private static double mod(double a, double n) { return ((a % n) + n) % n; }
}
