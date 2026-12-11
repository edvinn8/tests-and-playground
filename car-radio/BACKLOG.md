# Car Radio – backlog

Ideas for future work, roughly in priority order. Move items to "Done" with the version they
shipped in.

## Next up

### In-app updates (Firebase Storage)
Upload every build to cloud storage; the app finds newer builds, downloads and installs them.

- **Storage layout:** `car-radio/releases/car-radio-<versionCode>.apk` plus `car-radio/latest.json`
  (`versionCode`, `versionName`, APK path, SHA-256, release notes).
- **Access:** start with public read (simplest; nothing secret in a radio APK), uploads only
  with credentials. Optional later: login so only the owner can read.
- **No Google Play services dependency:** head units often lack them, so talk to Firebase over its
  REST API (plain HTTPS) instead of the Firebase SDK.
- **Publishing builds:** a GitHub Actions workflow builds and signs each version and uploads it
  to Firebase Storage. Needs repo secrets: signing keystore + Firebase service-account key.
- **Stable signing key (prerequisite):** today's APKs use a throwaway debug key, so every new
  build session would need an uninstall. A permanent release key (kept in GitHub secrets, never
  in the repo) fixes that. Switching to it needs one last uninstall/reinstall.
- **Installing:** Android's PackageInstaller with `REQUEST_INSTALL_PACKAGES`. Expect one
  confirmation tap per update; after the first in-app update, newer Android versions may allow
  silent updates.
- **UI:** Settings → "Updates": current version, "Check now", release notes, "Download & install".
  Background check (JobScheduler, about daily, on Wi-Fi/any network) with a notification when an
  update is available.
- **Firebase plan:** as far as I know, new Cloud Storage buckets need the Blaze (pay-as-you-go)
  plan; usage this small stays within its free quota. Alternative with no Firebase: GitHub
  Releases on this public repo.

### UX polish
- Volume panel: try on the head unit; if the unit ignores Android's media volume, look for a
  vendor volume API.
- Night mode: tweaks for dimmer/darker (brightness level, accent color).
- Station list: search box; other countries (country picker in Settings).
- Larger "now playing" text option for the head unit.
- Station logos in the night screen's edge zones.

## Later
- Start automatically when the car starts (boot receiver), if the head unit allows it.
- Resume the last station automatically on start (setting).
- Map extra steering-wheel buttons (use the button debugger to see what the car sends), e.g.
  long-press next = next favorite, mode button = toggle night.
- Sleep timer.
- Recently played list.
- Record "song title" history per station (what was playing).
- Equalizer / loudness for car speakers.
- Login (Firebase Auth via REST) if the update storage should not be public.
- Unit tests for `SunTimes`, `LogoFinder.bestLogo`, `StationArt.initials`, `NightMode`.

## Done
- 0.1 – Native app: Media3 playback service, media buttons, Serbian stations from
  radio-browser.info, favorites, reconnect, resume.
- 0.2 – Button debugger.
- 0.3 – Station logos with initials fallback.
- 0.4 – Logos from station websites when the directory has none.
- 0.5 – Day screen "now playing first", night mode, Settings; fits short screens.
- 0.6 – Night mode follows sunset/sunrise; settings in night mode; station list loads once per
  start, reload in Settings.
- 0.7 – Volume panel (3 s auto-hide); list scrolls to the playing station; bigger control icons.
