package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * The volume overlay: a large slider over Android's media volume (STREAM_MUSIC), with -/+
 * buttons for single steps and a mute toggle. It hides itself after a few seconds without
 * use, and follows volume changes made elsewhere (steering wheel, hardware keys).
 */
final class VolumePanel {
    private static final long AUTO_HIDE_MS = 3_000;
    /** Hidden but long-standing system broadcast sent on every volume change. */
    private static final String VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";

    private final Activity activity;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final View overlay;
    private final SeekBar slider;
    private final TextView value;
    private final ImageButton mute;
    private int volumeBeforeMute = -1;
    private boolean receiverRegistered;

    private final Runnable hide = this::hide;
    private final BroadcastReceiver volumeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            sync();
        }
    };

    VolumePanel(Activity activity) {
        this.activity = activity;
        this.audio = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
        overlay = activity.findViewById(R.id.volume_overlay);
        slider = activity.findViewById(R.id.volume_slider);
        value = activity.findViewById(R.id.volume_value);
        mute = activity.findViewById(R.id.volume_mute);

        overlay.setOnClickListener(v -> hide()); // Tap outside the card closes it.
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        slider.setMax(max);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) setVolume(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                handler.removeCallbacks(hide);
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                scheduleHide();
            }
        });
        activity.findViewById(R.id.volume_down).setOnClickListener(v -> step(-1));
        activity.findViewById(R.id.volume_up).setOnClickListener(v -> step(1));
        mute.setOnClickListener(v -> toggleMute());

        boolean fixed = audio.isVolumeFixed();
        activity.findViewById(R.id.volume_note).setVisibility(fixed ? View.VISIBLE : View.GONE);
        slider.setEnabled(!fixed);
    }

    boolean isShowing() {
        return overlay.getVisibility() == View.VISIBLE;
    }

    void show() {
        sync();
        overlay.setVisibility(View.VISIBLE);
        if (!receiverRegistered) {
            IntentFilter filter = new IntentFilter(VOLUME_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) {
                activity.registerReceiver(volumeReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                activity.registerReceiver(volumeReceiver, filter);
            }
            receiverRegistered = true;
        }
        scheduleHide();
    }

    void hide() {
        handler.removeCallbacks(hide);
        overlay.setVisibility(View.GONE);
        if (receiverRegistered) {
            activity.unregisterReceiver(volumeReceiver);
            receiverRegistered = false;
        }
    }

    /** Hardware volume keys while the panel is open: keep it open and in step. */
    void onHardwareVolumeKey() {
        if (!isShowing()) return;
        handler.post(this::sync);
        scheduleHide();
    }

    private void step(int delta) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        setVolume(Math.max(0, Math.min(max, current + delta)));
        scheduleHide();
    }

    private void toggleMute() {
        int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (current > 0) {
            volumeBeforeMute = current;
            setVolume(0);
        } else {
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            setVolume(volumeBeforeMute > 0 ? volumeBeforeMute : Math.max(1, max / 3));
        }
        scheduleHide();
    }

    private void setVolume(int volume) {
        try {
            // Flag 0: no system volume popup on top of ours.
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, volume, 0);
        } catch (SecurityException e) {
            // Do Not Disturb can refuse changes; show what the system kept.
        }
        sync();
    }

    private void sync() {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        slider.setMax(max);
        slider.setProgress(current);
        value.setText(activity.getString(R.string.volume_value, current, max));
        boolean muted = current == 0;
        mute.setImageResource(muted ? R.drawable.ic_volume_off : R.drawable.ic_volume);
        mute.setContentDescription(activity.getString(muted ? R.string.volume_unmute : R.string.volume_mute));
    }

    private void scheduleHide() {
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, AUTO_HIDE_MS);
    }
}
