package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Hidden "developer tools" screen: shows every button press and remote command the app
 * receives, so we can see what the steering wheel actually sends and map it to features.
 * Opened from the bug button in the top bar.
 */
public class DebugActivity extends Activity {
    private TextView lastView;
    private TextView emptyView;
    private CheckBox blockKeys;
    private ArrayAdapter<String> adapter;
    private final List<String> lines = new ArrayList<>();

    private final ButtonLog.Listener listener = entry -> {
        lines.add(0, entry.toString());
        adapter.notifyDataSetChanged();
        lastView.setText(entry.source + "\n" + entry.text);
        emptyView.setVisibility(View.GONE);
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_debug);
        AppColors.get(this).apply(this);
        ButtonLog.loadPersisted(this);

        ((TextView) findViewById(R.id.device_info)).setText(deviceInfo());
        lastView = findViewById(R.id.last_event);
        emptyView = findViewById(R.id.debug_empty);
        blockKeys = findViewById(R.id.block_keys);

        adapter = new ArrayAdapter<>(this, R.layout.item_log, lines);
        ListView list = findViewById(R.id.log_list);
        list.setAdapter(adapter);
        // Keep focus on the activity so key events are not eaten by the list.
        list.setFocusable(false);

        findViewById(R.id.clear).setOnClickListener(v -> {
            ButtonLog.clear();
            ButtonLog.clearPersisted(this);
            reload();
        });
        findViewById(R.id.save).setOnClickListener(v -> save());
        findViewById(R.id.share).setOnClickListener(v -> share());
    }

    @Override
    protected void onStart() {
        super.onStart();
        reload();
        ButtonLog.addListener(listener);
    }

    @Override
    protected void onStop() {
        ButtonLog.removeListener(listener);
        super.onStop();
    }

    private void reload() {
        lines.clear();
        List<ButtonLog.Entry> entries = ButtonLog.snapshot();
        for (int i = entries.size() - 1; i >= 0; i--) lines.add(entries.get(i).toString());
        adapter.notifyDataSetChanged();
        emptyView.setVisibility(lines.isEmpty() ? View.VISIBLE : View.GONE);
        lastView.setText(R.string.debug_hint);
    }

    // ---- Capture -----------------------------------------------------------------------------

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        ButtonLog.add(ButtonLog.SRC_KEY, "debug screen: " + ButtonLog.describe(event));
        int code = event.getKeyCode();
        boolean essential = code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_HOME
                || code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE;
        // With "block" on, media keys reach only this log and do not change the station.
        if (blockKeys.isChecked() && !essential) return true;
        return super.dispatchKeyEvent(event);
    }

    /** Rotary knobs and some wheels send scroll motion instead of keys. */
    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_SCROLL || event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) {
            InputDevice device = event.getDevice();
            ButtonLog.add(ButtonLog.SRC_MOTION, MotionEvent.actionToString(event.getAction())
                    + " vscroll=" + event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                    + " hscroll=" + event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                    + " device=" + event.getDeviceId()
                    + (device != null ? " '" + device.getName() + "'" : "")
                    + " source=0x" + Integer.toHexString(event.getSource()));
        }
        return super.dispatchGenericMotionEvent(event);
    }

    // ---- Export ------------------------------------------------------------------------------

    private String deviceInfo() {
        return Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ") · Android "
                + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ") · build " + Build.DISPLAY
                + " · screen " + getResources().getConfiguration().screenWidthDp + "×"
                + getResources().getConfiguration().screenHeightDp + "dp @"
                + getResources().getDisplayMetrics().density + "x";
    }

    private String exportText() {
        StringBuilder sb = new StringBuilder("CC Radio button log\n")
                .append(deviceInfo()).append("\n\n");
        for (ButtonLog.Entry e : ButtonLog.snapshot()) sb.append(e).append('\n');
        return sb.toString();
    }

    /** Saves to Android/data/<package>/files/ on the device storage; no permission needed. */
    private void save() {
        File dir = getExternalFilesDir(null);
        if (dir == null) dir = getFilesDir();
        String name = "button-log-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".txt";
        File file = new File(dir, name);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(exportText().getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, getString(R.string.debug_saved, file.getAbsolutePath()), Toast.LENGTH_LONG).show();
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.debug_save_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void share() {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "CC Radio button log")
                .putExtra(Intent.EXTRA_TEXT, exportText());
        startActivity(Intent.createChooser(send, getString(R.string.debug_share)));
    }
}
