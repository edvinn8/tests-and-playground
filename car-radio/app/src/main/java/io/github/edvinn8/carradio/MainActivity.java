package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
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
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The screen: two station lists (My stations / Serbia) and a now-playing bar. */
public class MainActivity extends Activity {
    private enum Tab { FAVORITES, BROWSE }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Executor mainExecutor = mainHandler::post;
    private final ExecutorService background = Executors.newSingleThreadExecutor();

    private StationStore store;
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController controller;

    private Tab tab = Tab.FAVORITES;
    private List<Station> browseList = new ArrayList<>();
    private boolean loadingBrowse;
    private String lastButton;
    private String nowLogoId;
    /** Shows the latest button the car sent in the status line. */
    private final ButtonLog.Listener buttonListener = entry -> {
        boolean fromUs = entry.text.contains("from this app") || entry.text.contains("from system media controls");
        if (ButtonLog.SRC_SESSION.equals(entry.source) || fromUs) return;
        lastButton = entry.source + ": " + entry.text;
        updateNowPlaying();
    };

    private Button tabFavorites, tabBrowse;
    private View refresh;
    private ImageView nowLogo;
    private ListView listView;
    private TextView emptyView, stationView, songView, statusView;
    private ProgressBar progress;
    private ImageButton playStop;
    private StationAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        store = new StationStore(this);

        tabFavorites = findViewById(R.id.tab_favorites);
        tabBrowse = findViewById(R.id.tab_browse);
        refresh = findViewById(R.id.refresh);
        listView = findViewById(R.id.list);
        emptyView = findViewById(R.id.empty);
        progress = findViewById(R.id.progress);
        stationView = findViewById(R.id.now_station);
        songView = findViewById(R.id.now_song);
        statusView = findViewById(R.id.now_status);
        playStop = findViewById(R.id.play_stop);
        nowLogo = findViewById(R.id.now_logo);
        nowLogo.setClipToOutline(true);

        adapter = new StationAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> play(adapter.stations, position));

        tabFavorites.setOnClickListener(v -> showTab(Tab.FAVORITES));
        tabBrowse.setOnClickListener(v -> showTab(Tab.BROWSE));
        refresh.setOnClickListener(v -> loadBrowseList());
        findViewById(R.id.prev).setOnClickListener(v -> {
            if (controller != null && controller.getMediaItemCount() > 0) controller.seekToPreviousMediaItem();
        });
        findViewById(R.id.next).setOnClickListener(v -> {
            if (controller != null && controller.getMediaItemCount() > 0) controller.seekToNextMediaItem();
        });
        playStop.setOnClickListener(v -> togglePlayStop());
        findViewById(R.id.open_debug).setOnClickListener(
                v -> startActivity(new Intent(this, DebugActivity.class)));

        browseList = store.getCachedBrowseList();
        showTab(store.getFavorites().isEmpty() ? Tab.BROWSE : Tab.FAVORITES);
        updateNowPlaying();
    }

    @Override
    protected void onStart() {
        super.onStart();
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, token).buildAsync();
        ButtonLog.addListener(buttonListener);
        controllerFuture.addListener(() -> {
            try {
                controller = controllerFuture.get();
            } catch (ExecutionException | InterruptedException e) {
                statusView.setText(getString(R.string.status_error, String.valueOf(e.getMessage())));
                return;
            }
            controller.addListener(new Player.Listener() {
                @Override
                public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
                    updateNowPlaying();
                }
            });
            updateNowPlaying();
        }, mainExecutor);
    }

    @Override
    protected void onStop() {
        ButtonLog.removeListener(buttonListener);
        MediaController.releaseFuture(controllerFuture);
        controller = null;
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        background.shutdownNow();
        super.onDestroy();
    }

    /** Logs every key the car delivers to this screen; nothing is consumed here. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        ButtonLog.add(ButtonLog.SRC_KEY, "main screen: " + ButtonLog.describe(event));
        return super.dispatchKeyEvent(event);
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

    private void updateNowPlaying() {
        MediaItem item = controller == null ? null : controller.getCurrentMediaItem();
        String station = item == null ? null : String.valueOf(item.mediaMetadata.title);
        stationView.setText(item == null ? getString(R.string.nothing_playing) : station);
        updateNowLogo(item);

        // While playing, the stream's own metadata (ICY) usually carries "Artist - Song".
        String song = null;
        if (controller != null) {
            MediaMetadata meta = controller.getMediaMetadata();
            CharSequence title = meta.title;
            if (title != null && !TextUtils.equals(title, station)) {
                song = meta.artist != null ? meta.artist + " - " + title : title.toString();
            }
        }
        songView.setText(song == null ? "" : song);
        songView.setVisibility(song == null ? View.GONE : View.VISIBLE);

        String status;
        boolean playing = controller != null && controller.getPlayWhenReady();
        PlaybackException error = controller == null ? null : controller.getPlayerError();
        if (controller == null) {
            status = getString(R.string.status_connecting_service);
        } else if (error != null) {
            status = playing
                    ? getString(R.string.status_retrying, error.getErrorCodeName())
                    : getString(R.string.status_error, error.getErrorCodeName());
        } else if (!playing || controller.getPlaybackState() == Player.STATE_IDLE) {
            status = getString(R.string.status_stopped);
        } else if (controller.getPlaybackState() == Player.STATE_BUFFERING) {
            status = getString(R.string.status_buffering);
        } else {
            status = getString(R.string.status_live);
            Bundle extras = item == null ? null : item.mediaMetadata.extras;
            String details = extras == null ? null : extras.getString("details");
            if (!TextUtils.isEmpty(details)) status += " · " + details;
        }
        if (lastButton != null) status += "   ·   " + getString(R.string.last_button, lastButton);
        statusView.setText(status);

        playStop.setImageResource(playing ? R.drawable.ic_stop : R.drawable.ic_play);
        playStop.setContentDescription(getString(playing ? R.string.stop : R.string.play));
        adapter.setPlayingId(item == null ? null : item.mediaId);
    }

    private void updateNowLogo(MediaItem item) {
        String id = item == null ? null : item.mediaId;
        if (TextUtils.equals(id, nowLogoId)) return;
        nowLogoId = id;
        if (item == null) {
            StationArt.clear(nowLogo);
            nowLogo.setImageResource(R.drawable.ic_launcher_foreground);
            return;
        }
        android.net.Uri art = item.mediaMetadata.artworkUri;
        Bundle extras = item.mediaMetadata.extras;
        String homepage = extras == null ? "" : extras.getString(Station.EXTRA_HOMEPAGE, "");
        StationArt.load(nowLogo, new Station(item.mediaId, String.valueOf(item.mediaMetadata.title),
                "", art == null ? "" : art.toString(), "", 0, false, homepage));
    }

    // ---- Lists -------------------------------------------------------------------------------

    private void showTab(Tab newTab) {
        tab = newTab;
        tabFavorites.setSelected(tab == Tab.FAVORITES);
        tabBrowse.setSelected(tab == Tab.BROWSE);
        refresh.setVisibility(tab == Tab.BROWSE ? View.VISIBLE : View.GONE);
        if (tab == Tab.BROWSE && browseList.isEmpty() && !loadingBrowse) {
            loadBrowseList();
        }
        refreshList();
    }

    private void refreshList() {
        List<Station> stations = tab == Tab.FAVORITES ? store.getFavorites() : browseList;
        adapter.setStations(stations, store.getFavoriteIds());
        boolean loading = tab == Tab.BROWSE && loadingBrowse;
        progress.setVisibility(loading && stations.isEmpty() ? View.VISIBLE : View.GONE);
        if (stations.isEmpty() && !loading) {
            emptyView.setText(tab == Tab.FAVORITES ? R.string.empty_favorites : R.string.empty_browse);
            emptyView.setVisibility(View.VISIBLE);
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    private void loadBrowseList() {
        if (loadingBrowse) return;
        loadingBrowse = true;
        refresh.setEnabled(false);
        refreshList();
        background.execute(() -> {
            List<Station> result = null;
            String error = null;
            try {
                result = store.fetchBrowseList();
            } catch (IOException e) {
                error = e.getMessage();
            }
            List<Station> finalResult = result;
            String finalError = error;
            mainHandler.post(() -> {
                if (isDestroyed()) return;
                loadingBrowse = false;
                refresh.setEnabled(true);
                if (finalResult != null) {
                    browseList = finalResult;
                    store.updateFavoritesFrom(finalResult);
                } else if (browseList.isEmpty()) {
                    emptyView.setText(getString(R.string.load_failed, finalError));
                }
                refreshList();
                if (finalResult == null && browseList.isEmpty()) {
                    emptyView.setText(getString(R.string.load_failed, finalError));
                    emptyView.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private final class StationAdapter extends BaseAdapter {
        List<Station> stations = Collections.emptyList();
        private Set<String> favoriteIds = Collections.emptySet();
        private String playingId;

        void setStations(List<Station> stations, Set<String> favoriteIds) {
            this.stations = stations;
            this.favoriteIds = favoriteIds;
            notifyDataSetChanged();
        }

        void setPlayingId(String id) {
            if (!TextUtils.equals(id, playingId)) {
                playingId = id;
                notifyDataSetChanged();
            }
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
            name.setTextColor(isPlaying ? getColor(R.color.accent) : Color.WHITE);
            details.setText(station.details());
            details.setVisibility(station.details().isEmpty() ? View.GONE : View.VISIBLE);

            boolean favorite = favoriteIds.contains(station.id);
            star.setImageResource(favorite ? R.drawable.ic_star : R.drawable.ic_star_border);
            star.setContentDescription(getString(favorite ? R.string.unfavorite : R.string.favorite));
            star.setOnClickListener(v -> {
                store.toggleFavorite(station);
                refreshList();
            });
            return view;
        }
    }
}
