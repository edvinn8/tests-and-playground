package io.github.edvinn8.carradio;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.widget.Button;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.List;

/** Settings: automatic day/night switching, station list, updates and developer tools. */
public class SettingsActivity extends Activity implements Updater.Listener {
    private static final int REQUEST_LOCATION = 1;
    private static final int REQUEST_NOTIFICATIONS = 2;
    /** Opening Settings checks for updates when the last check is older than this. */
    private static final long CHECK_ON_OPEN_MS = 60 * 60 * 1000L;

    private NightMode nightMode;
    private TextView sunInfo;
    private View useLocation;
    private StationStore store;
    private TextView stationsInfo;
    private Button reload;
    private Updater updater;
    private TextView updateInfo;
    private TextView updateNotes;
    private ProgressBar updateProgress;
    private Button updateButton;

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

        updater = Updater.get(this);
        updateInfo = findViewById(R.id.settings_update_info);
        updateNotes = findViewById(R.id.settings_update_notes);
        updateProgress = findViewById(R.id.settings_update_progress);
        updateButton = findViewById(R.id.settings_update_button);
        updateButton.setOnClickListener(v -> onUpdateButton());
        CheckBox auto = findViewById(R.id.settings_update_auto);
        auto.setChecked(updater.isAutoCheck());
        auto.setOnCheckedChangeListener((button, checked) -> {
            updater.setAutoCheck(checked);
            if (checked) askForNotifications();
        });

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
        updater.addListener(this);
        updater.cancelNotification();
        if (updater.getState() == Updater.State.IDLE
                && System.currentTimeMillis() - updater.getLastCheck() > CHECK_ON_OPEN_MS) {
            updater.checkAsync();
        }
        onUpdaterChanged();
    }

    @Override
    protected void onPause() {
        super.onPause();
        updater.removeListener(this);
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        }
    }

    private void onUpdateButton() {
        Updater.Release available = updater.getAvailable();
        if (available == null) {
            updater.checkAsync();
            return;
        }
        if (!updater.canInstall()) {
            // Android 8+: the user allows "install unknown apps" for this app once.
            updateInfo.setText(R.string.update_allow_install);
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        updater.downloadAndInstallAsync(available);
    }

    @Override
    public void onUpdaterChanged() {
        Updater.State state = updater.getState();
        Updater.Release available = updater.getAvailable();

        StringBuilder info = new StringBuilder(getString(R.string.update_current, updater.currentVersion()));
        info.append('\n');
        if (available != null) {
            info.append(getString(R.string.update_available, available.version,
                    Formatter.formatShortFileSize(this, available.size)));
        } else if (updater.getLastCheck() == 0) {
            info.append(getString(R.string.update_never_checked));
        } else {
            info.append(getString(R.string.update_up_to_date,
                    DateUtils.getRelativeTimeSpanString(updater.getLastCheck())));
        }
        if (updater.getMessage() != null) info.append('\n').append(updater.getMessage());
        updateInfo.setText(info);

        String notes = available == null ? "" : available.notes.trim();
        updateNotes.setText(notes);
        updateNotes.setVisibility(notes.isEmpty() ? View.GONE : View.VISIBLE);

        updateProgress.setVisibility(state == Updater.State.DOWNLOADING ? View.VISIBLE : View.GONE);
        updateProgress.setProgress(updater.getProgress());

        updateButton.setEnabled(state == Updater.State.IDLE);
        switch (state) {
            case CHECKING:
                updateButton.setText(R.string.update_checking);
                break;
            case DOWNLOADING:
                updateButton.setText(getString(R.string.update_downloading, updater.getProgress()));
                break;
            case INSTALLING:
                updateButton.setText(R.string.update_installing);
                break;
            default:
                updateButton.setText(available == null ? getString(R.string.update_check)
                        : getString(updater.isDownloaded(available) ? R.string.update_install
                                : R.string.update_download_install, available.version));
        }
    }

    private void askForLocation() {
        requestPermissions(new String[] {Manifest.permission.ACCESS_COARSE_LOCATION}, REQUEST_LOCATION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQUEST_LOCATION) return;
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
