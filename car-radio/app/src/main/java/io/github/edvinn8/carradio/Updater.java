package io.github.edvinn8.carradio;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * In-app updates from GitHub Releases. Builds are published by CI as releases tagged
 * "car-radio-v&lt;version&gt;" with the APK attached; downloads are public, so no login is needed.
 * One instance per process; listeners are called on the main thread.
 */
final class Updater {
    static final String REPO = "edvinn8/tests-and-playground";
    static final String TAG_PREFIX = "car-radio-v";
    private static final String RELEASES_URL =
            "https://api.github.com/repos/" + REPO + "/releases?per_page=30";
    private static final String CHANNEL = "updates";
    private static final int NOTIFICATION_ID = 7;

    enum State { IDLE, CHECKING, DOWNLOADING, INSTALLING }

    interface Listener {
        void onUpdaterChanged();
    }

    /** A published build. */
    static final class Release {
        final String version;
        final String notes;
        final String apkUrl;
        final long size;
        final String sha256; // may be null if GitHub did not report one

        Release(String version, String notes, String apkUrl, long size, String sha256) {
            this.version = version;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.size = size;
            this.sha256 = sha256;
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("version", version).put("notes", notes).put("url", apkUrl)
                    .put("size", size).put("sha256", sha256 == null ? "" : sha256);
        }

        static Release fromJson(JSONObject o) {
            String sha = o.optString("sha256");
            return new Release(o.optString("version"), o.optString("notes"), o.optString("url"),
                    o.optLong("size"), sha.isEmpty() ? null : sha);
        }
    }

    @SuppressLint("StaticFieldLeak") // holds the application context only
    private static Updater instance;

    static synchronized Updater get(Context context) {
        if (instance == null) instance = new Updater(context.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Set<Listener> listeners = new CopyOnWriteArraySet<>();

    private volatile State state = State.IDLE;
    private volatile int progress; // 0..100 while downloading
    private volatile String message; // last error or info, shown in Settings

    private Updater(Context app) {
        this.app = app;
        this.prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    // ---- state for the UI ------------------------------------------------------------------

    State getState() { return state; }
    int getProgress() { return progress; }
    String getMessage() { return message; }
    long getLastCheck() { return prefs.getLong("last_check", 0); }
    String currentVersion() { return BuildConfigHolder.versionName(app); }

    /** The newest published release, if it is newer than this app. */
    Release getAvailable() {
        String json = prefs.getString("latest", null);
        if (json == null) return null;
        try {
            Release release = Release.fromJson(new JSONObject(json));
            return compareVersions(release.version, currentVersion()) > 0 ? release : null;
        } catch (JSONException e) {
            return null;
        }
    }

    boolean isDownloaded(Release release) {
        return apkFile(release).length() > 0 && release.version.equals(prefs.getString("downloaded", null));
    }

    /** "Later" in the update pop-up: do not pop up again for this version (the dot stays). */
    void dismiss(Release release) { prefs.edit().putString("dismissed", release.version).apply(); }

    boolean isDismissed(Release release) { return release.version.equals(prefs.getString("dismissed", null)); }

    boolean isAutoCheck() { return prefs.getBoolean("auto", true); }

    void setAutoCheck(boolean auto) {
        prefs.edit().putBoolean("auto", auto).apply();
        UpdateJobService.schedule(app);
    }

    void addListener(Listener l) { listeners.add(l); }
    void removeListener(Listener l) { listeners.remove(l); }

    private void set(State newState, String newMessage) {
        state = newState;
        message = newMessage;
        changed();
    }

    private void changed() {
        main.post(() -> {
            for (Listener l : listeners) l.onUpdaterChanged();
        });
    }

    // ---- checking --------------------------------------------------------------------------

    /** Checks in the background unless something is already running. */
    void checkAsync() {
        if (state != State.IDLE) return;
        set(State.CHECKING, null);
        new Thread(() -> {
            String error = null;
            try {
                checkBlocking(false);
            } catch (IOException e) {
                error = app.getString(R.string.update_check_failed, e.getMessage());
            }
            set(State.IDLE, error);
        }, "update-check").start();
    }

    /** Asks GitHub for the newest release and remembers it. Optionally notifies about a new one. */
    Release checkBlocking(boolean notify) throws IOException {
        Release latest = fetchLatest();
        SharedPreferences.Editor edit = prefs.edit().putLong("last_check", System.currentTimeMillis());
        try {
            edit.putString("latest", latest == null ? null : latest.toJson().toString());
        } catch (JSONException ignored) {
            // cannot happen for plain strings and numbers
        }
        edit.apply();
        Release available = getAvailable();
        if (notify && available != null && !available.version.equals(prefs.getString("notified", null))) {
            if (showNotification(available)) prefs.edit().putString("notified", available.version).apply();
        }
        changed();
        return available;
    }

    private static Release fetchLatest() throws IOException {
        HttpURLConnection c = open(RELEASES_URL);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            int code = c.getResponseCode();
            if (code == 403 || code == 429) throw new IOException("GitHub rate limit, try again later");
            if (code != 200) throw new IOException("GitHub answered " + code);
            JSONArray releases = new JSONArray(readAll(c.getInputStream()));
            Release best = null;
            for (int i = 0; i < releases.length(); i++) {
                JSONObject r = releases.getJSONObject(i);
                String tag = r.optString("tag_name");
                if (r.optBoolean("draft") || r.optBoolean("prerelease") || !tag.startsWith(TAG_PREFIX)) continue;
                JSONArray assets = r.optJSONArray("assets");
                if (assets == null) continue;
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject a = assets.getJSONObject(j);
                    if (!a.optString("name").endsWith(".apk")) continue;
                    String digest = a.optString("digest");
                    String sha = digest.startsWith("sha256:") ? digest.substring(7) : null;
                    Release candidate = new Release(tag.substring(TAG_PREFIX.length()), r.optString("body"),
                            a.optString("browser_download_url"), a.optLong("size"), sha);
                    if (best == null || compareVersions(candidate.version, best.version) > 0) best = candidate;
                    break;
                }
            }
            return best;
        } catch (JSONException e) {
            throw new IOException("Unexpected answer from GitHub");
        } finally {
            c.disconnect();
        }
    }

    /** Compares dotted versions numerically: 0.10.0 is newer than 0.9.3. */
    static int compareVersions(String a, String b) {
        String[] x = a.split("[.-]");
        String[] y = b.split("[.-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int diff = Integer.compare(number(x, i), number(y, i));
            if (diff != 0) return diff;
        }
        return 0;
    }

    private static int number(String[] parts, int i) {
        if (i >= parts.length) return 0;
        try {
            return Integer.parseInt(parts[i]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- downloading and installing ----------------------------------------------------------

    /** True if Android lets this app install updates; otherwise the user must allow it first. */
    boolean canInstall() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O || app.getPackageManager().canRequestPackageInstalls();
    }

    /** Downloads the release (if not downloaded yet) and hands it to Android's installer. */
    void downloadAndInstallAsync(Release release) {
        if (state != State.IDLE) return;
        progress = 0;
        set(State.DOWNLOADING, null);
        new Thread(() -> {
            try {
                if (!isDownloaded(release)) download(release);
                set(State.INSTALLING, null);
                install(apkFile(release));
                // The result arrives in InstallResultReceiver.
            } catch (IOException e) {
                set(State.IDLE, app.getString(R.string.update_failed, e.getMessage()));
            }
        }, "update-download").start();
    }

    private File apkFile(Release release) {
        return new File(new File(app.getCacheDir(), "updates"), "car-radio-" + release.version + ".apk");
    }

    private void download(Release release) throws IOException {
        File file = apkFile(release);
        File dir = file.getParentFile();
        if (dir != null) {
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                f.delete();
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        prefs.edit().remove("downloaded").apply();

        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        HttpURLConnection c = open(release.apkUrl);
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("download answered " + code);
            long total = c.getContentLength() > 0 ? c.getContentLength() : release.size;
            long done = 0;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(file)) {
                int n;
                while ((n = in.read(buffer)) > 0) {
                    out.write(buffer, 0, n);
                    sha.update(buffer, 0, n);
                    done += n;
                    int percent = total > 0 ? (int) (done * 100 / total) : 0;
                    if (percent != progress) {
                        progress = percent;
                        changed();
                    }
                }
            }
        } finally {
            c.disconnect();
        }

        if (release.sha256 != null && !release.sha256.equalsIgnoreCase(hex(sha.digest()))) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw new IOException("the download is damaged (checksum mismatch)");
        }
        PackageManager pm = app.getPackageManager();
        PackageInfo info = pm.getPackageArchiveInfo(file.getPath(), 0);
        if (info == null || !app.getPackageName().equals(info.packageName)) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
            throw new IOException("the file is not a Car Radio app");
        }
        prefs.edit().putString("downloaded", release.version).apply();
    }

    private void install(File apk) throws IOException {
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.getPackageName());
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Lets Android skip the confirmation once this app installed the current version itself.
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buffer = new byte[64 * 1024];
                int n;
                while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
                session.fsync(out);
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
            Intent result = new Intent(app, InstallResultReceiver.class);
            PendingIntent pending = PendingIntent.getBroadcast(app, sessionId, result, flags);
            session.commit(pending.getIntentSender());
        } catch (IOException | RuntimeException e) {
            installer.abandonSession(sessionId);
            throw e instanceof IOException ? (IOException) e : new IOException(e.getMessage());
        }
    }

    /** Called by InstallResultReceiver with the installer's final answer. */
    void onInstallResult(int status, String detail) {
        if (status == PackageInstaller.STATUS_SUCCESS) {
            set(State.IDLE, app.getString(R.string.update_installed));
        } else if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            set(State.IDLE, app.getString(R.string.update_cancelled));
        } else {
            set(State.IDLE, app.getString(R.string.update_failed,
                    detail != null ? detail : "installer status " + status));
        }
    }

    // ---- notification ------------------------------------------------------------------------

    private boolean showNotification(Release release) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        if (nm == null) return false;
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,
                    app.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT));
            builder = new Notification.Builder(app, CHANNEL);
        } else {
            builder = new Notification.Builder(app);
        }
        Intent open = new Intent(app, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent content = PendingIntent.getActivity(app, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        nm.notify(NOTIFICATION_ID, builder
                .setSmallIcon(R.drawable.ic_update)
                .setContentTitle(app.getString(R.string.update_notification_title, release.version))
                .setContentText(app.getString(R.string.update_notification_text))
                .setContentIntent(content)
                .setAutoCancel(true)
                .build());
        return true;
    }

    void cancelNotification() {
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
    }

    // ---- helpers -----------------------------------------------------------------------------

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "car-radio-updater");
        return c;
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream input = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            int n;
            while ((n = input.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }
}
