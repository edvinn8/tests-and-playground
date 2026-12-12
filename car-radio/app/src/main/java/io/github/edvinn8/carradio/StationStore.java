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
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Keeps the station lists: favorites ("My stations"), hidden stations, the last list fetched
 * from radio-browser.info for each country, and the list the player was last playing (for
 * steering-wheel resume).
 */
public final class StationStore {
    private static final String TAG = "StationStore";
    private static final String PREFS = "stations";
    private static final String KEY_FAVORITES = "favorites";
    private static final String KEY_LAST_PLAYLIST = "last_playlist";
    private static final String KEY_LAST_INDEX = "last_index";
    private static final String BROWSE_CACHE = "browse_cache.json";
    private static final String KEY_BROWSE_UPDATED = "browse_updated_at";
    private static final String KEY_HIDDEN = "hidden";

    /** radio-browser.info is a free, community-run directory with several mirrors. */
    private static final String[] API_HOSTS = {
            "de1.api.radio-browser.info",
            "de2.api.radio-browser.info",
            "fi1.api.radio-browser.info",
            "nl1.api.radio-browser.info",
    };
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
     * Puts favorites in the given order (station ids). Favorites missing from the list, such as
     * hidden ones, keep their order after the others.
     */
    public void setFavoriteOrder(List<String> ids) {
        List<Station> favorites = getFavorites();
        List<Station> ordered = new ArrayList<>(favorites.size());
        for (String id : ids) {
            for (Station s : favorites) if (s.id.equals(id)) { ordered.add(s); break; }
        }
        for (Station s : favorites) if (!ids.contains(s.id)) ordered.add(s);
        prefs.edit().putString(KEY_FAVORITES, toJson(ordered)).apply();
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

    // ---- Hidden stations --------------------------------------------------------------------

    /** Stations the user hid: left out of every list until unhidden in Settings. */
    public List<Station> getHidden() {
        return parseList(prefs.getString(KEY_HIDDEN, "[]"));
    }

    public Set<String> getHiddenIds() {
        Set<String> ids = new HashSet<>();
        for (Station s : getHidden()) ids.add(s.id);
        return ids;
    }

    public void hide(Station station) {
        List<Station> hidden = getHidden();
        for (Station s : hidden) if (s.id.equals(station.id)) return;
        hidden.add(0, station);
        prefs.edit().putString(KEY_HIDDEN, toJson(hidden)).apply();
    }

    public void unhide(String id) {
        List<Station> hidden = getHidden();
        for (int i = 0; i < hidden.size(); i++) {
            if (hidden.get(i).id.equals(id)) {
                hidden.remove(i);
                prefs.edit().putString(KEY_HIDDEN, toJson(hidden)).apply();
                return;
            }
        }
    }

    /** The list without hidden stations. */
    public List<Station> withoutHidden(List<Station> stations) {
        Set<String> hidden = getHiddenIds();
        if (hidden.isEmpty()) return stations;
        List<Station> visible = new ArrayList<>(stations.size());
        for (Station s : stations) if (!hidden.contains(s.id)) visible.add(s);
        return visible;
    }

    // ---- Country lists (radio-browser.info) ------------------------------------------------

    /** The last list fetched for the country, so the app still has stations when offline. */
    public List<Station> getCachedList(String country) {
        File file = cacheFile(country);
        if (!file.exists()) return new ArrayList<>();
        try (InputStream in = new FileInputStream(file)) {
            return parseList(readAll(in));
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }

    /** When the country's list was last downloaded (millis), or 0 if never. */
    public long getUpdatedAt(String country) {
        return prefs.getLong(KEY_BROWSE_UPDATED + "_" + country, 0);
    }

    private File cacheFile(String country) {
        File file = new File(context.getFilesDir(), "browse_" + country + ".json");
        // Before 0.11 there was one list, Serbia's.
        File old = new File(context.getFilesDir(), BROWSE_CACHE);
        if ("RS".equals(country) && !file.exists() && old.exists() && old.renameTo(file)) {
            prefs.edit().putLong(KEY_BROWSE_UPDATED + "_RS", prefs.getLong(KEY_BROWSE_UPDATED, 0)).apply();
        }
        return file;
    }

    /** Fetches the most-listened stations of a country. Blocking: call off the main thread. */
    public List<Station> fetchCountry(String country) throws IOException {
        List<Station> stations = query("countrycode=" + country
                + "&hidebroken=true&order=clickcount&reverse=true&limit=150");
        try (FileOutputStream out = new FileOutputStream(cacheFile(country))) {
            out.write(toJson(stations).getBytes(StandardCharsets.UTF_8));
        }
        prefs.edit().putLong(KEY_BROWSE_UPDATED + "_" + country, System.currentTimeMillis()).apply();
        return stations;
    }

    /** Searches the whole directory by station name. Blocking: call off the main thread. */
    public List<Station> searchOnline(String name) throws IOException {
        String encoded;
        try {
            encoded = URLEncoder.encode(name, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IOException(e);
        }
        return query("name=" + encoded + "&hidebroken=true&order=clickcount&reverse=true&limit=60");
    }

    private List<Station> query(String params) throws IOException {
        IOException lastError = null;
        for (String host : API_HOSTS) {
            try {
                return parseRadioBrowser(httpGet("https://" + host + "/json/stations/search?" + params));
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
