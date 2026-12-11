package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.Context;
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
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

import java.util.Locale;

/** Station logos: the directory's favicon when it loads, otherwise a colored initials tile. */
public final class StationArt {
    private static final int[] TILE_COLORS = {
            0xFF3949AB, 0xFF00897B, 0xFFD81B60, 0xFF8E24AA, 0xFF43A047,
            0xFFF4511E, 0xFF1E88E5, 0xFF6D4C41, 0xFF5E35B1, 0xFFC0CA33,
    };

    private StationArt() {}

    /**
     * Loads the station's logo into the view. Order: the directory's logo, then the logo on
     * the station's own website (see {@link LogoFinder}), then the initials tile, which is
     * also shown while loading.
     */
    public static void load(ImageView view, Station station) {
        Drawable tile = new InitialsTile(station.name);
        view.setTag(R.id.logo_station, station.id);
        Context context = view.getContext();
        String siteLogo = LogoFinder.cached(context, station.id);

        if (!station.favicon.isEmpty()) {
            RequestBuilder<Drawable> request = Glide.with(view).load(station.favicon).placeholder(tile).fitCenter();
            if (siteLogo == null) {
                // Website not checked yet: check it only if the directory logo fails.
                request = request.error(tile).listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(GlideException e, Object model,
                                                @NonNull Target<Drawable> target, boolean isFirstResource) {
                        view.post(() -> fallBackToWebsite(view, station, tile));
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model,
                                                   Target<Drawable> target, @NonNull DataSource dataSource,
                                                   boolean isFirstResource) {
                        return false;
                    }
                });
            } else if (siteLogo.isEmpty()) {
                request = request.error(tile);
            } else {
                request = request.error(Glide.with(view).load(siteLogo).error(tile).fitCenter());
            }
            request.into(view);
        } else if (siteLogo != null && !siteLogo.isEmpty()) {
            loadWebsiteLogo(view, station, siteLogo, tile);
        } else {
            Glide.with(view).clear(view);
            view.setImageDrawable(tile);
            if (siteLogo == null) fallBackToWebsite(view, station, tile);
        }
    }

    private static void fallBackToWebsite(ImageView view, Station station, Drawable tile) {
        if (!isAlive(view)) return;
        LogoFinder.find(view.getContext(), station, url -> {
            // The row may have been recycled for another station while we were looking.
            if (url == null || !station.id.equals(view.getTag(R.id.logo_station)) || !isAlive(view)) return;
            loadWebsiteLogo(view, station, url, tile);
        });
    }

    private static void loadWebsiteLogo(ImageView view, Station station, String url, Drawable tile) {
        Context context = view.getContext().getApplicationContext();
        Glide.with(view).load(url).placeholder(tile).error(tile).fitCenter()
                .listener(new RequestListener<Drawable>() {
                    @Override
                    public boolean onLoadFailed(GlideException e, Object model,
                                                @NonNull Target<Drawable> target, boolean isFirstResource) {
                        LogoFinder.markBroken(context, station.id);
                        return false;
                    }

                    @Override
                    public boolean onResourceReady(@NonNull Drawable resource, @NonNull Object model,
                                                   Target<Drawable> target, @NonNull DataSource dataSource,
                                                   boolean isFirstResource) {
                        return false;
                    }
                })
                .into(view);
    }

    private static boolean isAlive(ImageView view) {
        Context c = view.getContext();
        return !(c instanceof Activity) || !((Activity) c).isDestroyed();
    }

    public static void clear(ImageView view) {
        Glide.with(view).clear(view);
        view.setImageDrawable(null);
        view.setTag(R.id.logo_station, null);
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
