# Car Radio (POC)

A small native Android internet radio meant for an Android car head unit (multimedia device).

- **Stations:** the most-listened Serbian stations, loaded from the free
  [radio-browser.info](https://www.radio-browser.info) directory and cached for offline start-up.
- **My stations:** tap ☆ next to a station to add it. Tapping a station in a list makes that list
  the playlist, so next/previous (on screen or on the steering wheel) moves through it and wraps around.
- **Steering-wheel buttons:** playback runs in a `MediaSessionService` (AndroidX Media3), which is
  what Android sends media buttons (play/pause, next, previous) to. The bottom bar shows
  "last button: KEYCODE_…" so you can see which buttons the car actually sends.
- **Built for driving:** large touch targets, dark theme, keeps playing behind navigation, ducks
  for navigation prompts (audio focus), reconnects by itself after a network drop (tunnels, weak
  hotspot), and "stop" really stops the stream, so the next "play" is live again.
- **Resume:** pressing play on the steering wheel after a restart starts the last station
  (Media3 playback resumption).

Requires Android 6.0 or newer (Media3's minimum).

## Install on the head unit

1. Get `app-debug.apk` onto the head unit: download it there in Chrome, or put it in Dropbox / on a USB stick.
2. Open it from the file manager or Chrome's downloads. Android asks once to allow installs from that source.
3. Open **Car Radio**, tap **Serbia**, pick a station.

## Build

Needs JDK 17+ and the Android SDK (platform 36).

```sh
cd car-radio
./gradlew assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

Or open the `car-radio` folder in Android Studio.

## Code

| File | What it does |
|---|---|
| `PlaybackService.java` | ExoPlayer + MediaSession: background playback, media buttons, reconnect, resume |
| `MainActivity.java` | The screen: two lists and the now-playing bar, talks to the service through a `MediaController` |
| `StationStore.java` | Favorites, last playlist, radio-browser.info fetch + cache |
| `Station.java` | Station model and conversion to Media3 `MediaItem` |

## Ideas for later

- Search and other countries; station logos in the list.
- Start automatically when the car starts (boot receiver), if the head unit allows it.
- A release signing key, so updates install over the previous version.
