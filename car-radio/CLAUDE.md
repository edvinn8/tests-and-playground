# CC Radio: notes for Claude

## Conventions

- **Debug and developer tools go in Settings → Developer as normal entries**, like the
  "Button debugger" row. Don't hide them behind gestures (long-press on the version, secret
  taps). Developer entries are fine to have in plain sight.
  - Known exception, kept as is: the CAN debug screen opens by long-pressing the version line.
    Move it to a Developer entry next time that screen is touched.
- Testing is done by the user on real devices: the car's head unit (MTCE PX3, Android 7.1.2,
  1024×600) and an S23 phone. Don't use emulators.
- Releases: bump `versionCode` / `versionName` in `app/build.gradle.kts` and push. CI publishes
  the GitHub release `car-radio-v<version>`, and the commit message becomes the release notes the
  app shows in its update pop-up.
