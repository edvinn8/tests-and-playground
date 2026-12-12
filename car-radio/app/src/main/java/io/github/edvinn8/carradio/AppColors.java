package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableContainer;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.ScaleDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/**
 * The user's background and accent colours, and everything derived from them.
 *
 * Layouts and drawables keep using the colour resources in colors.xml; those values are only
 * "keys". When a screen opens, {@link #apply(Activity)} walks its views and swaps every key colour
 * for the matching palette colour, so no layout needs to know about theming.
 */
final class AppColors {
    /** Defaults: the dashboard's page background and its cyan accent. */
    static final int DEFAULT_BACKGROUND = 0xFF0A0E1A;
    static final int DEFAULT_ACCENT = 0xFF22D3EE;

    private static final String PREFS = "colors";
    private static int version; // bumps on every change, so open screens know to redraw

    final int background;
    final int surface;
    final int tabSelected;
    final int accent;
    final int accentBg;
    final int onAccent;
    final int nightBackground;
    final int nightZone;
    final int nightDivider;
    final int nightButton;
    final int nightAccent;
    final int appliedVersion;

    private final Map<Integer, Integer> map = new HashMap<>();

    private AppColors(Context context, int background, int accent) {
        this.background = background;
        this.accent = accent;
        surface = adjust(background, 0.05f, 0.12f);
        tabSelected = adjust(background, 0.05f, 0.22f);
        accentBg = mix(background, accent, 0.18f);
        onAccent = luminance(accent) > 0.4 ? 0xFF0A0E1A : Color.WHITE;
        nightBackground = shade(background, 0.3f);
        nightZone = shade(background, 0.55f);
        nightDivider = shade(surface, 0.7f);
        nightButton = shade(surface, 0.55f);
        nightAccent = shade(accent, 0.8f);
        appliedVersion = version;

        put(context, R.color.background, background);
        put(context, R.color.surface, surface);
        put(context, R.color.tab_selected, tabSelected);
        put(context, R.color.accent, accent);
        put(context, R.color.accent_bg, accentBg);
        put(context, R.color.night_background, nightBackground);
        put(context, R.color.night_zone, nightZone);
        put(context, R.color.night_divider, nightDivider);
        put(context, R.color.night_button, nightButton);
        put(context, R.color.night_accent, nightAccent);
    }

    private void put(Context context, int res, int value) {
        map.put(context.getColor(res), value);
    }

    static AppColors get(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new AppColors(context, prefs.getInt("background", DEFAULT_BACKGROUND),
                prefs.getInt("accent", DEFAULT_ACCENT));
    }

    static void setBackground(Context context, int color) { save(context, "background", color); }
    static void setAccent(Context context, int color) { save(context, "accent", color); }

    static void reset(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        version++;
    }

    private static void save(Context context, String key, int color) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(key, color | 0xFF000000).apply();
        version++;
    }

    /** True if the colours changed since this palette was read: the screen should recreate itself. */
    boolean isStale() { return appliedVersion != version; }

    /** Recolours a whole screen, plus its window and system bars. */
    void apply(Activity activity) {
        activity.getWindow().setBackgroundDrawable(new ColorDrawable(background));
        setBars(activity, false);
        applyTo(activity.getWindow().getDecorView());
    }

    void setBars(Activity activity, boolean night) {
        int bars = night ? nightBackground : background;
        activity.getWindow().setStatusBarColor(bars);
        activity.getWindow().setNavigationBarColor(bars);
    }

    /** Recolours a view tree. Safe to call again: views already recoloured are left alone. */
    void applyTo(View view) {
        Drawable background = view.getBackground();
        if (background != null) {
            recolor(background.mutate());
            view.invalidate();
        }
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            Integer color = map.get(text.getCurrentTextColor());
            if (color != null) text.setTextColor(color);
            text.setCompoundDrawableTintList(mapList(text.getCompoundDrawableTintList()));
            for (Drawable d : text.getCompoundDrawablesRelative()) if (d != null) recolor(d.mutate());
        }
        if (view instanceof ImageView) {
            ImageView image = (ImageView) view;
            ColorStateList tint = image.getImageTintList();
            if (tint != null) image.setImageTintList(mapList(tint));
        }
        if (view instanceof CompoundButton) {
            CompoundButton button = (CompoundButton) view;
            if (button.getButtonTintList() != null) button.setButtonTintList(mapList(button.getButtonTintList()));
        }
        if (view instanceof ProgressBar) {
            ProgressBar bar = (ProgressBar) view;
            if (bar.getProgressTintList() != null) bar.setProgressTintList(mapList(bar.getProgressTintList()));
            if (bar.getProgressDrawable() != null) recolor(bar.getProgressDrawable().mutate());
            if (view instanceof SeekBar && ((SeekBar) view).getThumb() != null) {
                recolor(((SeekBar) view).getThumb().mutate());
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) applyTo(group.getChildAt(i));
        }
    }

    /** Recolours a drawable in place (call on a mutated drawable). */
    void recolor(Drawable d) {
        if (d instanceof ColorDrawable) {
            ColorDrawable c = (ColorDrawable) d;
            Integer color = map.get(c.getColor());
            if (color != null) c.setColor(color);
        } else if (d instanceof GradientDrawable) {
            // Reading a shape's colour needs Android 7; on Android 6 shapes keep their defaults.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                ColorStateList fill = ((GradientDrawable) d).getColor();
                if (fill != null) {
                    Integer color = map.get(fill.getDefaultColor());
                    if (color != null) ((GradientDrawable) d).setColor(color);
                }
            }
        } else if (d instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) d;
            for (int i = 0; i < layers.getNumberOfLayers(); i++) recolor(layers.getDrawable(i));
        } else if (d instanceof DrawableContainer) {
            Drawable.ConstantState state = d.getConstantState();
            if (state instanceof DrawableContainer.DrawableContainerState) {
                for (Drawable child : ((DrawableContainer.DrawableContainerState) state).getChildren()) {
                    if (child != null) recolor(child);
                }
            }
        } else if (d instanceof ScaleDrawable) {
            Drawable inner = ((ScaleDrawable) d).getDrawable();
            if (inner != null) recolor(inner);
        } else if (d instanceof InsetDrawable) {
            Drawable inner = ((InsetDrawable) d).getDrawable();
            if (inner != null) recolor(inner);
        }
    }

    private ColorStateList mapList(ColorStateList list) {
        if (list == null) return null;
        Integer color = map.get(list.getDefaultColor());
        return color == null ? list : ColorStateList.valueOf(color);
    }

    // ---- colour maths -----------------------------------------------------------------------

    /** Raises saturation and brightness (HSV), keeping the hue: panels a shade lighter than the background. */
    static int adjust(int color, float addSaturation, float addValue) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        if (hsv[1] > 0.02f) hsv[1] = Math.min(1f, hsv[1] + addSaturation);
        hsv[2] = Math.min(1f, hsv[2] + addValue);
        return Color.HSVToColor(hsv);
    }

    static int shade(int color, float factor) {
        return Color.rgb(Math.round(Color.red(color) * factor), Math.round(Color.green(color) * factor),
                Math.round(Color.blue(color) * factor));
    }

    static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static double luminance(int color) {
        return (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0;
    }
}
