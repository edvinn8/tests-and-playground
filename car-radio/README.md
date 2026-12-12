# CC Radio

A small native Android internet radio meant for an Android car head unit (multimedia device).

- **Stations:** a tab per country (Serbia, Hungary and UK by default; Settings → Countries, 17 to choose from) with
  its most-listened stations, loaded from the free
  [radio-browser.info](https://www.radio-browser.info) directory and cached for offline start-up.
- **Search:** the magnifier searches your lists first, then the whole directory online.
- **Hide:** long-press a station to hide it (or add it to My stations); Settings → Hidden stations
  brings it back.
- **My stations:** tap ♡ on the now-playing screen, or long-press a station, to add it.
  Long-press and drag in My stations to reorder. Tapping a station in a list makes that list
  the playlist, so next/previous (on screen or on the steering wheel) moves through it and wraps around.
- **Steering-wheel buttons:** playback runs in a `MediaSessionService` (AndroidX Media3), which is
  what Android sends media buttons (play/pause, next, previous) to. The bottom bar shows
  "last button: KEYCODE_…" so you can see which buttons the car actually sends.
- **Station logos**, in this order:
  1. the logo listed in the radio-browser.info directory;
  2. if that is missing or broken, the logo the station's own website declares (home-screen icon,
     large icon, or social-preview image), found by reading its home page once and caching the result;
  3. otherwise a colored tile with the station's initials (the same color every time).

  General image search (Google/Bing) was considered and skipped: no free keyless API, wrong
  matches for similar station names, and an API key would have to ship inside the APK.
- **Button debugger:** the bug button in the top bar. It logs every way a press can
  reach the app, with timestamps, so we know what the car sends before mapping buttons to features:
  - `KEY`: raw key events delivered to the app's screens (key code, scan code, hold time, input device)
  - `MEDIA BUTTON`: media-button events that reach the MediaSession, and which app sent them
  - `COMMAND`: transport commands (play, next, …) from any controller: the car's system, the
    notification, Bluetooth, or this app
  - `SESSION`: which apps connect to the player
  - `BROADCAST`: vendor key broadcasts some Chinese head units send (best-effort list)
  - `MOTION`: rotary-knob / scroll input

  Logging runs all the time, so you can drive, press buttons, and open the screen later.
  **Block keys** stops presses from also changing the station. **Save** writes a text file to
  `Android/data/io.github.edvinn8.carradio/files/`; **Share** sends the log to any app. The device
  model and Android version are shown at the top.
- **Built for driving:** large touch targets, dark theme, keeps playing behind navigation, ducks
  for navigation prompts (audio focus), reconnects by itself after a network drop (tunnels, weak
  hotspot), and "stop" really stops the stream, so the next "play" is live again.
- **Resume:** pressing play on the steering wheel after a restart starts the last station
  (Media3 playback resumption).

Requires Android 6.0 or newer (Media3's minimum).

## Install on the head unit (or a phone)

1. Get `app-debug.apk` onto the head unit: download it there in Chrome, or put it in Dropbox / on a USB stick.
2. Open it from the file manager or Chrome's downloads. Android asks once to allow installs from that source.
3. Open **CC Radio**, tap a country tab, pick a station.

On Samsung phones (One UI 6+), **Auto Blocker** blocks APKs from outside the Play Store:
turn it off in Settings → Security and privacy → Auto Blocker, install, then turn it back on.
Play Protect may warn about an unknown app; choose "Install anyway".

## Updates

Settings → **Updates** checks this repository's GitHub releases (tag `car-radio-v<version>`),
downloads the APK and hands it to Android's installer (confirm with one tap). With "Check twice a
day" on, a background check posts a notification when a new version is out.

Publishing is automatic: `.github/workflows/car-radio-release.yml` runs on pushes that touch
`car-radio/`, and when `versionName` in `app/build.gradle.kts` has no release yet it builds a signed
release APK and creates the release, with the commit message as release notes. So to ship: bump
`versionCode` and `versionName`, commit, push.

The workflow needs the repository secret `CAR_RADIO_KEYSTORE`: the signing keystore, base64-encoded
(Settings → Secrets and variables → Actions). Keep a copy of the keystore: Android only installs an
update signed with the same key. Optional secrets `CAR_RADIO_KEYSTORE_PASSWORD` and
`CAR_RADIO_KEY_ALIAS` default to `android` / `androiddebugkey`.

## Build

Needs JDK 17+ and the Android SDK (platform 37.2).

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
| `ButtonLog.java` / `DebugActivity.java` | Button debugger: shared event log and the hidden screen |
| `StationArt.java` | Station logos (Glide) and the initials-tile fallback |
| `LogoFinder.java` | Finds a logo on the station's website when the directory has none |
| `StationStore.java` | Favorites, last playlist, radio-browser.info fetch + cache |
| `Station.java` | Station model and conversion to Media3 `MediaItem` |
| `Updater.java` | In-app updates: GitHub releases check, download, checksum, install |
| `UpdateJobService.java` / `InstallResultReceiver.java` | Background check + notification; installer results |
| `SettingsActivity.java` | Night mode, station list reload, updates, developer tools |

## Ideas for later

See [BACKLOG.md](BACKLOG.md).
