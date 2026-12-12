package io.github.edvinn8.carradio;

import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/** One radio station: a name and a stream URL, plus a few optional details. */
public final class Station {
    private static final String EXTRA_HLS = "hls";
    private static final String EXTRA_DETAILS = "details";
    public static final String EXTRA_HOMEPAGE = "homepage";

    public final String id;
    public final String name;
    public final String url;
    public final String favicon;
    public final String codec;
    public final int bitrate;
    public final boolean hls;
    /** The station's website; used to find a logo when the directory has none. */
    public final String homepage;
    /** ISO country code from the directory, e.g. "RS"; empty if unknown. */
    public final String country;

    public Station(String id, String name, String url, String favicon, String codec, int bitrate,
                   boolean hls, String homepage) {
        this(id, name, url, favicon, codec, bitrate, hls, homepage, "");
    }

    public Station(String id, String name, String url, String favicon, String codec, int bitrate,
                   boolean hls, String homepage, String country) {
        this.id = id;
        this.name = name;
        this.url = url;
        this.favicon = favicon == null ? "" : favicon;
        this.codec = codec == null ? "" : codec;
        this.bitrate = bitrate;
        this.hls = hls;
        this.homepage = homepage == null ? "" : homepage;
        this.country = country == null ? "" : country;
    }

    /** "MP3 · 128 kbps", or whatever part of that is known. */
    public String details() {
        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(codec) && !"UNKNOWN".equalsIgnoreCase(codec)) sb.append(codec);
        if (bitrate > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(bitrate).append(" kbps");
        }
        return sb.toString();
    }

    public MediaItem toMediaItem() {
        Bundle extras = new Bundle();
        extras.putBoolean(EXTRA_HLS, hls);
        extras.putString(EXTRA_DETAILS, details());
        extras.putString(EXTRA_HOMEPAGE, homepage);
        MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .setTitle(name)
                .setStation(name)
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setExtras(extras);
        if (!favicon.isEmpty()) metadata.setArtworkUri(Uri.parse(favicon));
        return new MediaItem.Builder()
                .setMediaId(id)
                .setUri(url)
                .setMimeType(isHls() ? MimeTypes.APPLICATION_M3U8 : null)
                .setMediaMetadata(metadata.build())
                // Controllers in other processes (and some in ours) receive items without
                // their URI, so the URI is also carried here, where the session can read it.
                .setRequestMetadata(new MediaItem.RequestMetadata.Builder()
                        .setMediaUri(Uri.parse(url))
                        .setExtras(extras)
                        .build())
                .build();
    }

    private boolean isHls() {
        return hls || url.toLowerCase(Locale.ROOT).contains(".m3u8");
    }

    /** Rebuilds a playable item from one that lost its URI on the way to the session. */
    public static MediaItem restorePlayable(MediaItem item) {
        if (item.localConfiguration != null) return item;
        Uri uri = item.requestMetadata.mediaUri;
        if (uri == null) return item;
        Bundle extras = item.requestMetadata.extras;
        boolean hls = extras != null && extras.getBoolean(EXTRA_HLS);
        String url = uri.toString();
        boolean isHls = hls || url.toLowerCase(Locale.ROOT).contains(".m3u8");
        return item.buildUpon()
                .setUri(uri)
                .setMimeType(isHls ? MimeTypes.APPLICATION_M3U8 : null)
                .build();
    }

    public JSONObject toJson() throws JSONException {
        return new JSONObject()
                .put("id", id)
                .put("name", name)
                .put("url", url)
                .put("favicon", favicon)
                .put("codec", codec)
                .put("bitrate", bitrate)
                .put("hls", hls)
                .put("homepage", homepage)
                .put("country", country);
    }

    public static Station fromJson(JSONObject o) {
        return new Station(
                o.optString("id"),
                o.optString("name"),
                o.optString("url"),
                o.optString("favicon"),
                o.optString("codec"),
                o.optInt("bitrate"),
                o.optBoolean("hls"),
                o.optString("homepage"),
                o.optString("country"));
    }

    /** Parses one entry of the radio-browser.info API; null if it has no usable stream. */
    public static Station fromRadioBrowser(JSONObject o) {
        String url = o.optString("url_resolved");
        if (TextUtils.isEmpty(url)) url = o.optString("url");
        String name = o.optString("name").trim();
        if (TextUtils.isEmpty(url) || TextUtils.isEmpty(name)) return null;
        return new Station(
                o.optString("stationuuid", url),
                name,
                url,
                o.optString("favicon"),
                o.optString("codec"),
                o.optInt("bitrate"),
                o.optInt("hls") == 1,
                o.optString("homepage"),
                o.optString("countrycode"));
    }
}
