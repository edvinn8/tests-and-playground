package io.github.edvinn8.carradio;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.KeyEvent;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays the radio in the background and exposes a MediaSession. The MediaSession is what
 * receives steering-wheel and other media-button presses (play/pause, next, previous) and
 * what shows the media notification.
 */
@OptIn(markerClass = UnstableApi.class)
public class PlaybackService extends MediaSessionService {
    private static final String TAG = "PlaybackService";

    /**
     * Broadcasts some head units send for steering-wheel keys instead of (or as well as)
     * normal media buttons. Best-effort list; anything received is logged with all extras.
     */
    private static final String[] VENDOR_KEY_ACTIONS = {
            Intent.ACTION_MEDIA_BUTTON,
            "com.android.music.musicservicecommand",
            "com.android.music.musicservicecommand.togglepause",
            "com.android.music.musicservicecommand.pause",
            "com.android.music.musicservicecommand.next",
            "com.android.music.musicservicecommand.previous",
            "com.microntek.irkeyDown",
            "com.microntek.irkeyUp",
            "com.nwd.action.ACTION_KEY_VALUE",
    };

    private static final int MAX_RETRIES = 30;
    private static final long RETRY_DELAY_MS = 3_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer exoPlayer;
    private MediaSession session;
    private StationStore store;
    private int retries;
    private CarStart.Watcher carWatcher;
    private Dashboard dashboard;
    private final BroadcastReceiver vendorKeyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            ButtonLog.add(ButtonLog.SRC_BROADCAST,
                    intent.getAction() + " " + ButtonLog.describe(intent.getExtras()));
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        store = new StationStore(this);

        // Streams often redirect from http to https or back; allow it.
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("CarRadio/0.1")
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10_000)
                .setReadTimeoutMs(15_000);

        exoPlayer = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                // handleAudioFocus = true: duck or pause for navigation prompts and phone calls.
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .build(), true)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build();
        // Next/previous on the last/first station wraps around.
        exoPlayer.setRepeatMode(Player.REPEAT_MODE_ALL);
        exoPlayer.addListener(new ReconnectListener());

        Intent openApp = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openAppPending = PendingIntent.getActivity(
                this, 0, openApp, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        session = new MediaSession.Builder(this, new LiveRadioPlayer(exoPlayer))
                .setCallback(new SessionCallback())
                .setSessionActivity(openAppPending)
                .build();

        IntentFilter vendorFilter = new IntentFilter();
        for (String action : VENDOR_KEY_ACTIONS) vendorFilter.addAction(action);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(vendorKeyReceiver, vendorFilter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(vendorKeyReceiver, vendorFilter);
        }
        carWatcher = new CarStart.Watcher(this);
        carWatcher.start();
        dashboard = new Dashboard(this, exoPlayer);
        dashboard.start();
    }

    @Override
    public MediaSession onGetSession(@NonNull MediaSession.ControllerInfo controllerInfo) {
        return session;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Swiping the app away while stopped ends the service; while playing it keeps going.
        if (!isPlaybackOngoing()) {
            pauseAllPlayersAndStopSelf();
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(vendorKeyReceiver);
        carWatcher.stop();
        dashboard.stop();
        if (session != null) {
            session.getPlayer().release();
            session.release();
            session = null;
        }
        super.onDestroy();
    }

    /**
     * Radio is live: "pause" stops the stream instead of buffering stale audio, and the next
     * "play" reconnects and starts from what is on air now. It also saves mobile data.
     */
    private static final class LiveRadioPlayer extends ForwardingPlayer {
        LiveRadioPlayer(Player player) {
            super(player);
        }

        @Override
        public void pause() {
            super.pause();
            super.stop();
        }

        @Override
        public void setPlayWhenReady(boolean playWhenReady) {
            super.setPlayWhenReady(playWhenReady);
            if (!playWhenReady) super.stop();
        }
    }

    /** Reconnects after network drops (tunnels, weak hotspot signal) and remembers the station. */
    private final class ReconnectListener implements Player.Listener {
        @Override
        public void onPlayerError(@NonNull PlaybackException error) {
            Log.w(TAG, "Playback error, retry " + retries, error);
            if (retries >= MAX_RETRIES || !exoPlayer.getPlayWhenReady()) return;
            retries++;
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(() -> {
                if (exoPlayer.getPlayerError() != null && exoPlayer.getPlayWhenReady()) {
                    exoPlayer.prepare();
                }
            }, RETRY_DELAY_MS);
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_READY) retries = 0;
        }

        @Override
        public void onMediaItemTransition(MediaItem mediaItem, int reason) {
            retries = 0;
            handler.removeCallbacksAndMessages(null);
            store.saveLastIndex(exoPlayer.getCurrentMediaItemIndex());
        }
    }

    private final class SessionCallback implements MediaSession.Callback {
        @NonNull
        @Override
        public ListenableFuture<List<MediaItem>> onAddMediaItems(
                @NonNull MediaSession mediaSession,
                @NonNull MediaSession.ControllerInfo controller,
                @NonNull List<MediaItem> mediaItems) {
            List<MediaItem> playable = new ArrayList<>(mediaItems.size());
            for (MediaItem item : mediaItems) playable.add(Station.restorePlayable(item));
            return Futures.immediateFuture(playable);
        }

        /** Lets "play" on the steering wheel start the last station even after a restart. */
        @NonNull
        @Override
        public ListenableFuture<MediaSession.MediaItemsWithStartPosition> onPlaybackResumption(
                @NonNull MediaSession mediaSession, @NonNull MediaSession.ControllerInfo controller) {
            List<Station> stations = store.getLastPlaylist();
            if (stations.isEmpty()) {
                return Futures.immediateFailedFuture(new UnsupportedOperationException("Nothing played yet"));
            }
            List<MediaItem> items = new ArrayList<>(stations.size());
            for (Station s : stations) items.add(s.toMediaItem());
            int index = Math.max(0, Math.min(store.getLastIndex(), items.size() - 1));
            return Futures.immediateFuture(
                    new MediaSession.MediaItemsWithStartPosition(items, index, C.TIME_UNSET));
        }

        @Override
        public boolean onMediaButtonEvent(
                @NonNull MediaSession mediaSession,
                @NonNull MediaSession.ControllerInfo controllerInfo,
                @NonNull Intent intent) {
            KeyEvent event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
            ButtonLog.add(ButtonLog.SRC_MEDIA_BUTTON, "from " + who(mediaSession, controllerInfo) + ": "
                    + (event != null ? ButtonLog.describe(event) : ButtonLog.describe(intent.getExtras())));
            return false; // Let Media3 handle it as usual.
        }

        /** Every transport command (play, next, ...) from any controller: car system, notification, us. */
        @SuppressWarnings("deprecation")
        @Override
        public int onPlayerCommandRequest(
                @NonNull MediaSession mediaSession,
                @NonNull MediaSession.ControllerInfo controller,
                int playerCommand) {
            ButtonLog.add(ButtonLog.SRC_COMMAND,
                    ButtonLog.commandName(playerCommand) + " from " + who(mediaSession, controller));
            return MediaSession.Callback.super.onPlayerCommandRequest(mediaSession, controller, playerCommand);
        }

        @NonNull
        @Override
        public MediaSession.ConnectionResult onConnect(
                @NonNull MediaSession mediaSession, @NonNull MediaSession.ControllerInfo controller) {
            ButtonLog.add(ButtonLog.SRC_SESSION, "connected: " + who(mediaSession, controller));
            return MediaSession.Callback.super.onConnect(mediaSession, controller);
        }

        @Override
        public void onDisconnected(
                @NonNull MediaSession mediaSession, @NonNull MediaSession.ControllerInfo controller) {
            ButtonLog.add(ButtonLog.SRC_SESSION, "disconnected: " + who(mediaSession, controller));
        }

        /** A readable name for whoever sent a command. */
        private String who(MediaSession mediaSession, MediaSession.ControllerInfo controller) {
            // Media3 routes media buttons through its notification controller, so commands
            // from Bluetooth / steering-wheel keys show up under this name too.
            if (mediaSession.isMediaNotificationController(controller)) {
                return "system media controls (notification / media buttons)";
            }
            String pkg = controller.getPackageName();
            String label = getPackageName().equals(pkg) ? "this app" : pkg;
            if (mediaSession.isAutomotiveController(controller)) label += " [automotive]";
            if (mediaSession.isAutoCompanionController(controller)) label += " [Android Auto]";
            return label + " (uid " + controller.getUid() + ")";
        }
    }
}
