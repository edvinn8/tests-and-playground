package io.github.edvinn8.gmstoggle;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** One big status and one big button: Google Play services on or off. */
public class MainActivity extends Activity {
    /** Processes take a moment to exit after a switch; measure free RAM after this. */
    private static final long RAM_SETTLE_MS = 2500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView state, note, ram, error;
    private Button toggle;
    private long ramBefore = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        state = findViewById(R.id.state);
        note = findViewById(R.id.note);
        ram = findViewById(R.id.ram);
        error = findViewById(R.id.error);
        toggle = findViewById(R.id.toggle);
        toggle.setOnClickListener(v -> onToggle());
    }

    /** Rotation is handled here, not by recreating, so a switch in progress keeps its screen. */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        LinearLayout root = findViewById(R.id.root);
        root.setOrientation(getResources().getInteger(R.integer.main_orientation));
    }

    @Override
    protected void onResume() {
        super.onResume();
        show(Gms.state(this), null);
        if (ramBefore < 0) ram.setText(getString(R.string.ram, format(freeRam())));
        ToggleWidget.updateAll(this);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void onToggle() {
        boolean turnOn = Gms.state(this) != Gms.State.ON;
        ramBefore = freeRam();
        boolean started = Gms.set(this, turnOn, (now, message) -> {
            if (isDestroyed()) return;
            show(now, message);
            ToggleWidget.updateAll(this);
            handler.postDelayed(() -> ram.setText(getString(R.string.ram_change,
                    format(ramBefore), format(freeRam()))), RAM_SETTLE_MS);
        });
        if (!started) {
            showError(getString(R.string.error_busy));
            return;
        }
        ToggleWidget.updateAll(this); // Shows "…" while switching.
        toggle.setEnabled(false);
        toggle.setText(turnOn ? R.string.switching_on : R.string.switching_off);
        note.setText(R.string.note_busy);
        error.setVisibility(View.GONE);
    }

    private void show(Gms.State now, String message) {
        boolean on = now == Gms.State.ON;
        boolean off = now == Gms.State.OFF;
        state.setText(on ? R.string.state_on : off ? R.string.state_off
                : now == Gms.State.MIXED ? R.string.state_mixed : R.string.state_missing);
        state.setTextColor(getColor(on ? R.color.on : off ? R.color.off : R.color.text_secondary));
        note.setText(off ? R.string.note_off : R.string.note_on);

        boolean busy = Gms.isBusy();
        toggle.setEnabled(!busy && now != Gms.State.MISSING);
        if (!busy) toggle.setText(on ? R.string.turn_off : R.string.turn_on);
        toggle.setBackgroundResource(on ? R.drawable.bg_button_off : R.drawable.bg_button_on);
        toggle.setTextColor(getColor(on ? R.color.off : R.color.on_dark));
        if (message != null) showError(message);
        else error.setVisibility(View.GONE);
    }

    private void showError(String message) {
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }

    private long freeRam() {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(info);
        return info.availMem;
    }

    private String format(long bytes) {
        return Formatter.formatShortFileSize(this, bytes);
    }
}
