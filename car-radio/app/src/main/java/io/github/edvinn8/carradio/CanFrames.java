package io.github.edvinn8.carradio;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Raw frames to the Raise CAN decoder, for the CAN debug screen only.
 *
 * <p>Frame: {@code 2E <cmd> <len> <data…> <chk>}, where
 * {@code chk = ((cmd + len + sum(data)) & 0xFF) ^ 0xFF}. The MTC CAN-bus app forwards the
 * byte array in {@code com.microntek.canbus.send} to the decoder unchanged. Nothing here sends
 * on its own: only when the user taps.
 */
final class CanFrames {
    static final String TAG = "CanDebug";
    private static final String ACTION_SEND = "com.microntek.canbus.send";
    private static final String EXTRA_FRAME = "com.microntek.sendkey";
    private static final int HEADER = 0x2E;
    private static final int MAX_LOG = 20;

    /** Sent frames, newest first: "12:34:56  2E C0 …  (label)". Kept while the app runs. */
    private static final List<String> log = new ArrayList<>();

    private CanFrames() {}

    static byte[] frame(int cmd, byte[] data) {
        byte[] frame = new byte[data.length + 4];
        frame[0] = (byte) HEADER;
        frame[1] = (byte) cmd;
        frame[2] = (byte) data.length;
        System.arraycopy(data, 0, frame, 3, data.length);
        frame[frame.length - 1] = checksum(cmd, data, 0, data.length);
        return frame;
    }

    private static byte checksum(int cmd, byte[] data, int from, int count) {
        int sum = (cmd & 0xFF) + count;
        for (int i = from; i < from + count; i++) sum += data[i] & 0xFF;
        return (byte) ((sum & 0xFF) ^ 0xFF);
    }

    /** The text command: {@code C5 {state, 01, text}}. */
    static byte[] textFrame(int state, String text) {
        byte[] chars = text.getBytes(gb2312());
        byte[] data = new byte[chars.length + 2];
        data[0] = (byte) state;
        data[1] = 1;
        System.arraycopy(chars, 0, data, 2, chars.length);
        return frame(0xC5, data);
    }

    /** The decoder's Chinese text encoding; ASCII text is the same bytes in it. */
    private static Charset gb2312() {
        for (String name : new String[] {"GB2312", "GBK"}) {
            try {
                return Charset.forName(name);
            } catch (RuntimeException ignored) {
                // Not on this device; try the next.
            }
        }
        return StandardCharsets.US_ASCII;
    }

    static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (byte b : bytes) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(String.format(Locale.ROOT, "%02X", b & 0xFF));
        }
        return sb.toString();
    }

    /**
     * Bytes from text like "2E C0 02 01 01 3B", "2EC002…" or "0x2E, 0xC0". Null if it isn't
     * hex bytes.
     */
    static byte[] parseHex(String text) {
        String cleaned = text.replaceAll("(?i)0x", " ").replaceAll("[\\s,;:]+", " ").trim();
        if (cleaned.isEmpty()) return null;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (String token : cleaned.split(" ")) {
            if (token.length() % 2 != 0 || !token.matches("[0-9A-Fa-f]+")) return null;
            for (int i = 0; i < token.length(); i += 2) {
                out.write(Integer.parseInt(token.substring(i, i + 2), 16));
            }
        }
        return out.toByteArray();
    }

    /** What looks wrong with a typed frame (null if nothing): header, length byte, checksum. */
    static String problem(Context c, byte[] frame) {
        if (frame.length <= 4) return c.getString(R.string.can_warn_short);
        if ((frame[0] & 0xFF) != HEADER) return c.getString(R.string.can_warn_header);
        int length = frame[2] & 0xFF;
        if (frame.length != length + 4) {
            return c.getString(R.string.can_warn_length, length, frame.length - 4);
        }
        byte expected = checksum(frame[1], frame, 3, length);
        if (frame[frame.length - 1] != expected) {
            return c.getString(R.string.can_warn_checksum,
                    String.format(Locale.ROOT, "%02X", frame[frame.length - 1] & 0xFF),
                    String.format(Locale.ROOT, "%02X", expected & 0xFF));
        }
        return null;
    }

    /** Sends the frame exactly as given, and logs it (screen, logcat tag CanDebug, debugger). */
    static void send(Context context, byte[] frame, String label) {
        String hex = hex(frame);
        Log.i(TAG, "sent " + hex + " (" + label + ")");
        ButtonLog.add(ButtonLog.SRC_DASHBOARD, "CAN " + hex + " (" + label + ")");
        synchronized (log) {
            log.add(0, new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date())
                    + "  " + hex + "  (" + label + ")");
            while (log.size() > MAX_LOG) log.remove(log.size() - 1);
        }
        context.sendBroadcast(new Intent(ACTION_SEND).putExtra(EXTRA_FRAME, frame));
    }

    static List<String> log() {
        synchronized (log) {
            return new ArrayList<>(log);
        }
    }
}
