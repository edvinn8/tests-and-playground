package io.github.edvinn8.gmstoggle;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * A 2x1 home-screen widget that shows whether Google Play services is on and switches it on tap.
 * The tap goes to {@link ToggleReceiver}, which is not exported, so no other app can trigger it.
 */
public class ToggleWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        manager.updateAppWidget(ids, views(context));
    }

    /** Redraws every placed widget with the current state. */
    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ToggleWidget.class));
        if (ids.length > 0) manager.updateAppWidget(ids, views(context));
    }

    private static RemoteViews views(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_toggle);
        Gms.State state = Gms.state(context);
        int text, color;
        if (Gms.isBusy()) {
            text = R.string.widget_busy;
            color = R.color.text_secondary;
        } else if (state == Gms.State.ON) {
            text = R.string.state_on;
            color = R.color.on;
        } else if (state == Gms.State.OFF) {
            text = R.string.state_off;
            color = R.color.off;
        } else {
            text = state == Gms.State.MIXED ? R.string.widget_mixed : R.string.widget_missing;
            color = R.color.text_secondary;
        }
        int argb = context.getColor(color);
        views.setTextViewText(R.id.widget_state, context.getString(text));
        views.setTextColor(R.id.widget_state, argb);
        views.setInt(R.id.widget_icon, "setColorFilter", argb);

        Intent tap = new Intent(context, ToggleReceiver.class).setAction(ToggleReceiver.ACTION_TOGGLE);
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getBroadcast(context, 0, tap,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return views;
    }
}
