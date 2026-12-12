package io.github.edvinn8.gmstoggle;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Handles a widget tap: switches Google Play services as root, off the main thread. Not exported. */
public class ToggleReceiver extends BroadcastReceiver {
    static final String ACTION_TOGGLE = "io.github.edvinn8.gmstoggle.TOGGLE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION_TOGGLE.equals(intent.getAction())) return;
        Context app = context.getApplicationContext();
        boolean turnOn = Gms.state(app) != Gms.State.ON;
        PendingResult pending = goAsync();
        boolean started = Gms.set(app, turnOn, (state, error) -> {
            ToggleWidget.updateAll(app);
            if (error != null) Toast.makeText(app, error, Toast.LENGTH_LONG).show();
            pending.finish();
        });
        if (!started) {
            Toast.makeText(app, R.string.error_busy, Toast.LENGTH_SHORT).show();
            pending.finish();
            return;
        }
        ToggleWidget.updateAll(app); // Shows "…" while switching.
    }
}
