package io.github.edvinn8.gmstoggle;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Google Play services on or off: reads the state through PackageManager (no root) and
 * switches it with {@code pm} through {@code su}, always off the main thread.
 */
final class Gms {
    /** The packages switched together. Only Google Play services for now. */
    static final String[] PACKAGES = {
            "com.google.android.gms",
    };

    /** The first su call can wait on the SuperSU prompt on screen. */
    private static final long SU_TIMEOUT_MS = 30_000;

    enum State { ON, OFF, MIXED, MISSING }

    interface Callback {
        /** On the main thread. {@code error} is null on success. */
        void done(State state, String error);
    }

    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean busy = new AtomicBoolean();

    private Gms() {}

    static boolean isBusy() { return busy.get(); }

    /** The current state, without root. */
    static State state(Context context) {
        PackageManager pm = context.getPackageManager();
        int on = 0, off = 0;
        for (String pkg : PACKAGES) {
            int setting;
            try {
                setting = pm.getApplicationEnabledSetting(pkg);
            } catch (IllegalArgumentException notInstalled) {
                continue;
            }
            if (setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    || setting == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                off++;
            } else {
                on++;
            }
        }
        if (on == 0 && off == 0) return State.MISSING;
        if (off == 0) return State.ON;
        if (on == 0) return State.OFF;
        return State.MIXED;
    }

    /**
     * Turns the packages on or off as root, in the background. Returns false (and does
     * nothing) if a switch is already running.
     */
    static boolean set(Context context, boolean turnOn, Callback callback) {
        if (!busy.compareAndSet(false, true)) return false;
        Context app = context.getApplicationContext();
        worker.execute(() -> {
            String error;
            try {
                StringBuilder script = new StringBuilder();
                for (String pkg : PACKAGES) {
                    script.append(turnOn ? "pm enable " : "pm disable-user --user 0 ").append(pkg).append('\n');
                }
                error = runAsRoot(app, script.toString());
                State now = state(app);
                if (error == null && now != (turnOn ? State.ON : State.OFF) && now != State.MISSING) {
                    error = app.getString(R.string.error_not_changed);
                }
            } catch (RuntimeException e) {
                error = app.getString(R.string.error_unexpected, String.valueOf(e.getMessage()));
            }
            String finalError = error;
            busy.set(false);
            main.post(() -> callback.done(state(app), finalError));
        });
        return true;
    }

    /** Runs the script in a root shell. Returns null on success, or a readable error. */
    private static String runAsRoot(Context context, String script) {
        Process process;
        try {
            process = new ProcessBuilder("su").redirectErrorStream(true).start();
        } catch (IOException e) {
            return context.getString(R.string.error_no_su);
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thread reader = new Thread(() -> {
            try (InputStream in = process.getInputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    synchronized (output) {
                        output.write(buffer, 0, n);
                    }
                }
            } catch (IOException ignored) {
                // The shell ended.
            }
        }, "su-output");
        reader.start();
        try (OutputStream in = process.getOutputStream()) {
            in.write((script + "exit\n").getBytes(StandardCharsets.UTF_8));
            in.flush();
        } catch (IOException e) {
            // su closed its input: usually root was denied.
        }

        // Process.waitFor(timeout) needs API 26; poll instead.
        long deadline = System.currentTimeMillis() + SU_TIMEOUT_MS;
        Integer exit = null;
        while (exit == null && System.currentTimeMillis() < deadline) {
            try {
                exit = process.exitValue();
            } catch (IllegalThreadStateException running) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        if (exit == null) {
            process.destroy();
            return context.getString(R.string.error_timeout);
        }
        try {
            reader.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        String text;
        synchronized (output) {
            text = output.toString().trim();
        }
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("denied") || lower.contains("not allowed")) {
            return context.getString(R.string.error_denied);
        }
        if (exit != 0) {
            return context.getString(R.string.error_failed, exit, text.isEmpty() ? "-" : text);
        }
        return null;
    }
}
