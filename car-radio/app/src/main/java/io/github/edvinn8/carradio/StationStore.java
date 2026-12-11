package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps the station lists: favorites ("My stations"), the last list fetched from
 * radio-browser.info, and the list the player was last playing (for steering-wheel resume).
 */
public final class StationStore {
    private static final String TAG = "StationStore";
    private static final String PREFS = "stations";
    private static final String KEY_FAVORITES = "favorites";
    private static final String KEY_LAST_PLAYLIST = "last_playlist";
    private static final String KEY_LAST_INDEX = "last_index";
    private static final String BROWSE_CACHE = "browse_cache.json";
    private static final String KEY_BROWSE_UPDATED = "browse_updated_at";

    /** radio-browser.info is a free, community-run directory with several mirrors. */
    private static final String[] API_HOSTS = {
            "de1.api.radio-browser.info",
            "de2.api.radio-browser.info",
            "fi1.api.radio-browser.info",
            "nl1.api.radio-browser.info",
    };
    public static final String COUNTRY_CODE = "RS";
    private static final String USER_AGENT = "CarRadio/0.1 (Android POC)";

    private final Context context;
    private final SharedPreferences prefs;

    public StationStore(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Favorites -------------------------------------------------------------------------

    public List<Station> getFavorites() {
        return parseList(prefs.getString(KEY_FAVORITES, "[]"));
    }

    public Set<String> getFavoriteIds() {
        Set<String> ids = new HashSet<>();
        for (Station s : getFavorites()) ids.add(s.id);
        return ids;
    }

    /** Adds the station to favorites, or removes it if it is there. Returns true if now a favorite. */
    public boolean toggleFavorite(Station station) {
        List<Station> favorites = getFavorites();
        for (int i = 0; i < favorites.size(); i++) {
            if (favorites.get(i).id.equals(station.id)) {
                favorites.remove(i);
                prefs.edit().putString(KEY_FAVORITES, toJson(favorites)).apply();
                return false;
            }
        }
        favorites.add(station);
        prefs.edit().putString(KEY_FAVORITES, toJson(favorites)).apply();
        return true;
    }

    /**
     * Refreshes saved favorites with the directory's latest data for the same stations
     * (stream URL, logo, website), so they don't go stale.
     */
    public void updateFavoritesFrom(List<Station> fresh) {
        List<Station> favorites = getFavorites();
        boolean changed = false;
        for (int i = 0; i < favorites.size(); i++) {
            for (Station s : fresh) {
                if (s.id.equals(favorites.get(i).id)) {
                    favorites.set(i, s);
                    changed = true;
                    break;
                }
            }
        }
        if (changed) prefs.edit().putString(KEY_FAVORITES, toJson(favorites)).apply();
    }

    // ---- Last playlist (playback resumption) ---------------------------------------------

    public void saveLastPlaylist(List<Station> playlist, int index) {
        prefs.edit()
                .putString(KEY_LAST_PLAYLIST, toJson(playlist))
                .putInt(KEY_LAST_INDEX, index)
                .apply();
    }

    public void saveLastIndex(int index) {
        prefs.edit().putInt(KEY_LAST_INDEX, index).apply();
    }

    public List<Station> getLastPlaylist() {
        return parseList(prefs.getString(KEY_LAST_PLAYLIST, "[]"));
    }

    public int getLastIndex() {
        return prefs.getInt(KEY_LAST_INDEX, 0);
    }

    // ---- Browse (radio-browser.info) -------------------------------------------------------

    /** The last list fetched from the internet, so the app still has stations when offline. */
    public List<Station> getCachedBrowseList() {
        File file = new File(context.getFilesDir(), BROWSE_CACHE);
        if (!file.exists()) return new ArrayList<>();
        try (InputStream in = new FileInputStream(file)) {
            return parseList(readAll(in));
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** When the station list was last downloaded (millis), or 0 if never. */
    public long getBrowseUpdatedAt() {
        return prefs.getLong(KEY_BROWSE_UPDATED, 0);
    }

    /** Fetches the most-listened stations of the country. Blocking: call off the main thread. */
    public List<Station> fetchBrowseList() throws IOException {
        IOException lastError = null;
        for (String host : API_HOSTS) {
            String url = "https://" + host + "/json/stations/search?countrycode=" + COUNTRY_CODE
                    + "&hidebroken=true&order=clickcount&reverse=true&limit=150";
            try {
                String body = httpGet(url);
                List<Station> stations = parseRadioBrowser(body);
                try (FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), BROWSE_CACHE))) {
                    out.write(toJson(stations).getBytes(StandardCharsets.UTF_8));
                }
                prefs.edit().putLong(KEY_BROWSE_UPDATED, System.currentTimeMillis()).apply();
                return stations;
            } catch (IOException | JSONException e) {
                Log.w(TAG, "Fetching from " + host + " failed", e);
                lastError = e instanceof IOException ? (IOException) e : new IOException(e);
            }
        }
        throw lastError != null ? lastError : new IOException("No API host");
    }

    private static List<Station> parseRadioBrowser(String body) throws JSONException {
        JSONArray array = new JSONArray(body);
        List<Station> stations = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            Station s = Station.fromRadioBrowser(array.getJSONObject(i));
            // The directory often lists the same station several times; keep the most popular.
            if (s != null && seenNames.add(s.name.toLowerCase(Locale.ROOT))) stations.add(s);
        }
        return stations;
    }

    private static String httpGet(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(15_000);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                return readAll(in);
            }
        } finally {
            conn.disconnect();
        }
    }

    // ---- JSON helpers --------------------------------------------------------------------

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private static String toJson(List<Station> stations) {
        JSONArray array = new JSONArray();
        try {
            for (Station s : stations) array.put(s.toJson());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return array.toString();
    }

    private static List<Station> parseList(String json) {
        List<Station> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) list.add(Station.fromJson(array.getJSONObject(i)));
        } catch (JSONException e) {
            Log.w(TAG, "Bad stored station list", e);
        }
        return list;
    }
}
