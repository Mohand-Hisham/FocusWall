# FocusWall

A free focus app for Android that blocks distracting apps, websites and notifications. No account, ads, analytics, paid features or internet permission: everything stays on the phone.

**Download:** [FocusWall.apk](https://github.com/Mohand-Hisham/FocusWall/releases/latest/download/FocusWall.apk) (Android 9 or later)

## What it does

- **Quick Block**: apps, websites and keywords, open-ended, with a timer or in Pomodoro rounds.
- **Schedules**: time, usage limit, launch count, location and Wi-Fi conditions. A schedule blocks only while all of its conditions are met.
- **Blocklists and allowlists**, notification blocking, adult websites, unsupported browsers, newly installed apps and recognisable purchase screens.
- **Strict Mode**: unlock by PIN, charger, timer, cooldown, schedules or a trusted person's offline code. There is always an emergency unlock after 24 hours. The timer can be set to any length up to a year, and the days to lock can be picked on the Strict Mode screen.
- **Statistics**, home screen widgets, short lessons, four icons, light and dark theme, file backup, English and Arabic.

## Signing key: testing only

`signing/focuswall-testing.jks` and its password are public on purpose, so that every build can be installed over the last one. **Anyone can sign an app with this key. Never use it for Google Play or any real distribution.** Create a private key for that.

## Code

| Path | Content |
|---|---|
| `engine/` | Pure Kotlin: blocking decisions, Strict Mode, trusted clock, codes. No Android code, fully unit tested. |
| `engine/.../BrowserRules.kt` | Everything known about browsers and their address bars, in one file. |
| `engine/.../ScreenRules.kt` | System pages, purchase screens and recent apps. |
| `app/` | Android app: services, storage, screens and widgets. |
| `ci/`, `.github/workflows/build.yml` | Every push runs lint, unit tests, a signed release build and emulator tests, then publishes a GitHub Release. |

Build with `./gradlew :app:assembleRelease` (JDK 21, Android SDK 37). Run the tests with `./gradlew :engine:test :app:testDebugUnitTest`.

See [PROGRESS.md](PROGRESS.md) for the state of the work and known limits, and [NOTICE.md](NOTICE.md) for third-party material.
