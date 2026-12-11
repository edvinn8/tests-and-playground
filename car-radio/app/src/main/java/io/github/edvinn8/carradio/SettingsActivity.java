package io.github.edvinn8.carradio;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.TextView;

/** Settings: automatic day/night switching, plus developer tools. More settings go here later. */
public class SettingsActivity extends Activity {
    private NightMode nightMode;
    private Button startButton, endButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        nightMode = new NightMode(this);

        findViewById(R.id.settings_back).setOnClickListener(v -> finish());

        RadioGroup modes = findViewById(R.id.night_mode_group);
        String mode = nightMode.getMode();
        modes.check(NightMode.SYSTEM.equals(mode) ? R.id.night_mode_system
                : NightMode.SCHEDULE.equals(mode) ? R.id.night_mode_schedule : R.id.night_mode_manual);
        modes.setOnCheckedChangeListener((group, checkedId) -> {
            nightMode.setMode(checkedId == R.id.night_mode_system ? NightMode.SYSTEM
                    : checkedId == R.id.night_mode_schedule ? NightMode.SCHEDULE : NightMode.MANUAL);
            updateSchedule();
        });

        startButton = findViewById(R.id.night_start);
        endButton = findViewById(R.id.night_end);
        startButton.setOnClickListener(v -> pickTime(true));
        endButton.setOnClickListener(v -> pickTime(false));
        updateSchedule();

        findViewById(R.id.settings_debugger).setOnClickListener(
                v -> startActivity(new Intent(this, DebugActivity.class)));
        ((TextView) findViewById(R.id.settings_version)).setText(
                getString(R.string.settings_version, BuildConfigHolder.versionName(this)));
    }

    private void updateSchedule() {
        startButton.setText(NightMode.format(nightMode.getStartMinutes()));
        endButton.setText(NightMode.format(nightMode.getEndMinutes()));
        boolean enabled = NightMode.SCHEDULE.equals(nightMode.getMode());
        startButton.setEnabled(enabled);
        endButton.setEnabled(enabled);
        findViewById(R.id.night_schedule_row).setAlpha(enabled ? 1f : 0.4f);
    }

    private void pickTime(boolean start) {
        int current = start ? nightMode.getStartMinutes() : nightMode.getEndMinutes();
        new TimePickerDialog(this, (view, hour, minute) -> {
            int value = hour * 60 + minute;
            if (start) {
                nightMode.setSchedule(value, nightMode.getEndMinutes());
            } else {
                nightMode.setSchedule(nightMode.getStartMinutes(), value);
            }
            updateSchedule();
        }, current / 60, current % 60, DateFormat.is24HourFormat(this)).show();
    }
}
