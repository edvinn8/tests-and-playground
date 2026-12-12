package io.github.edvinn8.carradio;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.format.Formatter;
import android.widget.Button;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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
    private View recheckButton;
    private AppColors colors;
    private CheckBox carStart, carAutoplay;
    private View carPermission;
    private TextView carHint;

    /** Background presets: the dashboard's page and side-menu shades first, then a few others. */
    private static final int[] BACKGROUNDS = {
            0xFF0A0E1A, 0xFF141A44, 0xFF0E1338, 0xFF0B1120, 0xFF15171C, 0xFF000000, 0xFF08160F, 0xFF1C0B12,
    };
    /** Accent presets: the dashboard's cyan first. */
    private static final int[] ACCENTS = {
            0xFF22D3EE, 0xFF4F5BD5, 0xFF9AA0CD, 0xFF34D399, 0xFF3B82F6, 0xFFA78BFA, 0xFFE0484D,
            0xFFA3E635, 0xFFE5E7EB,
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        colors = AppColors.get(this);
        colors.apply(this);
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

        buildSwatches(R.id.settings_background_swatches, BACKGROUNDS, colors.background,
                R.string.color_pick_background, true);
        buildSwatches(R.id.settings_accent_swatches, ACCENTS, colors.accent,
                R.string.color_pick_accent, false);
        findViewById(R.id.settings_colors_reset).setOnClickListener(v -> {
            AppColors.reset(this);
            recreate();
        });

        store = new StationStore(this);
        findViewById(R.id.settings_countries).setOnClickListener(v -> chooseCountries());
        findViewById(R.id.settings_hidden).setOnClickListener(
                v -> startActivity(new Intent(this, HiddenStationsActivity.class)));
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
        recheckButton = findViewById(R.id.settings_update_recheck);
        recheckButton.setOnClickListener(v -> updater.checkAsync());
        CheckBox auto = findViewById(R.id.settings_update_auto);
        auto.setChecked(updater.isAutoCheck());
        auto.setOnCheckedChangeListener((button, checked) -> {
            updater.setAutoCheck(checked);
            if (checked) askForNotifications();
        });

        CheckBox showCountry = findViewById(R.id.settings_show_country);
        showCountry.setChecked(DisplayPrefs.showCountry(this));
        showCountry.setOnCheckedChangeListener((button, checked) -> DisplayPrefs.setShowCountry(this, checked));
        CheckBox showVolume = findViewById(R.id.settings_show_volume);
        showVolume.setChecked(DisplayPrefs.showVolume(this));
        showVolume.setOnCheckedChangeListener((button, checked) -> DisplayPrefs.setShowVolume(this, checked));

        RadioGroup dashboard = findViewById(R.id.dashboard_mode_group);
        String dashboardMode = Dashboard.mode(this);
        dashboard.check(Dashboard.MODE_OFF.equals(dashboardMode) ? R.id.dashboard_mode_off
                : Dashboard.MODE_TRACK.equals(dashboardMode) ? R.id.dashboard_mode_track
                : R.id.dashboard_mode_frequency);
        dashboard.setOnCheckedChangeListener((group, checkedId) -> Dashboard.setMode(this,
                checkedId == R.id.dashboard_mode_off ? Dashboard.MODE_OFF
                        : checkedId == R.id.dashboard_mode_track ? Dashboard.MODE_TRACK
                        : Dashboard.MODE_FREQUENCY));

        carStart = findViewById(R.id.settings_car_start);
        carAutoplay = findViewById(R.id.settings_car_autoplay);
        carPermission = findViewById(R.id.settings_car_permission);
        carHint = findViewById(R.id.settings_car_hint);
        carStart.setChecked(CarStart.isEnabled(this));
        carAutoplay.setChecked(CarStart.isAutoplay(this));
        carStart.setOnCheckedChangeListener((button, checked) -> {
            CarStart.setEnabled(this, checked);
            updateCarInfo();
            if (checked && !CarStart.canOpenScreen(this)) askToOpenAtStartUp();
        });
        carAutoplay.setOnCheckedChangeListener((button, checked) -> CarStart.setAutoplay(this, checked));
        carPermission.setOnClickListener(v -> askToOpenAtStartUp());

        findViewById(R.id.settings_debugger).setOnClickListener(
                v -> startActivity(new Intent(this, DebugActivity.class)));
        TextView version = findViewById(R.id.settings_version);
        version.setText(getString(R.string.settings_version, BuildConfigHolder.versionName(this)));
        // Hidden: the CAN debug screen.
        version.setOnLongClickListener(v -> {
            startActivity(new Intent(this, CanDebugActivity.class));
            return true;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (colors.isStale()) {
            recreate();
            return;
        }
        nightMode.refreshLocation();
        updateSunInfo();
        updateStationRows();
        updateCarInfo();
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

    /** One row of round colour swatches, plus a "custom" one that opens the colour picker. */
    private void buildSwatches(int rowId, int[] presets, int selected, int pickTitle, boolean background) {
        LinearLayout row = findViewById(rowId);
        float dp = getResources().getDisplayMetrics().density;
        int size = (int) (52 * dp);
        boolean isPreset = false;
        for (int color : presets) {
            boolean on = color == selected;
            isPreset |= on;
            View swatch = new View(this);
            swatch.setBackground(swatchDrawable(color, on, dp));
            swatch.setContentDescription(String.format(java.util.Locale.ROOT, "#%06X", color & 0xFFFFFF));
            swatch.setOnClickListener(v -> pick(color, background));
            addSwatch(row, swatch, size, dp);
        }
        TextView custom = new TextView(this);
        custom.setGravity(Gravity.CENTER);
        custom.setText("+");
        custom.setTextSize(24);
        custom.setTextColor(0xFFFFFFFF);
        // When the colour in use is not a preset, the custom swatch shows it, selected.
        custom.setBackground(isPreset ? swatchDrawable(0x00000000, false, dp) : swatchDrawable(selected, true, dp));
        if (!isPreset) custom.setText("");
        custom.setContentDescription(getString(R.string.settings_color_custom));
        custom.setOnClickListener(v -> ColorPickerDialog.show(this, pickTitle, selected,
                color -> pick(color, background)));
        addSwatch(row, custom, size, dp);
    }

    private static GradientDrawable swatchDrawable(int color, boolean selected, float dp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        d.setStroke((int) ((selected ? 3 : 1) * dp), selected ? 0xFFFFFFFF : 0x55FFFFFF);
        return d;
    }

    private static void addSwatch(LinearLayout row, View swatch, int size, float dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMarginEnd((int) (12 * dp));
        row.addView(swatch, lp);
    }

    private void pick(int color, boolean background) {
        if (background) AppColors.setBackground(this, color);
        else AppColors.setAccent(this, color);
        recreate();
    }

    private void updateCarInfo() {
        boolean on = CarStart.isEnabled(this);
        boolean allowed = CarStart.canOpenScreen(this);
        carAutoplay.setEnabled(on);
        carPermission.setVisibility(on && !allowed ? View.VISIBLE : View.GONE);
        String status = on ? getString(allowed ? R.string.settings_car_ready : R.string.settings_car_needs_permission) + "\n\n" : "";
        carHint.setText(status + getString(R.string.settings_car_hint));
    }

    /** Opens Android's "Display over other apps" page for CC Radio. */
    private void askToOpenAtStartUp() {
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())));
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
        if (state == Updater.State.CHECKING && available != null) {
            info.append('\n').append(getString(R.string.update_checking));
        }
        if (updater.getMessage() != null) info.append('\n').append(updater.getMessage());
        updateInfo.setText(info);

        String notes = available == null ? "" : available.notes.trim();
        updateNotes.setText(notes);
        updateNotes.setVisibility(notes.isEmpty() ? View.GONE : View.VISIBLE);

        updateProgress.setVisibility(state == Updater.State.DOWNLOADING ? View.VISIBLE : View.GONE);
        updateProgress.setProgress(updater.getProgress());

        updateButton.setEnabled(state == Updater.State.IDLE);
        recheckButton.setVisibility(available != null && state != Updater.State.DOWNLOADING
                && state != Updater.State.INSTALLING ? View.VISIBLE : View.GONE);
        recheckButton.setEnabled(state == Updater.State.IDLE);
        recheckButton.setAlpha(state == Updater.State.IDLE ? 1f : 0.4f);
        switch (state) {
            case CHECKING:
                if (available == null) {
                    updateButton.setText(R.string.update_checking);
                    break;
                }
                // Checking again with an update known: the install button keeps its label.
                updateButton.setText(getString(updater.isDownloaded(available) ? R.string.update_install
                        : R.string.update_download_install, available.version));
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

    private void updateStationRows() {
        List<Countries.Country> enabled = Countries.enabled(this);
        List<String> names = new ArrayList<>();
        for (Countries.Country c : enabled) names.add(c.name);
        ((TextView) findViewById(R.id.settings_countries_summary)).setText(
                names.isEmpty() ? getString(R.string.settings_countries_none) : TextUtils.join(", ", names));
        int hidden = store.getHidden().size();
        ((TextView) findViewById(R.id.settings_hidden_summary)).setText(hidden == 0
                ? getString(R.string.settings_hidden_none)
                : getResources().getQuantityString(R.plurals.settings_hidden_summary, hidden, hidden));
        updateStationsInfo();
    }

    /**
     * Turns country lists on or off and orders them: the main screen shows a tab for each one
     * that is on, in this order. Arrows move a country up or down.
     */
    private void chooseCountries() {
        List<Countries.Country> order = Countries.allInOrder(this);
        Set<String> on = new HashSet<>();
        for (Countries.Country c : Countries.enabled(this)) on.add(c.code);
        AppDialog dialog = new AppDialog(this).title(getString(R.string.settings_countries),
                getString(R.string.countries_subtitle));
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        dialog.view(rows);
        renderCountries(dialog, rows, order, on);
        dialog.secondary(getString(android.R.string.cancel), v -> dialog.dismiss());
        dialog.primary(getString(R.string.countries_save), v -> {
            List<String> codes = new ArrayList<>();
            for (Countries.Country c : order) if (on.contains(c.code)) codes.add(c.code);
            Countries.setEnabled(this, codes);
            updateStationRows();
            dialog.dismiss();
        });
        dialog.show();
    }

    private void renderCountries(AppDialog dialog, LinearLayout rows, List<Countries.Country> order, Set<String> on) {
        rows.removeAllViews();
        float dp = getResources().getDisplayMetrics().density;
        for (int i = 0; i < order.size(); i++) {
            Countries.Country country = order.get(i);
            int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (12 * dp), 0, (int) (8 * dp), 0);

            CheckBox box = dialog.newCheck(country.name, on.contains(country.code));
            box.setOnCheckedChangeListener((b, checked) -> {
                if (checked) on.add(country.code);
                else on.remove(country.code);
            });
            row.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

            int size = (int) (48 * dp);
            View up = dialog.iconButton(R.drawable.ic_arrow_up, getString(R.string.countries_up, country.name), v -> {
                order.add(index - 1, order.remove(index));
                renderCountries(dialog, rows, order, on);
            });
            View down = dialog.iconButton(R.drawable.ic_arrow_down, getString(R.string.countries_down, country.name), v -> {
                order.add(index + 1, order.remove(index));
                renderCountries(dialog, rows, order, on);
            });
            up.setEnabled(i > 0);
            up.setAlpha(i > 0 ? 1f : 0.25f);
            down.setEnabled(i < order.size() - 1);
            down.setAlpha(i < order.size() - 1 ? 1f : 0.25f);
            row.addView(up, new LinearLayout.LayoutParams(size, size));
            row.addView(down, new LinearLayout.LayoutParams(size, size));
            rows.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private void updateStationsInfo() {
        List<Countries.Country> enabled = Countries.enabled(this);
        StringBuilder info = new StringBuilder();
        for (Countries.Country c : enabled) {
            if (info.length() > 0) info.append('\n');
            long updated = store.getUpdatedAt(c.code);
            info.append(updated == 0 ? getString(R.string.settings_stations_country_never, c.name)
                    : getString(R.string.settings_stations_info, c.name, store.getCachedList(c.code).size(),
                            DateUtils.getRelativeTimeSpanString(updated)));
        }
        stationsInfo.setText(info);
        stationsInfo.setVisibility(enabled.isEmpty() ? View.GONE : View.VISIBLE);
        reload.setVisibility(enabled.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void reloadStations() {
        reload.setEnabled(false);
        stationsInfo.setText(R.string.settings_reloading);
        List<Countries.Country> enabled = Countries.enabled(this);
        new Thread(() -> {
            StringBuilder errors = new StringBuilder();
            for (Countries.Country c : enabled) {
                try {
                    store.updateFavoritesFrom(store.fetchCountry(c.code));
                } catch (IOException e) {
                    if (errors.length() > 0) errors.append("; ");
                    errors.append(c.name).append(": ").append(e.getMessage());
                }
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                reload.setEnabled(true);
                updateStationsInfo();
                if (errors.length() > 0) {
                    stationsInfo.append("\n" + getString(R.string.settings_reload_failed, errors));
                }
            });
        }).start();
    }
}
