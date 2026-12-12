package io.github.edvinn8.carradio;

import android.Manifest;
import android.app.Activity;
import android.provider.Settings;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.widget.AdapterView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;

import java.io.IOException;
import java.util.ArrayList;
import java.text.Normalizer;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The main screen. Day mode ("now playing first"): a large now-playing area with a scrollable
 * station list beside it. Night mode: near-black, dimmed, with the screen edges as big
 * previous/next zones. Night mode is switched by the moon/sun button or automatically
 * (see {@link NightMode} and Settings).
 */
public class MainActivity extends Activity implements Updater.Listener {
    /** Opening the app checks for updates when the last check is older than this. */
    private static final long CHECK_ON_OPEN_MS = 6 * 60 * 60 * 1000L;
    private AppDialog updateDialog;
    private Button updateButton;
    private AppColors colors;
    private boolean resumed;
    /** Opened by "start with the car": play the last station once the player is connected. */
    private boolean autoplayPending;

    /** The favorites tab; the other tabs are keyed by country code. */
    private static final String TAB_FAVORITES = "favorites";
    /** Online search starts this long after the last keystroke. */
    private static final long SEARCH_DELAY_MS = 600;

    private static final long NIGHT_CHECK_INTERVAL_MS = 30_000;
    private static final int MAX_DOTS = 12;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Executor mainExecutor = mainHandler::post;
    private final ExecutorService background = Executors.newSingleThreadExecutor();
    private final Runnable nightCheck = new Runnable() {
        @Override
        public void run() {
            applyNightMode();
            mainHandler.postDelayed(this, NIGHT_CHECK_INTERVAL_MS);
        }
    };

    private StationStore store;
    private NightMode nightMode;
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;

    private String tab = TAB_FAVORITES;
    private List<Countries.Country> countries = new ArrayList<>();
    private final Map<String, List<Station>> countryLists = new HashMap<>();
    private final Map<String, String> countryErrors = new HashMap<>();
    private final Set<String> loadingCountries = new HashSet<>();
    private final Map<String, Button> countryTabs = new HashMap<>();

    // Search: matches in the saved lists show at once, the directory's results follow.
    private boolean searching;
    private String searchQuery = "";
    private List<Station> onlineResults = Collections.emptyList();
    private boolean searchingOnline;
    private String searchError;
    private int searchGeneration;
    private Object backCallback;
    private final Runnable onlineSearch = this::searchOnline;
    private boolean night;
    /** Station whose logo is shown; "" until the first update so the placeholder gets drawn. */
    private String logoId = "";
    private int dotsCount = -1, dotsIndex = -1;

    // Day views
    private View dayRoot;
    /** Each country's list is fetched once per app start; it rarely changes. Settings can reload. */
    private static final Set<String> fetchedThisRun = new HashSet<>();
    private Button tabFavorites;
    private View tabRow, searchRow;
    private EditText searchInput;
    private ListView listView;
    private TextView emptyView, nowState, nowStation, nowCountry, nowDetails, nowSong;
    private View nowSongBlock;
    private ProgressBar progress;
    private ImageView nowLogo;
    private ImageButton playStop, nowStar;
    private StationAdapter adapter;
    private VolumePanel volumePanel;

    // Night views
    private View nightRoot;
    private TextView nightPrevLabel, nightNextLabel;
    private TextView nightStation, nightSong, nightStatus;
    private ImageView nightLogo;
    private ImageButton nightPlayStop;
    private LinearLayout nightDots;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        UpdateJobService.schedule(this);
        askForNotificationsOnce();
        setContentView(R.layout.activity_main);
        colors = AppColors.get(this);
        colors.apply(this);
        store = new StationStore(this);
        nightMode = new NightMode(this);

        dayRoot = findViewById(R.id.day_root);
        tabFavorites = findViewById(R.id.tab_favorites);
        tabRow = findViewById(R.id.tab_row);
        searchRow = findViewById(R.id.search_row);
        searchInput = findViewById(R.id.search_input);
        listView = findViewById(R.id.list);
        emptyView = findViewById(R.id.empty);
        progress = findViewById(R.id.progress);
        nowLogo = findViewById(R.id.now_logo);
        nowState = findViewById(R.id.now_state);
        nowStation = findViewById(R.id.now_station);
        nowCountry = findViewById(R.id.now_country);
        nowDetails = findViewById(R.id.now_details);
        nowSongBlock = findViewById(R.id.now_song_block);
        nowSong = findViewById(R.id.now_song);
        playStop = findViewById(R.id.play_stop);
        // Icon on the accent-coloured play button: dark on light accents, white on dark ones.
        playStop.setImageTintList(android.content.res.ColorStateList.valueOf(colors.onAccent));
        nowStar = findViewById(R.id.now_star);

        nightRoot = findViewById(R.id.night_root);
        nightPrevLabel = findViewById(R.id.night_prev_label);
        nightNextLabel = findViewById(R.id.night_next_label);
        nightStation = findViewById(R.id.night_station);
        nightSong = findViewById(R.id.night_song);
        nightStatus = findViewById(R.id.night_status);
        nightLogo = findViewById(R.id.night_logo);
        nightPlayStop = findViewById(R.id.night_play_stop);
        nightDots = findViewById(R.id.night_dots);
        nowLogo.setClipToOutline(true);
        // Tap the cover to switch it: logo found online, initials, radio picture.
        nowLogo.setOnClickListener(v -> nextCover());
        nightLogo.setClipToOutline(true);

        // Hardware volume keys control the radio, not the ringer, while the app is open.
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        volumePanel = new VolumePanel(this);
        findViewById(R.id.open_volume).setOnClickListener(v -> volumePanel.show());
        findViewById(R.id.night_volume).setOnClickListener(v -> volumePanel.show());

        adapter = new StationAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> play(adapter.stations, position));
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            // In My stations a long press picks the station up to reorder it; letting go without
            // moving opens the menu, as in the other lists.
            if (!searching && TAB_FAVORITES.equals(tab)) startDrag(position);
            else showStationMenu(adapter.getItem(position));
            return true;
        });
        listView.setOnTouchListener((v, event) -> onListTouch(event));

        tabFavorites.setOnClickListener(v -> showTab(TAB_FAVORITES));
        setUpSearch();
        findViewById(R.id.prev).setOnClickListener(v -> previous());
        findViewById(R.id.next).setOnClickListener(v -> next());
        findViewById(R.id.night_prev).setOnClickListener(v -> previous());
        findViewById(R.id.night_next).setOnClickListener(v -> next());
        playStop.setOnClickListener(v -> togglePlayStop());
        nightPlayStop.setOnClickListener(v -> togglePlayStop());
        nowStar.setOnClickListener(v -> toggleCurrentFavorite());
        findViewById(R.id.night_toggle).setOnClickListener(v -> setNightByUser(true));
        // Sun in night mode: back to the day screen with its list.
        findViewById(R.id.night_day).setOnClickListener(v -> setNightByUser(false));
        findViewById(R.id.open_settings).setOnClickListener(v -> openSettings());
        findViewById(R.id.night_settings).setOnClickListener(v -> openSettings());

        autoplayPending = isStartedByCar(getIntent());
        updateCountries();
        showTab(store.getFavorites().isEmpty() && !countries.isEmpty() ? countries.get(0).code : TAB_FAVORITES);
        updateNowPlaying();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isStartedByCar(intent)) {
            autoplayPending = true;
            maybeAutoplay();
        }
    }

    private static boolean isStartedByCar(Intent intent) {
        return intent != null && intent.getBooleanExtra(CarStart.EXTRA_STARTED_BY_CAR, false);
    }

    /** After "start with the car" opened the app: play the last station, if that is turned on. */
    private void maybeAutoplay() {
        if (!autoplayPending || controller == null) return;
        autoplayPending = false;
        getIntent().removeExtra(CarStart.EXTRA_STARTED_BY_CAR); // Not again after a rotation.
        if (!CarStart.isAutoplay(this) || controller.getPlayWhenReady()) return;
        ButtonLog.addPersistent(this, ButtonLog.SRC_POWER, "start with the car: playing the last station");
        togglePlayStop();
    }

    @Override
    protected void onStart() {
        super.onStart();
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
            } catch (ExecutionException | InterruptedException e) {
                nowDetails.setText(getString(R.string.status_error, String.valueOf(e.getMessage())));
                return;
            }
            controller.addListener(new Player.Listener() {
                @Override
                public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
                    updateNowPlaying();
                }
            });
            updateNowPlaying();
            maybeAutoplay();
        }, mainExecutor);
    }

    /**
     * Shows or hides the volume buttons. Hidden ones keep their space (INVISIBLE, not GONE),
     * so the night status stays centred and the other buttons don't move.
     */
    private void updateVolumeButtons() {
        int visibility = DisplayPrefs.showVolume(this) ? View.VISIBLE : View.INVISIBLE;
        findViewById(R.id.open_volume).setVisibility(visibility);
        findViewById(R.id.night_volume).setVisibility(visibility);
        if (visibility != View.VISIBLE) volumePanel.hide();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (colors.isStale()) {
            // Colours were changed in Settings: rebuild the screen with the new palette.
            recreate();
            return;
        }
        // Settings may have changed, and scheduled night mode needs the clock checked.
        mainHandler.removeCallbacks(nightCheck);
        nightMode.refreshLocation();
        nightCheck.run();
        // Countries may have been turned on or off, lists reloaded or stations unhidden in Settings.
        updateCountries();
        refreshList();
        updateNowPlaying(); // e.g. the country line turned on or off
        updateVolumeButtons();

        resumed = true;
        Updater updater = Updater.get(this);
        updater.addListener(this);
        if (updater.getState() == Updater.State.IDLE
                && System.currentTimeMillis() - updater.getLastCheck() > CHECK_ON_OPEN_MS) {
            updater.checkAsync();
        }
        onUpdaterChanged();
    }

    /**
     * A dot on the settings buttons while a newer version is available, and a pop-up the first
     * time the app sees that version (until "Later").
     */
    @Override
    public void onUpdaterChanged() {
        Updater updater = Updater.get(this);
        Updater.Release available = updater.getAvailable();
        int visibility = available != null ? View.VISIBLE : View.GONE;
        findViewById(R.id.settings_update_dot).setVisibility(visibility);
        findViewById(R.id.night_settings_update_dot).setVisibility(visibility);

        if (updateDialog != null && updateDialog.isShowing()) {
            bindUpdateDialog();
        } else if (resumed && available != null && !updater.isDismissed(available)
                && updater.getState() == Updater.State.IDLE) {
            showUpdateDialog(available);
        }
    }

    private void showUpdateDialog(Updater.Release release) {
        Updater updater = Updater.get(this);
        View body = LayoutInflater.from(this).inflate(R.layout.dialog_update, null);
        TextView notes = body.findViewById(R.id.update_dialog_notes);
        String text = release.notes.trim();
        notes.setText(text.isEmpty() ? getString(R.string.update_dialog_no_notes) : text);

        updateDialog = new AppDialog(this)
                .title(getString(R.string.update_dialog_title, release.version),
                        getString(R.string.update_dialog_subtitle, updater.currentVersion()))
                .icon(R.mipmap.ic_launcher)
                .view(body)
                .onCancel(() -> updater.dismiss(release));
        updateDialog.secondary(getString(R.string.update_later), v -> {
            updater.dismiss(release);
            updateDialog.dismiss();
        });
        // The update button keeps the pop-up open to show the download.
        updateButton = updateDialog.primary(getString(R.string.update_now), v -> {
            if (!updater.canInstall()) {
                // Android 8+: allow "install unknown apps" for this app once.
                TextView status = updateDialog.find(R.id.update_dialog_status);
                status.setText(R.string.update_dialog_allow);
                status.setVisibility(View.VISIBLE);
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
                return;
            }
            updater.downloadAndInstallAsync(release);
        });
        updateDialog.show();
        ((ProgressBar) updateDialog.find(R.id.update_dialog_progress))
                .setProgressTintList(android.content.res.ColorStateList.valueOf(colors.accent));
        bindUpdateDialog();
    }

    /** Shows download progress and errors in the open pop-up. */
    private void bindUpdateDialog() {
        Updater updater = Updater.get(this);
        Updater.Release release = updater.getAvailable();
        if (release == null) {
            updateDialog.dismiss();
            return;
        }
        Updater.State state = updater.getState();
        TextView status = updateDialog.find(R.id.update_dialog_status);
        ProgressBar bar = updateDialog.find(R.id.update_dialog_progress);
        Button update = updateButton;
        if (status == null || bar == null || update == null) return;

        String message = null;
        if (state == Updater.State.DOWNLOADING) {
            message = getString(R.string.update_downloading, updater.getProgress());
        } else if (state == Updater.State.INSTALLING) {
            message = getString(R.string.update_installing);
        } else if (updater.getMessage() != null) {
            message = updater.getMessage();
        }
        if (message != null) status.setText(message);
        status.setVisibility(message != null || status.length() > 0 ? View.VISIBLE : View.GONE);
        bar.setVisibility(state == Updater.State.DOWNLOADING ? View.VISIBLE : View.GONE);
        bar.setProgress(updater.getProgress());
        update.setEnabled(state == Updater.State.IDLE);
        update.setText(updater.isDownloaded(release) ? R.string.update_install_now : R.string.update_now);
    }

    @Override
    protected void onPause() {
        volumePanel.hide();
        mainHandler.removeCallbacks(nightCheck);
        resumed = false;
        Updater.get(this).removeListener(this);
        super.onPause();
    }

    @Override
    protected void onStop() {
        MediaController.releaseFuture(controllerFuture);
        controller = null;
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (updateDialog != null) updateDialog.dismiss();
        background.shutdownNow();
        super.onDestroy();
    }

    /** Logs every key the car delivers to this screen; nothing is consumed here. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        ButtonLog.add(ButtonLog.SRC_KEY, "main screen: " + ButtonLog.describe(event));
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN
                || code == KeyEvent.KEYCODE_VOLUME_MUTE) {
            volumePanel.onHardwareVolumeKey();
        }
        // Back closes the search. Android 13+ uses the callback registered in openSearch().
        if (code == KeyEvent.KEYCODE_BACK && searching && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (event.getAction() == KeyEvent.ACTION_UP) closeSearch();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    // ---- Night mode -------------------------------------------------------------------------

    private void setNightByUser(boolean value) {
        nightMode.setNightByUser(value);
        applyNightMode();
    }

    private void applyNightMode() {
        boolean wanted = nightMode.isNight();
        if (wanted == night && dayRoot.getVisibility() != nightRoot.getVisibility()) return;
        night = wanted;
        dayRoot.setVisibility(night ? View.GONE : View.VISIBLE);
        nightRoot.setVisibility(night ? View.VISIBLE : View.GONE);
        colors.setBars(this, night);
    }

    // ---- Playback ----------------------------------------------------------------------------

    /** Plays one station; next/previous (and the steering wheel) then move through this list. */
    private void play(List<Station> stations, int index) {
        if (controller == null || stations.isEmpty()) return;
        List<Station> playlist = new ArrayList<>(stations);
        store.saveLastPlaylist(playlist, index);
        List<MediaItem> items = new ArrayList<>(playlist.size());
        for (Station s : playlist) items.add(s.toMediaItem());
        controller.setMediaItems(items, index, C.TIME_UNSET);
        controller.prepare();
        controller.play();
    }

    private void previous() {
        if (controller != null && controller.getMediaItemCount() > 0) controller.seekToPreviousMediaItem();
    }

    private void next() {
        if (controller != null && controller.getMediaItemCount() > 0) controller.seekToNextMediaItem();
    }

    private void togglePlayStop() {
        if (controller == null) return;
        if (controller.getPlayWhenReady()) {
            controller.pause(); // The service turns this into a stop (see LiveRadioPlayer).
        } else if (controller.getMediaItemCount() > 0) {
            controller.prepare();
            controller.play();
        } else {
            List<Station> last = store.getLastPlaylist();
            if (!last.isEmpty()) play(last, Math.min(store.getLastIndex(), last.size() - 1));
        }
    }

    private void toggleCurrentFavorite() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        if (item == null) return;
        Station station = findStation(item.mediaId);
        if (station == null) return;
        store.toggleFavorite(station);
        refreshList();
        updateNowPlaying();
    }

    private void nextCover() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        Station station = item == null ? null : findStation(item.mediaId);
        if (station == null) return;
        StationArt.nextCover(this, station);
        logoId = ""; // Load again with the new choice.
        updateLogos(item);
        adapter.notifyDataSetChanged();
    }

    private String countryLineId;
    private String countryLineText = "";

    /** "🇭🇺  Hungary" for the playing station, or "" if its country is not known. */
    private String countryLine(String id) {
        if (id.equals(countryLineId)) return countryLineText;
        Station station = findStation(id);
        String code = station != null ? station.country : "";
        if (code.isEmpty()) {
            // Saved before stations carried their country: the country list it is in tells.
            for (Map.Entry<String, List<Station>> e : countryLists.entrySet()) {
                for (Station s : e.getValue()) if (s.id.equals(id)) code = e.getKey();
            }
        }
        String text = "";
        if (code.length() == 2) {
            code = code.toUpperCase(Locale.ROOT);
            Countries.Country known = Countries.find(code);
            String name = known != null ? known.name
                    : new Locale("", code).getDisplayCountry(Locale.ENGLISH);
            text = flag(code) + "  " + name;
        }
        // Remember only a known country; an unknown one may become known once the lists load.
        countryLineId = text.isEmpty() ? null : id;
        countryLineText = text;
        return text;
    }

    /** The flag emoji for a two-letter country code. */
    private static String flag(String code) {
        int first = 0x1F1E6 + code.charAt(0) - 'A';
        int second = 0x1F1E6 + code.charAt(1) - 'A';
        return new String(Character.toChars(first)) + new String(Character.toChars(second));
    }

    /** The full Station for a playing item, from whichever list it came from. */
    private Station findStation(String id) {
        for (Station s : store.getFavorites()) if (s.id.equals(id)) return s;
        for (List<Station> list : countryLists.values()) for (Station s : list) if (s.id.equals(id)) return s;
        for (Station s : onlineResults) if (s.id.equals(id)) return s;
        for (Station s : store.getLastPlaylist()) if (s.id.equals(id)) return s;
        return null;
    }

    private void updateNowPlaying() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        String station = item == null ? getString(R.string.nothing_playing) : String.valueOf(item.mediaMetadata.title);

        // The stream's own metadata (ICY) usually carries "Artist - Song" while playing.
        String song = null;
        if (controller != null && item != null) {
            MediaMetadata meta = controller.getMediaMetadata();
            CharSequence title = meta.title;
            if (title != null && !TextUtils.equals(title, station)) {
                song = meta.artist != null ? meta.artist + " - " + title : title.toString();
            }
        }

        boolean playing = controller != null && controller.getPlayWhenReady();
        PlaybackException error = controller == null ? null : controller.getPlayerError();
        int state = controller == null ? Player.STATE_IDLE : controller.getPlaybackState();
        String stateLabel;
        boolean live = false;
        if (!playing || item == null) {
            stateLabel = getString(R.string.state_stopped);
        } else if (error != null) {
            stateLabel = getString(R.string.state_reconnecting);
        } else if (state == Player.STATE_READY) {
            stateLabel = getString(R.string.state_live);
            live = true;
        } else {
            stateLabel = getString(R.string.state_connecting);
        }
        Bundle extras = item == null ? null : item.mediaMetadata.extras;
        String details = extras == null ? "" : extras.getString("details", "");
        if (error != null) {
            details = getString(playing ? R.string.status_retrying : R.string.status_error, error.getErrorCodeName());
        }

        // Day
        nowStation.setText(station);
        nowState.setText(stateLabel);
        nowState.setVisibility(item == null ? View.INVISIBLE : View.VISIBLE);
        nowState.setBackgroundResource(live ? R.drawable.bg_pill_live : R.drawable.bg_pill_muted);
        colors.applyTo(nowState);
        nowState.setTextColor(live ? colors.accent : getColor(R.color.text_secondary));
        String country = item == null || !DisplayPrefs.showCountry(this) ? "" : countryLine(item.mediaId);
        nowCountry.setText(country);
        nowCountry.setVisibility(country.isEmpty() ? View.GONE : View.VISIBLE);
        nowDetails.setText(details);
        nowSong.setText(song);
        nowSongBlock.setVisibility(song == null ? View.GONE : View.VISIBLE);
        playStop.setImageResource(playing ? R.drawable.ic_stop : R.drawable.ic_play);
        playStop.setContentDescription(getString(playing ? R.string.stop : R.string.play));
        boolean favorite = item != null && store.getFavoriteIds().contains(item.mediaId);
        nowStar.setImageResource(favorite ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
        nowStar.setContentDescription(getString(favorite ? R.string.unfavorite : R.string.favorite));
        nowStar.setVisibility(item == null ? View.INVISIBLE : View.VISIBLE);

        // Night
        nightStation.setText(station);
        nightSong.setText(song);
        nightSong.setVisibility(song == null ? View.GONE : View.VISIBLE);
        String nightLine = live ? (details.isEmpty() ? stateLabel : stateLabel + " · " + details)
                : (item == null ? "" : stateLabel);
        nightStatus.setText(nightLine);
        nightPlayStop.setImageResource(playing ? R.drawable.ic_stop : R.drawable.ic_play);
        nightPlayStop.setContentDescription(getString(playing ? R.string.stop : R.string.play));
        updateNeighbours();

        updateLogos(item);
        if (adapter.setPlayingId(item == null ? null : item.mediaId)) scrollToPlaying();
    }

    /** Keeps the playing station visible in the list when next/previous moves past the screen. */
    /** Android 13+: ask once for notifications, so background update checks can tell about new versions. */
    private void askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !Updater.get(this).isAutoCheck()) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        android.content.SharedPreferences prefs = getSharedPreferences("updates", MODE_PRIVATE);
        if (prefs.getBoolean("asked_notifications", false)) return;
        prefs.edit().putBoolean("asked_notifications", true).apply();
        requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private void scrollToPlaying() {
        int position = adapter.positionOf(adapter.playingId);
        if (position < 0) return;
        listView.post(() -> {
            int first = listView.getFirstVisiblePosition();
            int last = listView.getLastVisiblePosition();
            // Fully visible already (the edge rows can be cut off): leave the list alone.
            if (position > first && position < last) return;
            if (Math.abs(position - (position < first ? first : last)) > 8) {
                listView.setSelection(Math.max(0, position - 1)); // Far away: jump.
            } else {
                listView.smoothScrollToPositionFromTop(position, listView.getHeight() / 3, 250);
            }
        });
    }

    /** Night mode's edge zones show which station they go to, plus a position indicator. */
    private void updateNeighbours() {
        int count = controller == null ? 0 : controller.getMediaItemCount();
        int index = controller == null ? -1 : controller.getCurrentMediaItemIndex();
        if (count > 1 && index >= 0) {
            nightPrevLabel.setText(titleAt(controller.getPreviousMediaItemIndex()));
            nightNextLabel.setText(titleAt(controller.getNextMediaItemIndex()));
        } else {
            nightPrevLabel.setText("");
            nightNextLabel.setText("");
        }
        if (count == dotsCount && index == dotsIndex) return;
        dotsCount = count;
        dotsIndex = index;
        nightDots.removeAllViews();
        if (count < 2) return;
        nightDots.setContentDescription(getString(R.string.station_position, index + 1, count));
        if (count > MAX_DOTS) {
            TextView text = new TextView(this);
            text.setText(getString(R.string.station_position, index + 1, count));
            text.setTextColor(getColor(R.color.night_text_secondary));
            text.setTextSize(14);
            nightDots.addView(text);
            return;
        }
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < count; i++) {
            View dot = new View(this);
            boolean current = i == index;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    (int) ((current ? 24 : 8) * density), (int) (8 * density));
            lp.setMarginStart(i == 0 ? 0 : (int) (10 * density));
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(current ? R.drawable.bg_dot_night_active : R.drawable.bg_dot_night);
            colors.applyTo(dot);
            nightDots.addView(dot);
        }
    }

    private String titleAt(int index) {
        if (index < 0 || controller == null || index >= controller.getMediaItemCount()) return "";
        return String.valueOf(controller.getMediaItemAt(index).mediaMetadata.title);
    }

    private void updateLogos(MediaItem item) {
        String id = item == null ? null : item.mediaId;
        if (TextUtils.equals(id, logoId)) return;
        logoId = id;
        if (item == null) {
            for (ImageView v : new ImageView[] {nowLogo, nightLogo}) {
                StationArt.clear(v);
                v.setImageResource(R.drawable.ic_launcher_foreground);
            }
            return;
        }
        Station station = findStation(item.mediaId);
        if (station == null) {
            Uri art = item.mediaMetadata.artworkUri;
            Bundle extras = item.mediaMetadata.extras;
            station = new Station(item.mediaId, String.valueOf(item.mediaMetadata.title), "",
                    art == null ? "" : art.toString(), "", 0, false,
                    extras == null ? "" : extras.getString(Station.EXTRA_HOMEPAGE, ""));
        }
        StationArt.load(nowLogo, station);
        StationArt.load(nightLogo, station);
    }

    // ---- Lists -------------------------------------------------------------------------------

    /** Builds a tab per country turned on in Settings, and loads their lists. */
    private void updateCountries() {
        List<Countries.Country> enabled = Countries.enabled(this);
        boolean changed = enabled.size() != countries.size();
        for (int i = 0; !changed && i < enabled.size(); i++) {
            changed = !enabled.get(i).code.equals(countries.get(i).code);
        }
        countries = enabled;
        if (changed || countryTabs.isEmpty()) {
            LinearLayout tabs = findViewById(R.id.tabs);
            tabs.removeViews(1, tabs.getChildCount() - 1);
            countryTabs.clear();
            for (Countries.Country country : countries) {
                Button button = (Button) getLayoutInflater().inflate(R.layout.tab_button, tabs, false);
                button.setText(country.name);
                button.setOnClickListener(v -> showTab(country.code));
                colors.applyTo(button);
                tabs.addView(button);
                countryTabs.put(country.code, button);
            }
            if (!TAB_FAVORITES.equals(tab) && !countryTabs.containsKey(tab)) tab = TAB_FAVORITES;
            updateTabSelection();
        }
        for (Countries.Country country : countries) {
            String code = country.code;
            if (!loadingCountries.contains(code)) countryLists.put(code, store.getCachedList(code));
            // Quietly in the background, once per app start; the saved list shows meanwhile.
            if (fetchedThisRun.add(code)) loadCountry(code);
        }
    }

    private void showTab(String newTab) {
        tab = newTab;
        updateTabSelection();
        List<Station> list = countryLists.get(tab);
        if (list != null && list.isEmpty() && !loadingCountries.contains(tab)) loadCountry(tab);
        refreshList();
        scrollToPlaying();
    }

    private void updateTabSelection() {
        tabFavorites.setSelected(TAB_FAVORITES.equals(tab));
        for (Map.Entry<String, Button> e : countryTabs.entrySet()) {
            boolean selected = e.getKey().equals(tab);
            e.getValue().setSelected(selected);
            if (selected) {
                Button button = e.getValue();
                View scroll = findViewById(R.id.tab_scroll);
                scroll.post(() -> ((android.widget.HorizontalScrollView) scroll).smoothScrollTo(
                        Math.max(0, button.getLeft() - button.getWidth()), 0));
            }
        }
    }

    /** The stations the list shows now, without hidden ones. */
    private List<Station> currentList() {
        if (searching) return store.withoutHidden(searchResults());
        if (TAB_FAVORITES.equals(tab)) return store.withoutHidden(store.getFavorites());
        List<Station> list = countryLists.get(tab);
        return list == null ? Collections.emptyList() : store.withoutHidden(list);
    }

    private void refreshList() {
        if (dragId != null) return; // Mid-drag: the list is being reordered by hand.
        List<Station> stations = currentList();
        adapter.setStations(stations, store.getFavoriteIds());
        boolean loading = searching ? searchingOnline : loadingCountries.contains(tab);
        progress.setVisibility(loading && stations.isEmpty() ? View.VISIBLE : View.GONE);
        if (stations.isEmpty() && !loading) {
            if (searching) {
                if (normalize(searchQuery).isEmpty()) {
                    emptyView.setText(R.string.search_prompt);
                } else if (searchError != null) {
                    emptyView.setText(getString(R.string.search_failed, searchError));
                } else {
                    emptyView.setText(R.string.search_none);
                }
            } else if (TAB_FAVORITES.equals(tab)) {
                emptyView.setText(R.string.empty_favorites);
            } else if (countryErrors.containsKey(tab)) {
                emptyView.setText(getString(R.string.load_failed, countryErrors.get(tab)));
            } else {
                emptyView.setText(R.string.empty_browse);
            }
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    private void loadCountry(String code) {
        if (!loadingCountries.add(code)) return;
        countryErrors.remove(code);
        refreshList();
        background.execute(() -> {
            List<Station> result = null;
            String error = null;
            try {
                result = store.fetchCountry(code);
            } catch (IOException e) {
                error = e.getMessage();
            }
            List<Station> finalResult = result;
            String finalError = error;
            mainHandler.post(() -> {
                if (isDestroyed()) return;
                loadingCountries.remove(code);
                if (finalResult != null) {
                    countryLists.put(code, finalResult);
                    store.updateFavoritesFrom(finalResult);
                } else {
                    countryErrors.put(code, String.valueOf(finalError));
                }
                refreshList();
            });
        });
    }

    // ---- Reordering My stations (long press and drag) ---------------------------------------

    private String dragId;
    private int dragFrom, dragTo;
    private boolean dragMoved;
    private float touchY;
    private List<String> idsBeforeDrag;
    private final Runnable dragScroll = new Runnable() {
        @Override
        public void run() {
            if (dragId == null) return;
            int edge = (int) (72 * getResources().getDisplayMetrics().density);
            int step = 0;
            if (touchY < edge) step = -Math.max(4, (int) ((edge - touchY) / 3));
            else if (touchY > listView.getHeight() - edge) step = Math.max(4, (int) ((touchY - listView.getHeight() + edge) / 3));
            if (step != 0) {
                listView.scrollListBy(step);
                dragOver(touchY);
            }
            mainHandler.postDelayed(this, 16);
        }
    };

    private void startDrag(int position) {
        dragId = adapter.getItem(position).id;
        dragFrom = position;
        dragTo = position;
        dragMoved = false;
        idsBeforeDrag = new ArrayList<>();
        for (Station s : adapter.stations) idsBeforeDrag.add(s.id);
        adapter.stations = new ArrayList<>(adapter.stations);
        adapter.notifyDataSetChanged();
        mainHandler.post(dragScroll);
    }

    /** While dragging, the list follows the finger instead of scrolling. */
    private boolean onListTouch(MotionEvent event) {
        touchY = event.getY();
        if (dragId == null) return onListSwipe(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                dragOver(event.getY());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                // Let the list end its own press state; it saw the long press, not this ending.
                cancelListTouch(event);
                endDrag(event.getActionMasked() == MotionEvent.ACTION_UP);
                return true;
            default:
                return true;
        }
    }

    // ---- Swiping between tabs ---------------------------------------------------------------

    private float swipeDownX, swipeDownY;
    private boolean swipeTracking, swiping;

    /**
     * A sideways swipe on the list switches tabs: left goes to the next one (My stations →
     * Serbia → Hungary …), right to the previous one. Up and down still scroll the list.
     */
    private boolean onListSwipe(MotionEvent event) {
        float dp = getResources().getDisplayMetrics().density;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swipeDownX = event.getX();
                swipeDownY = event.getY();
                swipeTracking = !searching;
                swiping = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (swiping) return true;
                if (!swipeTracking) return false;
                float dx = Math.abs(event.getX() - swipeDownX);
                float dy = Math.abs(event.getY() - swipeDownY);
                if (dx > 24 * dp && dx > 2 * dy) {
                    // Sideways: a swipe, not a tap, long press or scroll.
                    swiping = true;
                    cancelListTouch(event);
                    return true;
                }
                if (dy > 16 * dp) swipeTracking = false; // Scrolling up or down.
                return false;
            case MotionEvent.ACTION_UP:
                if (!swiping) return false;
                swiping = false;
                float moved = event.getX() - swipeDownX;
                if (Math.abs(moved) > 64 * dp) switchTab(moved < 0 ? 1 : -1);
                return true;
            case MotionEvent.ACTION_CANCEL:
                boolean was = swiping;
                swiping = false;
                return was;
            default:
                return swiping;
        }
    }

    private void cancelListTouch(MotionEvent event) {
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        listView.onTouchEvent(cancel);
        cancel.recycle();
    }

    /** Next (+1) or previous (-1) tab, with a short slide; nothing past the first or last. */
    private void switchTab(int direction) {
        List<String> order = new ArrayList<>();
        order.add(TAB_FAVORITES);
        for (Countries.Country c : countries) order.add(c.code);
        int next = order.indexOf(tab) + direction;
        if (next < 0 || next >= order.size()) return;
        showTab(order.get(next));
        listView.setTranslationX(direction * listView.getWidth() * 0.3f);
        listView.setAlpha(0.3f);
        listView.animate().translationX(0).alpha(1).setDuration(180).start();
    }

    /** Moves the dragged station to the row under the finger. */
    private void dragOver(float y) {
        int target = listView.pointToPosition(listView.getWidth() / 2, (int) y);
        if (target == AdapterView.INVALID_POSITION) {
            if (y < 0) target = listView.getFirstVisiblePosition();
            else if (y > listView.getHeight()) target = listView.getLastVisiblePosition();
            else return;
        }
        int current = adapter.positionOf(dragId);
        if (target == current || current < 0 || target < 0 || target >= adapter.stations.size()) return;
        adapter.stations.add(target, adapter.stations.remove(current));
        dragTo = target;
        dragMoved = true;
        adapter.notifyDataSetChanged();
    }

    private void endDrag(boolean released) {
        mainHandler.removeCallbacks(dragScroll);
        Station dragged = findStation(dragId);
        dragId = null;
        if (dragTo == dragFrom) {
            adapter.notifyDataSetChanged();
            // A long press without moving: the station menu, as in the other lists.
            if (released && !dragMoved && dragged != null) showStationMenu(dragged);
            return;
        }
        List<String> ids = new ArrayList<>();
        for (Station s : adapter.stations) ids.add(s.id);
        store.setFavoriteOrder(ids);
        // Playing from My stations: the steering-wheel order follows at once.
        if (controller != null && idsBeforeDrag.equals(playlistIds())) {
            controller.moveMediaItem(dragFrom, dragTo);
            store.saveLastPlaylist(new ArrayList<>(adapter.stations), controller.getCurrentMediaItemIndex());
        }
        refreshList();
        updateNeighbours();
    }

    private List<String> playlistIds() {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < controller.getMediaItemCount(); i++) ids.add(controller.getMediaItemAt(i).mediaId);
        return ids;
    }

    // ---- Station menu (long press) ----------------------------------------------------------

    private void showStationMenu(Station station) {
        boolean favorite = store.getFavoriteIds().contains(station.id);
        AppDialog menu = new AppDialog(this)
                .station(station)
                .row(favorite ? R.drawable.ic_favorite : R.drawable.ic_favorite_border,
                        getString(favorite ? R.string.menu_unfavorite : R.string.menu_favorite), 0, () -> {
                            store.toggleFavorite(station);
                            refreshList();
                            updateNowPlaying();
                        })
                .row(R.drawable.ic_hide, getString(R.string.menu_hide), false, () -> {
                    // Hidden right away; if it is playing, it keeps playing.
                    store.hide(station);
                    Toast.makeText(this, getString(R.string.hidden_toast, station.name), Toast.LENGTH_LONG).show();
                    refreshList();
                    updateNowPlaying();
                });
        if (Dashboard.MODE_FREQUENCY.equals(Dashboard.mode(this))) {
            String mhz = Dashboard.formatMhz(Dashboard.frequency(this, station.id, station.name));
            menu.row(R.drawable.ic_radio, getString(R.string.menu_dashboard_frequency, mhz), false,
                    () -> editDashboardFrequency(station));
        }
        menu.show();
    }

    /** Sets the FM frequency the instrument cluster shows for a station, or back to automatic. */
    private void editDashboardFrequency(Station station) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setSingleLine(true);
        input.setTextSize(22);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(getColor(R.color.text_secondary));
        input.setHint(R.string.dashboard_frequency_hint);
        if (Dashboard.hasOwnFrequency(this, station.id)) {
            input.setText(Dashboard.formatMhz(Dashboard.frequency(this, station.id, station.name)));
            input.setSelection(input.length());
        }
        int auto = Dashboard.frequencyInName(station.name);
        if (auto == 0) auto = Dashboard.madeUpFrequency(station.id);
        TextView note = new TextView(this);
        note.setText(getString(R.string.dashboard_frequency_auto, Dashboard.formatMhz(auto)));
        note.setTextColor(getColor(R.color.text_secondary));
        note.setTextSize(15);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad / 2, pad, 0);
        content.addView(input);
        content.addView(note);

        AppDialog dialog = new AppDialog(this)
                .title(getString(R.string.dashboard_frequency_title),
                        getString(R.string.dashboard_frequency_subtitle))
                .view(content);
        dialog.secondary(getString(R.string.dashboard_frequency_reset), v -> {
            Dashboard.setFrequency(this, station.id, 0);
            dialog.dismiss();
        });
        Runnable save = () -> {
            int frequency = Dashboard.parseMhz(input.getText().toString());
            if (frequency == 0) {
                input.setError(getString(R.string.dashboard_frequency_invalid));
                return;
            }
            Dashboard.setFrequency(this, station.id, frequency);
            dialog.dismiss();
        };
        dialog.primary(getString(R.string.dashboard_frequency_save), v -> save.run());
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            save.run();
            return true;
        });
        dialog.show();
    }

    // ---- Search -----------------------------------------------------------------------------

    private void setUpSearch() {
        findViewById(R.id.open_search).setOnClickListener(v -> openSearch());
        findViewById(R.id.search_close).setOnClickListener(v -> closeSearch());
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (!searching) return;
                searchQuery = s.toString();
                searchGeneration++;
                onlineResults = Collections.emptyList();
                searchError = null;
                mainHandler.removeCallbacks(onlineSearch);
                searchingOnline = normalize(searchQuery).length() >= 2;
                if (searchingOnline) mainHandler.postDelayed(onlineSearch, SEARCH_DELAY_MS);
                refreshList();
                if (!adapter.isEmpty()) listView.setSelection(0);
            }
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard();
            return true;
        });
    }

    private void openSearch() {
        if (searching) return;
        searching = true;
        searchQuery = "";
        searchInput.setText("");
        tabRow.setVisibility(View.GONE);
        searchRow.setVisibility(View.VISIBLE);
        searchInput.requestFocus();
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        searchInput.post(() -> imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OnBackInvokedCallback callback = this::closeSearch;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            backCallback = callback;
        }
        refreshList();
    }

    private void closeSearch() {
        if (!searching) return;
        searching = false;
        searchGeneration++;
        mainHandler.removeCallbacks(onlineSearch);
        searchingOnline = false;
        onlineResults = Collections.emptyList();
        hideKeyboard();
        searchInput.setText("");
        searchRow.setVisibility(View.GONE);
        tabRow.setVisibility(View.VISIBLE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
        refreshList();
        scrollToPlaying();
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
    }

    private void searchOnline() {
        String query = searchQuery.trim();
        int generation = searchGeneration;
        background.execute(() -> {
            List<Station> result = null;
            String error = null;
            try {
                result = store.searchOnline(query);
            } catch (IOException e) {
                error = e.getMessage();
            }
            List<Station> finalResult = result;
            String finalError = error;
            mainHandler.post(() -> {
                if (isDestroyed() || generation != searchGeneration) return;
                searchingOnline = false;
                if (finalResult != null) onlineResults = finalResult;
                else searchError = String.valueOf(finalError);
                refreshList();
            });
        });
    }

    /** Favorites and saved country lists that match, then the directory's results. */
    private List<Station> searchResults() {
        String query = normalize(searchQuery);
        if (query.isEmpty()) return Collections.emptyList();
        Map<String, Station> found = new LinkedHashMap<>();
        for (Station s : store.getFavorites()) if (normalize(s.name).contains(query)) found.put(s.id, s);
        for (Countries.Country c : countries) {
            List<Station> list = countryLists.get(c.code);
            if (list == null) continue;
            for (Station s : list) if (!found.containsKey(s.id) && normalize(s.name).contains(query)) found.put(s.id, s);
        }
        for (Station s : onlineResults) if (!found.containsKey(s.id)) found.put(s.id, s);
        return new ArrayList<>(found.values());
    }

    /** Lower case without accents, so "radio s" finds "Radio S" and "kossuth" finds "Kossuth". */
    private static String normalize(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return plain.replace('đ', 'd').replace('Đ', 'D').toLowerCase(Locale.ROOT).trim();
    }

    private final class StationAdapter extends BaseAdapter {
        List<Station> stations = Collections.emptyList();
        private Set<String> favoriteIds = Collections.emptySet();
        String playingId;

        void setStations(List<Station> stations, Set<String> favoriteIds) {
            this.stations = stations;
            this.favoriteIds = favoriteIds;
            notifyDataSetChanged();
        }

        /** Returns true if the playing station changed. */
        boolean setPlayingId(String id) {
            if (TextUtils.equals(id, playingId)) return false;
            playingId = id;
            notifyDataSetChanged();
            return true;
        }

        int positionOf(String id) {
            if (id == null) return -1;
            for (int i = 0; i < stations.size(); i++) if (stations.get(i).id.equals(id)) return i;
            return -1;
        }

        @Override public int getCount() { return stations.size(); }
        @Override public Station getItem(int position) { return stations.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View view = convertView != null ? convertView
                    : LayoutInflater.from(parent.getContext()).inflate(R.layout.item_station, parent, false);
            Station station = getItem(position);
            TextView name = view.findViewById(R.id.station_name);
            TextView details = view.findViewById(R.id.station_details);
            ImageButton star = view.findViewById(R.id.star);
            ImageView logo = view.findViewById(R.id.station_logo);
            if (convertView == null) logo.setClipToOutline(true);
            StationArt.load(logo, station);

            name.setText(station.name);
            boolean isPlaying = station.id.equals(playingId);
            name.setTextColor(isPlaying ? colors.accent : Color.WHITE);
            boolean dragging = station.id.equals(dragId);
            view.setBackgroundResource(dragging ? R.drawable.bg_row_dragging
                    : isPlaying ? R.drawable.bg_row_selected : 0);
            if (dragging || isPlaying) colors.applyTo(view);
            String info = station.details();
            if (searching && !station.country.isEmpty()) {
                // Search mixes countries: say where each station is from.
                Countries.Country country = Countries.find(station.country);
                String where = country != null ? country.name : station.country;
                info = info.isEmpty() ? where : where + " · " + info;
            }
            details.setText(info);
            details.setVisibility(info.isEmpty() ? View.GONE : View.VISIBLE);

            // Stars only in Favorites: they show what is marked, and tapping one removes the station
            // from the list right away (playback is not affected). Stations are favorited from the
            // now-playing star.
            boolean showStar = !searching && TAB_FAVORITES.equals(tab);
            star.setVisibility(showStar ? View.VISIBLE : View.GONE);
            if (showStar) {
                boolean favorite = favoriteIds.contains(station.id);
                star.setImageResource(favorite ? R.drawable.ic_favorite : R.drawable.ic_favorite_border);
                star.setContentDescription(getString(favorite ? R.string.unfavorite : R.string.favorite));
                star.setOnClickListener(v -> {
                    store.toggleFavorite(station);
                    refreshList();
                    updateNowPlaying();
                });
            }
            return view;
        }
    }
}
