# Car Radio – backlog

Ideas for future work, roughly in priority order. Move items to "Done" with the version they
shipped in.

## Next up

### Updates follow-ups
- Show a dot on the settings button when an update is available (head units may hide notifications).
- If the phone hotspot shares an IP with many users, GitHub's anonymous API limit (60/hour) can
  block checks; fall back to the releases Atom feed if that happens.
- Silent updates: from Android 12, once the app installed itself, Android may skip the confirm tap.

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
- 0.8 – In-app updates from GitHub Releases (CI builds and publishes, Settings → Updates,
  background check with notification).
