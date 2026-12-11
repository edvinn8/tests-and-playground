package io.github.edvinn8.carradio;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.widget.Button;
import android.view.View;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.List;

/** Settings: automatic day/night switching, plus developer tools. More settings go here later. */
public class SettingsActivity extends Activity {
    private static final int REQUEST_LOCATION = 1;

    private NightMode nightMode;
    private TextView sunInfo;
    private View useLocation;
    private StationStore store;
    private TextView stationsInfo;
    private Button reload;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        nightMode = new NightMode(this);

        findViewById(R.id.settings_back).setOnClickListener(v -> finish());
        sunInfo = findViewById(R.id.night_sun_info);
        useLocation = findViewById(R.id.night_use_location);
        useLocation.setOnClickListener(v -> askForLocation());

        RadioGroup modes = findViewById(R.id.night_mode_group);
        String mode = nightMode.getMode();
        modes.check(NightMode.SYSTEM.equals(mode) ? R.id.night_mode_system
                : NightMode.SUN.equals(mode) ? R.id.night_mode_sun : R.id.night_mode_manual);
        modes.setOnCheckedChangeListener((group, checkedId) -> {
            String selected = checkedId == R.id.night_mode_system ? NightMode.SYSTEM
                    : checkedId == R.id.night_mode_sun ? NightMode.SUN : NightMode.MANUAL;
            nightMode.setMode(selected);
            if (NightMode.SUN.equals(selected) && !nightMode.hasLocationPermission()) askForLocation();
            updateSunInfo();
        });

        store = new StationStore(this);
        stationsInfo = findViewById(R.id.settings_stations_info);
        reload = findViewById(R.id.settings_reload);
        reload.setOnClickListener(v -> reloadStations());
        updateStationsInfo();

        findViewById(R.id.settings_debugger).setOnClickListener(
                v -> startActivity(new Intent(this, DebugActivity.class)));
        ((TextView) findViewById(R.id.settings_version)).setText(
                getString(R.string.settings_version, BuildConfigHolder.versionName(this)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        nightMode.refreshLocation();
        updateSunInfo();
    }

    private void askForLocation() {
        requestPermissions(new String[] {Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        nightMode.refreshLocation();
        updateSunInfo();
    }

    private void updateSunInfo() {
        boolean sun = NightMode.SUN.equals(nightMode.getMode());
        sunInfo.setVisibility(sun ? View.VISIBLE : View.GONE);
        useLocation.setVisibility(sun && !nightMode.hasLocationPermission() ? View.VISIBLE : View.GONE);
        if (!sun) return;
        SunTimes today = nightMode.today();
        String times;
        if (today.alwaysUp) {
            times = getString(R.string.settings_sun_always_up);
        } else if (today.alwaysDown) {
            times = getString(R.string.settings_sun_always_down);
        } else {
            times = getString(R.string.settings_sun_times,
                    NightMode.format(today.sunriseMinutes), NightMode.format(today.sunsetMinutes));
        }
        String where;
        if (nightMode.hasDeviceLocation()) {
            where = getString(R.string.settings_sun_here);
        } else if (nightMode.hasLocationPermission()) {
            where = getString(R.string.settings_sun_waiting);
        } else {
            where = getString(R.string.settings_sun_default);
        }
        sunInfo.setText(times + "\n" + where);
    }

    private void updateStationsInfo() {
        long updated = store.getBrowseUpdatedAt();
        stationsInfo.setText(updated == 0 ? getString(R.string.settings_stations_never)
                : getString(R.string.settings_stations_info, store.getCachedBrowseList().size(),
                        DateUtils.getRelativeTimeSpanString(updated)));
    }

    private void reloadStations() {
        reload.setEnabled(false);
        stationsInfo.setText(R.string.settings_reloading);
        new Thread(() -> {
            String error = null;
            try {
                List<Station> fresh = store.fetchBrowseList();
                store.updateFavoritesFrom(fresh);
            } catch (IOException e) {
                error = e.getMessage();
            }
            String finalError = error;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                reload.setEnabled(true);
                updateStationsInfo();
                if (finalError != null) {
                    stationsInfo.setText(getString(R.string.settings_reload_failed, finalError));
                }
            });
        }).start();
    }
}
