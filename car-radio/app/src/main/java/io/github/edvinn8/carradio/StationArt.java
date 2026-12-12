package io.github.edvinn8.carradio;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;

import java.util.Locale;

/**
 * Station logos: the directory's favicon when it loads, otherwise a colored initials tile.
 * Each station's cover can be switched (tap the cover) between the logo found online, the
 * initials tile and a generic radio picture.
 */
public final class StationArt {
    /** The cover a station shows. */
    static final int COVER_ONLINE = 0, COVER_INITIALS = 1, COVER_GENERIC = 2;
    private static final String PREFS = "covers";

    private static final int[] TILE_COLORS = {
            0xFF3949AB, 0xFF00897B, 0xFFD81B60, 0xFF8E24AA, 0xFF43A047,
            0xFFF4511E, 0xFF1E88E5, 0xFF6D4C41, 0xFF5E35B1, 0xFFC0CA33,
    };

    private StationArt() {}

    /** Directory logos smaller than this (in pixels) are replaced by the website's logo if it has one. */
    private static final int LOW_RES_PX = 120;

    /**
     * Loads the station's logo into the view. Order: a logo already found on the station's
     * website (see {@link LogoFinder}), the directory's logo, then the initials tile, which is
     * also shown while loading. The website is checked when the directory logo is missing,
     * broken or low-resolution.
     */
    public static void load(ImageView view, Station station) {
        Drawable tile = new InitialsTile(station.name);
        view.setTag(R.id.logo_station, station.id);
        int cover = getCover(view.getContext(), station.id);
        if (cover != COVER_ONLINE) {
            Glide.with(view).clear(view);
            view.setImageDrawable(cover == COVER_INITIALS ? tile : generic(view.getContext()));
            return;
        }
        String siteLogo = LogoFinder.cached(view.getContext(), station.id);
        boolean siteKnown = siteLogo != null;
        boolean hasSiteLogo = siteKnown && !siteLogo.isEmpty();
        boolean hasFavicon = !station.favicon.isEmpty();

        if (hasSiteLogo) {
            loadWebsiteLogo(view, station, siteLogo, tile,
                    hasFavicon ? request(view, station.favicon, tile).error(tile) : null);
        } else if (hasFavicon) {
            RequestBuilder<Drawable> request = request(view, station.favicon, tile).error(tile);
            if (!siteKnown) {
                request = request.listener(new RequestListener<Drawable>() {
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
                        if (pixelWidth(resource) < LOW_RES_PX) view.post(() -> fallBackToWebsite(view, station, tile));
                        return false;
                    }
                });
            }
            request.into(view);
        } else {
            Glide.with(view).clear(view);
            view.setImageDrawable(tile);
            if (!siteKnown) fallBackToWebsite(view, station, tile);
        }
    }

    /**
     * Decodes at most at the view's size and never enlarges the bitmap itself; the ImageView
     * scales it for display. That keeps the real resolution visible to {@link #pixelWidth}.
     */
    private static RequestBuilder<Drawable> request(ImageView view, String url, Drawable tile) {
        return Glide.with(view).load(url).placeholder(tile)
                .downsample(DownsampleStrategy.AT_MOST)
                .dontTransform();
    }

    private static int pixelWidth(Drawable d) {
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
            return ((BitmapDrawable) d).getBitmap().getWidth();
        }
        return d.getIntrinsicWidth();
    }

    private static void fallBackToWebsite(ImageView view, Station station, Drawable tile) {
        if (!isAlive(view)) return;
        LogoFinder.find(view.getContext(), station, url -> {
            // The row may have been recycled for another station while we were looking.
            if (url == null || !station.id.equals(view.getTag(R.id.logo_station)) || !isAlive(view)) return;
            loadWebsiteLogo(view, station, url, tile,
                    station.favicon.isEmpty() ? null : request(view, station.favicon, tile).error(tile));
        });
    }

    /** Loads the website's logo; if it fails, forgets it and shows {@code fallback} (or the tile). */
    private static void loadWebsiteLogo(ImageView view, Station station, String url, Drawable tile,
                                        RequestBuilder<Drawable> fallback) {
        Context context = view.getContext().getApplicationContext();
        RequestBuilder<Drawable> request = request(view, url, tile)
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
                });
        if (fallback != null) {
            request.error(fallback).into(view);
        } else {
            request.error(tile).into(view);
        }
    }

    static int getCover(Context context, String stationId) {
        return prefs(context).getInt(stationId, COVER_ONLINE);
    }

    /**
     * Switches the station to its next cover: online logo, initials, generic picture, and round.
     * The online logo is skipped when the station is known to have none. Returns the new cover.
     */
    static int nextCover(Context context, Station station) {
        int cover = (getCover(context, station.id) + 1) % 3;
        String site = LogoFinder.cached(context, station.id);
        boolean noLogo = station.favicon.isEmpty() && site != null && site.isEmpty();
        if (cover == COVER_ONLINE && noLogo) cover = COVER_INITIALS;
        if (cover == COVER_ONLINE) prefs(context).edit().remove(station.id).apply();
        else prefs(context).edit().putInt(station.id, cover).apply();
        return cover;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** A radio picture on the panel colour, in the accent colour; a placeholder for now. */
    private static Drawable generic(Context context) {
        AppColors colors = AppColors.get(context);
        Drawable icon = context.getDrawable(R.drawable.ic_radio).mutate();
        icon.setTintList(ColorStateList.valueOf(colors.accent));
        return new IconTile(colors.tabSelected, icon);
    }

    private static final class IconTile extends Drawable {
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Drawable icon;

        IconTile(int color, Drawable icon) {
            background.setColor(color);
            this.icon = icon;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            canvas.drawRect(b, background);
            int size = (int) (Math.min(b.width(), b.height()) * 0.5f);
            int left = b.centerX() - size / 2;
            int top = b.centerY() - size / 2;
            icon.setBounds(left, top, left + size, top + size);
            icon.draw(canvas);
        }

        @Override public void setAlpha(int alpha) { background.setAlpha(alpha); icon.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { background.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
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
