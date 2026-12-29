# Progress

All features of the first release are written. The workflow is meant to build, test and publish every push; see the state of testing below.

| Phase | State |
|---|---|
| 1. Engine and Quick Block | Written |
| 2. Schedules | Written |
| 3. Websites and notifications | Written |
| 4. Strict Mode | Written |
| 5. Statistics and widgets | Written |
| 6. Lessons, icons, themes, backup, Arabic | Written |

The phases were written together and committed in this order, so the earlier commits of the first push do not build by themselves.

## How it is checked

- `engine/src/test`: decisions, addresses, calendar, Strict Mode, clock changes, codes, usage counting.
- `app/src/test`: the main screens in English (light) and Arabic (dark), storage, backup, domain list. Set `SCREENSHOTS=<folder>` to save pictures.
- `app/src/androidTest`: on an emulator with the real accessibility service: an app is blocked and released, a website is blocked in Chrome, Strict Mode closes FocusWall's own settings page until the PIN is entered.
- `ci/emulator-checks.sh`: the release APK starts on Android 9 and Android 16 and survives random taps.
- On a machine without hardware acceleration, run the device tests with `adb shell am instrument -w -e slowness 5 ...`. Chrome needs a working connection for the website test: it reloads its own error pages, which cancels "Leave this page".

## State of testing

- 28 December 2026, version 1.0.4: lint and all unit tests pass. On an Android 9 emulator the device tests pass, the release APK starts, survives 350 random events, and updates over an older version. The blocking service returns after a restart, an update and process death.
- 29 December 2026, version 1.0.5: the 30-minute limit of Strict Mode is gone at the owner's request, and days can be picked on the Strict Mode screen. Lint, all unit tests and the five device tests pass on Android 9; following chosen days and a 2-hour timer were also started by hand in the release APK, installed over 1.0.4.
- The GitHub workflow has not run yet. GitHub refuses to start jobs: "your account is locked due to a billing issue". Until that is solved, nothing has been tested on Android 16, and releases have to be published by hand.

## Known limits

- Not tested on a real phone. Vendor settings pages, autostart rules and browsers other than Chrome are based on published view and activity names.
- Browser updates can rename the address bar. Then websites are not recognised until `BrowserRules.kt` is updated.
- No map: a location is chosen by "use my current location" or by coordinates, because the app has no internet permission.
- Purchase screens are recognised only by the activity names of Google Play, Galaxy Store and AppGallery.
- Picture-in-picture windows are not blocked.
- Safe mode, a factory reset and a computer with USB debugging can get around any app without system rights. Turning off location or Wi-Fi changes those conditions.
- Someone who photographs the pairing QR code can create approval codes too.
