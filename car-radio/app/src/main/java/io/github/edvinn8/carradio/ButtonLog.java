package io.github.edvinn8.carradio;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;

import androidx.media3.common.Player;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-memory log of every button press and remote command the app sees, from any path:
 * key events on our screens, media-button events and player commands reaching the
 * MediaSession, vendor broadcasts some head units send, and power events (start-up, shutdown,
 * screen on/off, ignition, network) that are also saved across restarts. Shown on the hidden
 * debug screen (bug button in the top bar) so you can see what the car sends.
 */
public final class ButtonLog {
    private static final String TAG = "ButtonLog";
    private static final int MAX_ENTRIES = 500;

    public static final String SRC_KEY = "KEY";
    public static final String SRC_MEDIA_BUTTON = "MEDIA BUTTON";
    public static final String SRC_COMMAND = "COMMAND";
    public static final String SRC_SESSION = "SESSION";
    public static final String SRC_BROADCAST = "BROADCAST";
    public static final String SRC_MOTION = "MOTION";
    /** Start-up, shutdown, screen, ignition and network events: kept across restarts. */
    public static final String SRC_POWER = "POWER";
    /** What we send to the instrument cluster: station display and CAN debug frames. */
    public static final String SRC_DASHBOARD = "DASHBOARD";

    private static final String POWER_FILE = "power_log.txt";
    private static final int MAX_POWER_LINES = 300;
    /** Entries saved before this process started come from the file; newer ones are in memory. */
    private static final long PROCESS_START = System.currentTimeMillis();
    private static final Object POWER_LOCK = new Object();
    private static boolean persistedLoaded;

    public static final class Entry {
        public final long time;
        public final String source;
        public final String text;

        Entry(long time, String source, String text) {
            this.time = time;
            this.source = source;
            this.text = text;
        }

        @Override
        public String toString() {
            return new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date(time))
                    + "  " + source + "  " + text;
        }
    }

    public interface Listener {
        void onEntry(Entry entry);
    }

    private static final List<Entry> entries = new ArrayList<>();
    private static final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private ButtonLog() {}

    public static void add(String source, String text) {
        Entry entry = new Entry(System.currentTimeMillis(), source, text);
        Log.i(TAG, entry.toString());
        synchronized (entries) {
            entries.add(entry);
            if (entries.size() > MAX_ENTRIES) entries.remove(0);
        }
        main.post(() -> {
            for (Listener l : listeners) l.onEntry(entry);
        });
    }

    /**
     * Logs and also appends to a file, so events around a restart of the head unit (shutdown,
     * start-up, sleep, wake) can still be read afterwards in the button debugger.
     */
    public static void addPersistent(Context context, String source, String text) {
        add(source, text);
        File file = new File(context.getApplicationContext().getFilesDir(), POWER_FILE);
        synchronized (POWER_LOCK) {
            try {
                if (file.length() > 64 * 1024) trim(file);
                try (FileOutputStream out = new FileOutputStream(file, true)) {
                    String line = System.currentTimeMillis() + "\t" + source + "\t"
                            + text.replace('\n', ' ').replace('\t', ' ') + "\n";
                    out.write(line.getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                Log.w(TAG, "Could not save power log", e);
            }
        }
    }

    /** Adds the saved events from before this process started (once). */
    public static void loadPersisted(Context context) {
        synchronized (entries) {
            if (persistedLoaded) return;
            persistedLoaded = true;
        }
        List<Entry> saved = new ArrayList<>();
        File file = new File(context.getApplicationContext().getFilesDir(), POWER_FILE);
        for (String line : readLines(file)) {
            String[] parts = line.split("\t", 3);
            if (parts.length < 3) continue;
            try {
                long time = Long.parseLong(parts[0]);
                if (time < PROCESS_START) saved.add(new Entry(time, parts[1], parts[2]));
            } catch (NumberFormatException ignored) {
                // A damaged line: skip it.
            }
        }
        synchronized (entries) {
            entries.addAll(0, saved);
            while (entries.size() > MAX_ENTRIES) entries.remove(0);
        }
    }

    public static void clearPersisted(Context context) {
        synchronized (POWER_LOCK) {
            //noinspection ResultOfMethodCallIgnored
            new File(context.getApplicationContext().getFilesDir(), POWER_FILE).delete();
        }
    }

    private static void trim(File file) throws IOException {
        List<String> lines = readLines(file);
        StringBuilder kept = new StringBuilder();
        for (int i = Math.max(0, lines.size() - MAX_POWER_LINES / 2); i < lines.size(); i++) {
            kept.append(lines.get(i)).append('\n');
        }
        try (FileOutputStream out = new FileOutputStream(file, false)) {
            out.write(kept.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static List<String> readLines(File file) {
        List<String> lines = new ArrayList<>();
        if (!file.exists()) return lines;
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) lines.add(line);
        } catch (IOException e) {
            Log.w(TAG, "Could not read power log", e);
        }
        return lines;
    }

    /** Oldest first. */
    public static List<Entry> snapshot() {
        synchronized (entries) {
            return new ArrayList<>(entries);
        }
    }

    public static void clear() {
        synchronized (entries) {
            entries.clear();
        }
    }

    public static void addListener(Listener l) { listeners.add(l); }

    public static void removeListener(Listener l) { listeners.remove(l); }

    // ---- Formatting helpers ------------------------------------------------------------------

    /** "DOWN KEYCODE_MEDIA_NEXT (87) scan=163 repeat=0 device='gpio-keys' ..." */
    public static String describe(KeyEvent e) {
        StringBuilder sb = new StringBuilder();
        sb.append(actionName(e.getAction())).append(' ')
                .append(KeyEvent.keyCodeToString(e.getKeyCode()))
                .append(" (").append(e.getKeyCode()).append(')')
                .append(" scan=").append(e.getScanCode());
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            sb.append(" repeat=").append(e.getRepeatCount());
            if (e.isLongPress()) sb.append(" LONG_PRESS");
        } else if (e.getAction() == KeyEvent.ACTION_UP) {
            sb.append(" held=").append(e.getEventTime() - e.getDownTime()).append("ms");
            if (e.isCanceled()) sb.append(" CANCELED");
        }
        InputDevice device = e.getDevice();
        sb.append(" device=").append(e.getDeviceId());
        if (device != null) sb.append(" '").append(device.getName()).append('\'');
        sb.append(" source=0x").append(Integer.toHexString(e.getSource()));
        if (e.getMetaState() != 0) sb.append(" meta=0x").append(Integer.toHexString(e.getMetaState()));
        if (e.getFlags() != 0) sb.append(" flags=0x").append(Integer.toHexString(e.getFlags()));
        return sb.toString();
    }

    private static String actionName(int action) {
        switch (action) {
            case KeyEvent.ACTION_DOWN: return "DOWN";
            case KeyEvent.ACTION_UP: return "UP";
            default: return "ACTION_" + action;
        }
    }

    /** Player.COMMAND_SEEK_TO_NEXT -> "SEEK_TO_NEXT", found by reflection so nothing is missed. */
    public static String commandName(int command) {
        for (Field f : Player.class.getFields()) {
            if (f.getType() == int.class && Modifier.isStatic(f.getModifiers())
                    && f.getName().startsWith("COMMAND_")) {
                try {
                    if (f.getInt(null) == command) return f.getName().substring("COMMAND_".length());
                } catch (IllegalAccessException ignored) {
                    // Not reachable for public fields.
                }
            }
        }
        return "COMMAND_" + command;
    }

    public static String describe(Bundle extras) {
        if (extras == null || extras.isEmpty()) return "{}";
        StringBuilder sb = new StringBuilder("{");
        for (String key : extras.keySet()) {
            if (sb.length() > 1) sb.append(", ");
            Object value = extras.get(key);
            sb.append(key).append('=')
                    .append(value instanceof KeyEvent ? describe((KeyEvent) value) : String.valueOf(value));
        }
        return sb.append('}').toString();
    }
}
