package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds a station's logo on its own website, for stations whose directory logo is missing
 * or broken. Reads the home page's HTML and picks the best logo the site declares:
 * home-screen icons (apple-touch-icon), large icons, then the social-preview image.
 * Results (including "nothing found") are cached, so each site is checked only once.
 */
public final class LogoFinder {
    private static final String TAG = "LogoFinder";
    private static final String PREFS = "logos";
    /** Stored when a site was checked and had nothing usable. */
    private static final String NONE = "";
    private static final int MAX_HTML_BYTES = 512 * 1024;
    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 (KHTML, like Gecko) Mobile CarRadio/0.4";

    private static final Pattern TAG_PATTERN =
            Pattern.compile("<(link|meta)\\b([^>]*)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR_PATTERN = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))");
    private static final Pattern SIZE_PATTERN = Pattern.compile("(\\d+)\\s*[xX]\\s*\\d+");

    public interface Callback {
        /** Called on the main thread with a logo URL, or null if none was found. */
        void onResult(String logoUrl);
    }

    private static final ExecutorService pool = Executors.newFixedThreadPool(3);
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Map<String, List<Callback>> pending = new HashMap<>();

    private LogoFinder() {}

    /** null: never checked. "": checked, nothing found. Otherwise the logo URL. */
    public static String cached(Context context, String stationId) {
        return prefs(context).getString(stationId, null);
    }

    /** Main thread only. Calls back once per call, deduplicating concurrent lookups. */
    public static void find(Context context, Station station, Callback callback) {
        String known = cached(context, station.id);
        if (known != null) {
            callback.onResult(known.isEmpty() ? null : known);
            return;
        }
        if (station.homepage.isEmpty()) {
            callback.onResult(null);
            return;
        }
        List<Callback> waiting = pending.get(station.id);
        if (waiting != null) {
            waiting.add(callback);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(callback);
        pending.put(station.id, waiting);

        Context app = context.getApplicationContext();
        pool.execute(() -> {
            String found = null;
            try {
                found = scan(station.homepage);
            } catch (IOException | RuntimeException e) {
                Log.i(TAG, "No logo from " + station.homepage + ": " + e);
            }
            String result = found;
            prefs(app).edit().putString(station.id, result == null ? NONE : result).apply();
            main.post(() -> {
                List<Callback> callbacks = pending.remove(station.id);
                if (callbacks != null) for (Callback cb : callbacks) cb.onResult(result);
            });
        });
    }

    /** Forgets a logo that turned out not to load, so it is not offered again. */
    public static void markBroken(Context context, String stationId) {
        prefs(context).edit().putString(stationId, NONE).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Scanning -----------------------------------------------------------------------------

    /** Blocking. Returns the best logo URL the page declares, or null. */
    static String scan(String homepage) throws IOException {
        HttpURLConnection conn = open(homepage);
        try {
            String contentType = conn.getContentType();
            if (contentType != null && !contentType.toLowerCase(Locale.ROOT).contains("html")) return null;
            String html;
            try (InputStream in = conn.getInputStream()) {
                html = readLimited(in);
            }
            return bestLogo(html, conn.getURL());
        } finally {
            conn.disconnect();
        }
    }

    /** Opens the URL following redirects, including http <-> https ones HttpURLConnection skips. */
    private static HttpURLConnection open(String url) throws IOException {
        URL current = new URL(url);
        for (int i = 0; i < 5; i++) {
            HttpURLConnection conn = (HttpURLConnection) current.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(8_000);
            conn.setReadTimeout(10_000);
            conn.setRequestProperty("User-Agent", USER_AGENT);
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            int code = conn.getResponseCode();
            if (code >= 300 && code < 400) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null) throw new IOException("Redirect without Location");
                current = new URL(current, location);
                continue;
            }
            if (code != 200) {
                conn.disconnect();
                throw new IOException("HTTP " + code);
            }
            return conn;
        }
        throw new IOException("Too many redirects");
    }

    private static String readLimited(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while (out.size() < MAX_HTML_BYTES && (n = in.read(buf)) != -1) out.write(buf, 0, n);
        // Only the <head> matters, and its tags are ASCII, so the charset does not.
        return out.toString("ISO-8859-1");
    }

    /** Scores every icon/image the page declares and returns the best one. */
    static String bestLogo(String html, URL base) {
        String best = null;
        int bestScore = 0;
        Matcher tag = TAG_PATTERN.matcher(html);
        while (tag.find()) {
            Map<String, String> attrs = attributes(tag.group(2));
            String url;
            int score;
            if (tag.group(1).equalsIgnoreCase("link")) {
                String rel = attrs.get("rel");
                url = attrs.get("href");
                if (rel == null || url == null) continue;
                int size = largestSize(attrs.get("sizes"));
                if (rel.contains("apple-touch-icon")) {
                    score = 1000 + size;            // Square logo made for home screens: ideal.
                } else if (rel.contains("icon")) {
                    if (size > 0 && size < 48) continue; // Tiny favicons look worse than initials.
                    score = size >= 96 ? 500 + size : 100 + size;
                } else {
                    continue;
                }
            } else {
                String key = attrs.containsKey("property") ? attrs.get("property") : attrs.get("name");
                url = attrs.get("content");
                if (key == null || url == null) continue;
                if (key.equals("og:image") || key.equals("og:image:url") || key.equals("og:image:secure_url")) {
                    score = 400;                    // Social preview: often the logo, sometimes a photo.
                } else if (key.equals("twitter:image")) {
                    score = 350;
                } else if (key.equals("msapplication-tileimage")) {
                    score = 300;
                } else {
                    continue;
                }
            }
            url = url.trim();
            String lower = url.toLowerCase(Locale.ROOT);
            if (url.isEmpty() || lower.startsWith("data:") || lower.contains(".svg")) continue; // SVG can't be decoded.
            try {
                url = new URL(base, url).toString();
            } catch (IOException e) {
                continue;
            }
            if (score > bestScore) {
                bestScore = score;
                best = url;
            }
        }
        return best;
    }

    private static Map<String, String> attributes(String tagBody) {
        Map<String, String> attrs = new HashMap<>();
        Matcher m = ATTR_PATTERN.matcher(tagBody);
        while (m.find()) {
            String value = m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            attrs.put(m.group(1).toLowerCase(Locale.ROOT), value.replace("&amp;", "&"));
        }
        String rel = attrs.get("rel");
        if (rel != null) attrs.put("rel", rel.toLowerCase(Locale.ROOT));
        String key = attrs.get("property");
        if (key != null) attrs.put("property", key.toLowerCase(Locale.ROOT));
        key = attrs.get("name");
        if (key != null) attrs.put("name", key.toLowerCase(Locale.ROOT));
        return attrs;
    }

    /** "16x16 180x180" -> 180; missing/"any" -> 0. */
    private static int largestSize(String sizes) {
        if (sizes == null) return 0;
        int largest = 0;
        Matcher m = SIZE_PATTERN.matcher(sizes);
        while (m.find()) {
            try {
                largest = Math.max(largest, Integer.parseInt(m.group(1)));
            } catch (NumberFormatException ignored) {
                // Absurdly large number; ignore.
            }
        }
        return largest;
    }
}
