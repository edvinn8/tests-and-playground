# CC Radio – backlog

Ideas for future work, roughly in priority order. Move items to "Done" with the version they
shipped in.

## Next up

### Car test checklist (head unit, 0.11)
- [ ] Install: the app installs on the head unit and in-app updates work there.
- [ ] Steering-wheel buttons: in Settings → Developer → button debugger, press next, previous,
  mode, volume and the long presses; photograph the log so the buttons can be mapped.
- [ ] Next/previous on the wheel switch stations in the current list.
- [ ] Volume: the app's volume popup and the car's knob/buttons change the same volume (if not,
  the unit has its own volume system; see the volume item under UX polish).
- [ ] Readability: text and buttons are big enough to read and hit at a glance while driving.
- [ ] Night mode switches at sunset (or by the moon button) and is dim enough in the dark.
- [ ] Turn on Settings → Car → "Open CC Radio when the car starts" (and allow "Display over other
  apps"). Turn the car off and on: does the app open and play? Then check the button debugger for
  POWER lines: does the unit restart (BOOT_COMPLETED) or sleep and wake (screen off/on, ACC)?
  Share the log so the right signal can be used.
- [ ] Mobile data: streams hold up while driving; reconnects after a dead spot.
- [ ] Colours, country tabs, search and hiding stations look right on the unit's screen size.

### Updates follow-ups
- If the phone hotspot shares an IP with many users, GitHub's anonymous API limit (60/hour) can
  block checks; fall back to the releases Atom feed if that happens.
- Silent updates: from Android 12, once the app installed itself, Android may skip the confirm tap.

### UX polish
- Volume panel: try on the head unit; if the unit ignores Android's media volume, look for a
  vendor volume API.
- Night mode: tweaks for dimmer/darker (brightness level, accent color).
- Larger "now playing" text option for the head unit.
- Station logos in the night screen's edge zones.

## Later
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
  background check with notification); 0.8.6 adds a dot on the settings button.
- 0.10 – Colours: dashboard palette (navy + cyan) by default; Settings → Colours picks
  background and accent (presets or custom).
- 0.11 – Country tabs (Serbia, Hungary, UK by default; Settings → Countries), search (saved
  lists first, then the whole directory online), long-press menu to favorite or hide a station,
  Settings → Hidden stations to unhide.
- 0.12 – Start with the car (Settings → Car): opens on start-up or ignition-on and plays the last
  station; the button debugger logs power, ignition, screen and network events across restarts.
- 0.13 – Reorder My stations: long-press, drag, drop (the steering-wheel order follows).
- 0.14 – App-styled pop-ups (station menu, countries, colour picker, update); Spain and France.
- 0.15 – Modern sun/moon icons, heart for favorites, flag and country under the playing station.
- 0.16 – Country line can be turned off (Settings → Now playing); tap the cover to switch logo / initials / radio picture; night status centred.
- 0.17 – Swipe the station list sideways to switch tabs; reorder countries in Settings → Countries.
- 0.18 – Settings → Now playing → "Show the volume buttons" (the head unit's volume is separate); hidden buttons keep their space.
- 0.19 – Station frequency on the instrument cluster (Settings → Dashboard; long-press a station to set its frequency); hidden CAN debug screen (text on the cluster: no result).
