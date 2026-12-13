# CC Radio: handover

State as of **0.19.1** (2026-12-13), written by the cloud session that built the app. The app
was developed in `edvinn8/tests-and-playground` (folder `car-radio/`, branch
`cluedo/jolly-cannon-fxdp2p`) and is moving to its own private repo, with work continuing
locally on the Mac.

Read with: [README.md](README.md) (features, user-facing), [BACKLOG.md](BACKLOG.md) (ideas,
done list) and [CLAUDE.md](CLAUDE.md) (conventions). Parts of the README are older than this
file: where they disagree, this file is newer.

---

## 1. Read this first: moving to a private repo breaks two things

### 1a. In-app updates stop working

`Updater.java` calls the GitHub API **anonymously** (no token):
`https://api.github.com/repos/edvinn8/tests-and-playground/releases?per_page=30` (`Updater.REPO`).
For a private repo that request returns 404, and asset downloads need auth too. Every installed
copy, including the one in the car, keeps checking the old public repo.

Options, best first:
1. **Keep releases public, code private.** Make a small public repo just for releases (for
   example `edvinn8/cc-radio-releases`). The private repo's workflow publishes there with
   `gh release create --repo edvinn8/cc-radio-releases …`, using a fine-grained token with
   Contents: write on that repo only, stored as a secret. Point `Updater.REPO` at it.
2. Publish the APK somewhere else that's public (a static host) plus a small JSON manifest, and
   change `Updater.checkNow()` to read that.
3. Don't put a GitHub token in the APK: anyone could pull it out.

**Order matters.** Ship one last version from the *old* repo with `Updater.REPO` already
pointing at the new public location, and let the car install it. Only then stop publishing to
the old repo. If you skip this, the unit never hears of newer versions and you'll have to
install by hand once (browser or `adb install -r`).

`Updater` picks the highest `car-radio-v<version>` tag among the newest 30 releases. It skips
drafts and prereleases, takes the first `.apk` asset, and checks the asset's `digest`
(`sha256:…`) when GitHub provides one. Keep the tag scheme, or change `TAG_PREFIX` to match.

### 1b. Signing key: one key, keep it

Android only installs an update over the app if it's signed with the **same key**.

- Every CC Radio APK so far, CI releases included, is signed with **the Android debug keystore
  from the cloud container**. It's the standard debug format: alias `androiddebugkey`, the usual
  debug password.
- Certificate SHA-256:
  `93:FD:29:41:71:6E:B6:BD:3C:01:09:7C:ED:30:9E:93:22:B3:DA:98:65:F0:DD:38:0B:BF:1E:C2:7B:80:C2:37`.
- The user received it base64-encoded on 2026-12-11 (`car-radio-signing-key.base64.txt`), was
  asked to keep it in a password manager, and stored it as the repo secret `CAR_RADIO_KEYSTORE`.
- **The cloud container goes away. The user's saved copy is the only one left, because GitHub
  secrets can't be read back.**
- **Your Mac's own `~/.android/debug.keystore` is a different key.** A local `assembleDebug`
  or `installDebug` from Android Studio won't install over the car's copy
  (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Uninstalling would lose favorites, hidden stations and
  settings.
  - Fix A: build with the saved key: `CAR_RADIO_KEYSTORE=/path/to/carradio.keystore ./gradlew
    assembleRelease`. `app/build.gradle.kts` reads that variable; password and alias default to
    the debug ones.
  - Fix B: put the saved keystore in place as the Mac's `~/.android/debug.keystore`. Back up
    the old one first; other projects' debug installs would change key.
- Check any APK: `apksigner verify --print-certs app.apk`. The SHA-256 must match the one above.
- Never commit the keystore. `.gitignore` already ignores `*.keystore` and `*.jks`.

---

## 2. Build and release

| | |
|---|---|
| Language / UI | Java 17, plain Android views (no Compose, no AppCompat themes) |
| AGP / Gradle | 9.5.3 / 9.9.4 (wrapper committed) |
| compileSdk | `release(37) { minorApiLevel = 2 }` (Glide 5 needs 37+). SDK packages: `platforms;android-37.2`, `build-tools;36.1.0` |
| minSdk / targetSdk | 23 (Media3 1.11 minimum) / 36 |
| Dependencies | Media3 1.11.1 (exoplayer, exoplayer-hls, session), Glide 5.0.10 |
| Minify | **Off** (`isMinifyEnabled = false`). See the install-speed issue in §6 |

Local:
```sh
cd car-radio
./gradlew assembleDebug lintDebug          # lint: 0 errors expected (≈32 warnings, known)
tail -1 app/build/reports/lint-results-debug.txt
```
Lint matters. The head unit is API 25, and `NewApi` errors have caught real crashes
(`Map.putIfAbsent`, `registerDefaultNetworkCallback`, `setImportantForAutofill`). Guard anything
newer than 23 with `Build.VERSION.SDK_INT`, and never let lint errors through.

Release (CI): `.github/workflows/car-radio-release.yml`
- Runs on a push to `main` or `cluedo/jolly-cannon-fxdp2p` that touches `car-radio/**` or the
  workflow itself, or by hand (`workflow_dispatch`).
- Reads `versionName`. If the release `car-radio-v<versionName>` already exists it stops, so
  pushes without a version bump publish nothing.
- Otherwise it sets up JDK 21 and the SDK parts, decodes the `CAR_RADIO_KEYSTORE` secret, runs
  `./gradlew assembleRelease`, and publishes `car-radio-<version>.apk` as release
  `car-radio-v<version>`. The release notes are the commit message without trailer lines.
- Secrets: `CAR_RADIO_KEYSTORE` (required, base64 keystore). `CAR_RADIO_KEYSTORE_PASSWORD` and
  `CAR_RADIO_KEY_ALIAS` are optional and default to the debug values.
- **In the new repo:** re-add the secret from the saved copy. Update `on.push.branches`. If the
  app moves to the repo root, update `paths:` and `working-directory: car-radio` too. Add the
  release-repo token if you take option 1 above.

To ship:
1. Bump `versionCode` (+1) and `versionName` in `app/build.gradle.kts`.
2. Write a user-facing commit message; the app shows it in the update pop-up.
3. Push.

The user installs from the pop-up in the app.

Version history: 0.18.0 hide volume buttons → 0.19.0 dashboard frequency + CAN debug → 0.19.1
dashboard is one checkbox. Earlier history is in BACKLOG "Done".

---

## 3. Architecture and code map

Package `io.github.edvinn8.carradio`, all in `app/src/main/java/io/github/edvinn8/carradio/`.

**Playback core**
- `PlaybackService`: a Media3 `MediaSessionService` with ExoPlayer.
  - Audio focus is handled, so it ducks for navigation prompts and pauses for calls.
  - Streams that redirect between http and https are allowed.
  - `REPEAT_MODE_ALL`, so next/previous wrap around the list.
  - `LiveRadioPlayer` turns pause into stop, so "play" is live again.
  - `ReconnectListener` retries up to 30× every 3 s after errors (tunnels, weak hotspot).
  - It saves the last index, and `onPlaybackResumption` lets the steering wheel's play start the
    last list after a restart.
  - `SessionCallback` logs every media button and command to `ButtonLog`. It also owns
    `CarStart.Watcher` and `Dashboard`.
- `Station`: the station model, convertible to a `MediaItem`. The URL is also carried in
  `requestMetadata`, because controllers in other processes get items without it
  (`restorePlayable`).
- `StationStore`: SharedPreferences and JSON storage for:
  - favorites ("My stations", ordered),
  - hidden stations,
  - the last playlist and index,
  - each country's list cached in `files/browse_<CC>.json`.

  It also fetches from radio-browser.info, trying four mirrors in order. Lists are the 150 most
  clicked stations of a country, with duplicate names removed.

**Screens**
- `MainActivity`: about 1300 lines; it's the main screen.
  - **Day mode:** a now-playing panel (cover, name, country line, song, prev/play/next, volume,
    heart) beside a tabbed list: My stations plus one tab per country. Search sits in the top bar.
  - **Night mode** (`night_mode.xml`): near-black. The screen edges are big prev/next zones; the
    top bar has volume, status, sun and settings.
  - Talks to the service through a `MediaController`.
  - **List gestures:** long-press opens the station menu, and in My stations a long-press then
    drag reorders. A sideways swipe switches tabs.
  - **Back key** is handled in `dispatchKeyEvent` below API 33 and with `OnBackInvokedCallback`
    from 33.
- `SettingsActivity`: night mode (Manual / System / Sun), Countries (choose and reorder), Hidden
  stations, station list reload, Now playing (country line, volume buttons), Dashboard, Colours,
  Updates, Car (start with the car, autoplay, overlay permission), and Developer (button
  debugger). Long-press the version line for CAN debug.
- `DebugActivity` + `ButtonLog`: the button debugger. It logs every path a press can take (KEY,
  MEDIA BUTTON, COMMAND, SESSION, BROADCAST, MOTION) plus POWER events, which are persisted across
  restarts in `power_log.txt`, and DASHBOARD sends. It can Save to
  `Android/data/…/files/` and Share.
- `CanDebugActivity` + `CanFrames`: the CAN debug screen (§5). `HiddenStationsActivity`.

**Look and feel**
- `AppColors`: the user's background and accent colours. The colours in `colors.xml` act as
  *keys*: `apply(activity)` walks the views and swaps them. Each key colour must therefore stay
  distinct. `isStale()` triggers a `recreate()` after Settings changes.
- `AppDialog`: the app's card pop-up (header, icon rows, checks, any view, pill buttons). Use it
  for every dialog. `ColorPickerDialog` is built on it.
- `StationArt`:
  - **Covers:** the directory logo (Glide), then `LogoFinder` (the station website's
    apple-touch-icon, large icons or og:image, cached), then an initials tile.
  - **Tap the cover** to cycle per station: online → initials → generic radio icon. Saved in
    prefs `covers`.
- `NightMode` + `SunTimes`: when the night screen is shown. In Sun mode that's sunset to
  sunrise, computed offline from the last known coarse location.
- `DisplayPrefs`: show country line, show volume buttons. `Countries`: the list of available
  countries, which are turned on, and their order. `VolumePanel`: an overlay slider for
  STREAM_MUSIC (see quirks). `SquareImageView`.

**Car integration**
- `CarStart`: start with the car (§4). The manifest receiver `CarStart$Receiver` takes BOOT /
  QUICKBOOT / ACC-style broadcasts from many head-unit brands. `Watcher` runs while the service
  is alive and logs screen, ignition and network events.
- `Dashboard`: the station's frequency on the instrument cluster (§5).

**Updates**
- `Updater`: the GitHub releases check (§1a), download to the cache, an SHA-256 check, and a
  `PackageInstaller` session. From Android 12 it asks for no user action where allowed.
- `UpdateJobService`: a check about twice a day, then a notification.
- `InstallResultReceiver`. Two UI hooks: a dot on the settings button, and an update pop-up
  when the app opens.

**Resources**
- `layout/` is landscape (the car); `layout-port/` holds the phone variants of `activity_main`
  and `activity_debug`.
- Sizes live in `values*/dimens.xml`. The defaults are for the head unit (~680×375dp);
  `values-h480dp` is for taller screens (phone landscape and big tablets).

---

## 4. Start with the car / resume after ignition (open item)

**What's built (0.12):**
- Settings → Car → "Open CC Radio when the car starts" (off by default) and "Play the last
  station" (on by default).
- On a start signal, `CarStart.onCarStarted` opens `MainActivity` with `started_by_car=true`.
  It acts at most once per 60 s. `MainActivity.maybeAutoplay()` then plays the last list unless
  something is already playing.
- Start signals are `BOOT_COMPLETED`, `QUICKBOOT_POWERON` and any action containing `acc_on`,
  `accon` or `qb_poweron`, taken from the manifest receiver and from the Watcher.
- Without permission to open the screen (Android 10+ needs "Display over other apps"), it plays
  in the background through a `MediaController` instead.
- On this unit (API 25) no overlay permission is needed.
- Every power-related broadcast is written to the button debugger's POWER log, which survives
  restarts. That log is what decides the fix.

**What's not known:** the user hadn't reported a car off/on test to this session. The
"resume-after-ignition fix" is open. Here is my current thinking, unverified on the unit:

1. **Get the POWER log first.**
   - Turn on start-with-the-car.
   - Turn the ignition off, wait for the unit to sleep (and once longer than its deep-sleep
     timeout), then turn it on.
   - Open Developer → Button debugger, or use `adb logcat -s ButtonLog`.

   Each POWER line has a timestamp and all extras. Questions the log answers:
   - Did the process survive? "playback service started" after waking means it was restarted.
   - Which broadcast arrived on wake: `BOOT_COMPLETED`, a QUICKBOOT one, `com.microntek.acc_on`?
   - Did any start signal arrive at all?
2. **MTC/Malaysk units usually *sleep* on ignition off rather than reboot.** On wake they send
   their own broadcasts, and only the MTC apps (stock radio and music) are restored by the
   system's "last source" logic. Expected trouble spots:
   - **The MTC manager kills non-system apps when the unit sleeps.** Malaysk ROMs have a
     setting for apps that shouldn't be killed on sleep. Look in the Malaysk or MTC settings for
     a whitelist or "apps to keep / do not kill" option; with Xposed installed, an MTC manager
     module may offer it. Adding `io.github.edvinn8.carradio` there may be most of the fix.
   - The wake broadcast may be `com.microntek.bootcheck` (extra `class`) or an MTC-specific
     action that `isStartSignal()` doesn't match. `bootcheck` with `class=poweroff` arrives on
     ignition off (confirmed by the dashboard work). Look for its counterpart on wake. If one
     shows up reliably, add it to `isStartSignal()`, and to the manifest if the process is dead
     by then.
   - If the process survives sleep but the stream died (network down while asleep), resume
     playback on the wake signal or when the network returns: `Watcher` already sees "network
     available". Today's code only reconnects through ExoPlayer's retry (30 × 3 s), which may
     run out during a long sleep. One option is to keep a "was playing at sleep" flag, set when
     `bootcheck class=poweroff` or screen-off arrives during playback, and replay on wake or
     network return.
3. Debounce is 60 s. Several start signals at once are expected, and only the first acts.

---

## 5. Dashboard (MFD) and CAN

**Context (from the user's debloat work, `~/Development/car-head-unit/docs/mfd-dashboard-findings.md`):**
- The unit talks to the car through a **Raise VW CAN decoder** (factory setting "01
  VW&SKODA(Simple&Raise)").
- The system app `android.microntek.canbus` forwards plain broadcasts to it. No permission or
  root is needed.

**Shipped (`Dashboard.java`), confirmed working in the car:**
- While CC Radio plays, the cluster's AUDIO screen shows "FM xx.xx MHz".
  - On play it sends `com.microntek.canbusdisplay` with `type=radio-on`, then `type=radio`,
    `group=0`, `fre=<10 kHz units>` (9850 = 98.50).
  - It sends `type=radio` again on station change and when a frequency is edited.
- `radio-off` is sent on stop (when `playWhenReady` goes false), when the setting is turned off,
  when the service is destroyed, and when `com.microntek.bootcheck` arrives with `class` = another
  package or `poweroff`.
  - It sends "off" only if it had sent "on" (`shown` flag), so a late "off" can't wipe out
    another app's display.
- The CAN-bus app de-duplicates and handles Bluetooth calls itself.
- **Frequency per station:**
  1. the user's own, set by long-pressing the station ("Dashboard: FM … MHz"; prefs
     `dashboard`, key `freq_<stationId>`);
  2. otherwise a frequency in the station's name ("Naxi Radio 96.9");
  3. otherwise a fixed made-up value from `id.hashCode()` within 87.5–108.0 MHz on a 0.1 step.
- **Setting:** Settings → Dashboard, a single checkbox, on by default. Prefs key `mode` holds
  `off` or `frequency`; the 0.19.0 value `track` counts as on.
- The "music" / Track N mode existed in 0.19.0 and was removed in 0.19.1.
- Logs: logcat tag `Dashboard`, and DASHBOARD lines in the button debugger.

**Experiment that failed: text on the cluster.**
- `CanDebugActivity` sends raw Raise frames (`2E cmd len data chk`,
  `chk = ((cmd+len+Σdata)&0xFF)^0xFF`) through `com.microntek.canbus.send` with the byte-array
  extra `com.microntek.sendkey`.
- Presets: source radio (C0), FM 98.50 (C2), and text "TEST" with C5 state 1 or 2. There are
  also a free-text C5 field, a raw hex field (it warns about header, length or checksum but still
  sends), and a log of the last 20 frames (logcat tag `CanDebug`).
- **Result per the user: the C5 text route leads nowhere.** The VW decoder showed no text. The
  frequency through `canbusdisplay` is the final dashboard feature.
- The screen is opened by long-pressing the version line in Settings. The user prefers developer
  tools as normal entries in Settings → Developer (see CLAUDE.md): move it there, or remove it
  now that the experiment is over. Ask the user which.
- Safety: the same channel carries commands that change car settings. Never send anything
  automatically or in a loop.

---

## 6. Head unit: facts and quirks

**The unit**
- Board: MTCE PX3 (RK3188-class, 4× Cortex-A9 1.6 GHz), 2 GB RAM.
- Software: Android 7.1.2 (API 25), Malaysk ROM 5.2 (userdebug, test-keys), rooted with
  SuperSU, Xposed installed.
- Screen: 1024×600 at about 1.5 density, so roughly **680×375 dp**: short. Anything taller than
  about 330 dp of content gets cut off. 0.14.1 shrank the day screen for this (logo 128 dp,
  smaller buttons, the top bar holds settings and night).
- Car: black 2008 VW Passat CC. Internet comes through the user's phone hotspot.
- Wi-Fi ADB: `adb connect <unit-ip>:5555`. The IP changes with the hotspot (it was
  10.209.176.251), so check `adb devices` first.

**Quirks found while testing**
- **Volume:** the car's knob and buttons control the unit's own volume. The app's in-app volume
  panel (STREAM_MUSIC) doesn't control what you hear, so 0.18 added Settings → Now playing →
  "Show the volume buttons". Hidden buttons use `INVISIBLE`, not `GONE`, so the layout doesn't
  shift.
- **Steering wheel next/prev work** through the MediaSession (media buttons). Mode and long
  presses aren't mapped yet; the button debugger shows what they send.
- **Installs are slow:** the 0.14.0 install sat on "Installing…" for several minutes, then
  succeeded. The release APK isn't minified (roughly 14 MB of dex), and the old CPU compiles it
  at install time. Turning on R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) would
  help. It was started once and reverted because the user stopped it, so it's not a decision
  against R8.
  - Media3 and Glide ship their own keep rules.
  - Test that playback, the MediaSession and Glide still work after minifying.
  - Release and debug builds would still share one key.
- **Unknown sources:** Android 7 uses one global "Unknown sources" switch, which must be on for
  browser and in-app installs.
- **Overlay:** not needed for start-with-the-car on API 25; only Android 10+ needs it.
- **Shapes and colours:** drawables tinted at runtime work fine on API 25.
- **Google Play services** uses about 280 MB PSS and about 20% CPU on this unit. The sibling app
  **GMS Toggle** (`gms-toggle/` in the old repo, package `io.github.edvinn8.gmstoggle`, root
  `pm disable-user` / `pm enable`) switches it off and on. It isn't part of CC Radio and has no
  CI; it's signed with the same debug key and installed over ADB. It needs to move too if the old
  repo goes away.
- **Other MTC broadcasts:**
  - `com.microntek.bootcheck` carries `class` = the package taking over the source, or
    `poweroff` at ignition off.
  - The stock music app also sends `canbusdisplay`; the last sender wins.

---

## 7. Tested on the head unit vs not

**Confirmed by the user in the car**
- Installing 0.14.0 from the browser download (slow, but works). The app opens and plays over
  the hotspot.
- Steering-wheel next/previous.
- The car's volume is separate from the app's, and the hide-volume setting was built for that.
- Day-screen layout after the 0.14.1 shrink ("better"). Night-screen top bar changes
  (0.14.2–0.15).
- The dashboard shows the frequency (0.19.x). C5 text doesn't work.

**Not confirmed (or not reported to this session)**
- Ignition off/on: start with the car, autoplay, the POWER log (§4). **The main open item.**
- In-app update installs on the unit: the download, the installer tap, and whether "Unknown
  sources" blocks them. Later versions may already have been installed this way, but that wasn't
  reported.
- Mobile-data drop-outs and reconnect while driving.
- Night mode at real sunset (Sun mode needs a location fix once) and whether it's dim enough.
- Readability at a glance while driving; mode button and long presses in the button debugger.
- The rest of BACKLOG's "Car test checklist".

The user tests on the real unit and on an S23 phone (Android 17). **Don't use emulators**; the
user said so explicitly.

---

## 8. Open issues and ideas (with current thinking)

1. **Resume after ignition**: see §4. Get the POWER log, check the MTC "don't kill" whitelist,
   then add the right wake signal and/or "resume when the network returns".
2. **Updates after the repo move**: see §1a. Do this before the old repo stops publishing.
3. **CAN debug screen**: move it to Settings → Developer, or remove it (§5).
4. **R8 / smaller APK** for faster installs on the PX3 (§6).
5. **Docs drift:**
   - README still describes the button debugger as "the bug button in the top bar". It's in
     Settings → Developer now.
   - README's code table lacks the newer classes.
   - BACKLOG's "Done" list stops at 0.17 (0.18 and 0.19 are added in this commit).
6. **Steering-wheel extras**: map mode and long presses once the debugger shows what they send
   (BACKLOG "Later").
7. **Updates follow-ups** (BACKLOG): the GitHub anonymous rate limit on a shared hotspot IP
   (fall back to the releases Atom feed); silent updates on 12+.
8. **UX ideas** (BACKLOG): a larger now-playing text option, logos in the night edge zones, a
   sleep timer, recently played, song history, EQ, and unit tests for `SunTimes`,
   `LogoFinder.bestLogo`, `StationArt.initials` and `NightMode`.
9. Lint has about 32 known warnings, no errors. Several are about API-31+ attributes and RTL
   padding; harmless on this unit.

---

## 9. How the user likes to work

- **Short, direct answers.** Don't state the obvious; the user dislikes being told what they
  already know.
- **Small, frequent releases.** Each change gets a version bump and a descriptive commit message,
  because it becomes the update notes in the app. The user installs from the in-app pop-up.
- **Commits:** the user's convention is GitHub account edvinn8, and a private repo when one is
  created. Never commit secrets or keystores.
- **Developer tools in plain sight:** Settings → Developer entries, not hidden gestures.
- **Pop-ups:** use `AppDialog` for every pop-up, in the panel colour with the accent highlight.
  No toasts for routine actions; the user asked to drop the toast on cover change.
- **Layouts:** must still fit the 680×375 dp screen whenever something is shown or hidden.
- **Testing:** the user tests on the real unit and phone and reports back with photos. Provide
  exact test steps when the app needs a car test.
