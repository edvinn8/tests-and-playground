package io.github.edvinn8.carradio;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;

import java.util.Locale;

/** Station logos: the directory's favicon when it loads, otherwise a colored initials tile. */
public final class StationArt {
    private static final int[] TILE_COLORS = {
            0xFF3949AB, 0xFF00897B, 0xFFD81B60, 0xFF8E24AA, 0xFF43A047,
            0xFFF4511E, 0xFF1E88E5, 0xFF6D4C41, 0xFF5E35B1, 0xFFC0CA33,
    };

    private StationArt() {}

    /** Loads the station's logo into the view, with the initials tile as placeholder and fallback. */
    public static void load(ImageView view, Station station) {
        Drawable tile = new InitialsTile(station.name);
        if (station.favicon.isEmpty()) {
            Glide.with(view).clear(view);
            view.setImageDrawable(tile);
            return;
        }
        Glide.with(view)
                .load(station.favicon)
                .placeholder(tile)
                .error(tile)
                .fitCenter()
                .into(view);
    }

    public static void clear(ImageView view) {
        Glide.with(view).clear(view);
        view.setImageDrawable(null);
    }

    /** "Radio S1" -> "S1", "Naxi Radio" -> "NR", "TDI Radio" -> "TD". */
    static String initials(String name) {
        StringBuilder words = new StringBuilder();
        for (String word : name.trim().split("[\\s\\-_.|]+")) {
            String w = word.toLowerCase(Locale.ROOT);
            if (w.isEmpty() || w.equals("radio") || w.equals("fm") || w.equals("the")) continue;
            words.append(word).append(' ');
        }
        String[] parts = words.toString().trim().split(" ");
        if (parts.length == 0 || parts[0].isEmpty()) parts = new String[] {name.trim()};
        String result;
        if (parts.length >= 2) {
            result = firstChar(parts[0]) + firstChar(parts[1]);
        } else {
            String w = parts[0];
            result = w.length() <= 2 ? w : w.substring(0, 2);
        }
        return result.toUpperCase(Locale.ROOT).trim();
    }

    private static String firstChar(String s) {
        return s.isEmpty() ? "" : s.substring(0, s.offsetByCodePoints(0, 1));
    }

    private static final class InitialsTile extends Drawable {
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String label;
        private final Rect bounds = new Rect();

        InitialsTile(String name) {
            label = initials(name == null ? "?" : name);
            background.setColor(TILE_COLORS[Math.abs((name == null ? "" : name).hashCode()) % TILE_COLORS.length]);
            text.setColor(0xFFFFFFFF);
            text.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            text.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            canvas.drawRect(b, background);
            text.setTextSize(b.height() * 0.4f);
            text.getTextBounds(label, 0, label.length(), bounds);
            canvas.drawText(label, b.exactCenterX(), b.exactCenterY() - bounds.exactCenterY(), text);
        }

        @Override public void setAlpha(int alpha) { background.setAlpha(alpha); text.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { background.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
