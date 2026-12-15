# Wheel Radio

Internet radio, your own music and your phone's Bluetooth music in one app, controlled from the steering wheel.

> **Made for BYD cars.** Wheel Radio is built and tested for BYD head units with DiLink (Android 10), such as the
> **BYD Yuan Plus / Atto 3**. It handles BYD's steering wheel keys, BYD Media Center for Bluetooth and the 1920×1080
> landscape screen. It also runs on other Android 10+ head units and phones, but BYD cars are the preferred platform.

![Now playing SWR3 (Germany): the big player shown after a few seconds without touching the screen](docs/screenshots/now-playing.jpg)

Current version: **0.5.8** (versionCode 15). Download `wheel-radio-car-0.5.8.apk` from [Releases](https://github.com/KillerTonix/Radio_BYD/releases/latest).

## Screenshots

| | |
|---|---|
| ![Radio: countries](docs/screenshots/radio.jpg) | ![A country's stations](docs/screenshots/country.jpg) |
| **Radio:** every country from Radio Browser, your home country first. ▶ plays its most popular station. | **A country:** its most listened stations (here Germany), with hand-picked ones first where there are any. The mini player stays at the bottom. |
| ![Search](docs/screenshots/search.jpg) | ![Favorites](docs/screenshots/favorites.jpg) |
| **Search:** stations worldwide, countries and your songs, by any words in any order. | **Favorites:** stations and songs in separate lists, so Next never jumps between them. |
| ![Music](docs/screenshots/music.jpg) | ![Settings](docs/screenshots/settings.jpg) |
| **Music:** songs on the car and on USB sticks, plus a folder you choose. | **Settings:** language, screen size, theme, playback and home country. |
| ![Light theme](docs/screenshots/light.jpg) | ![Portrait](docs/screenshots/portrait.jpg) |
| **Light theme,** or automatic with the car's night mode. The app speaks English, Russian and Armenian. | **Portrait,** for head units with a rotating screen. |

Screenshots are from the `BYD_DiLink_API29` emulator (1920×1080, 160 dpi). The Music tab shows the emulator's test songs.

## Steering wheel

| Wheel button | What happens |
|---|---|
| Next / Previous | Next / previous station, song or Bluetooth track, in the list you started playing from (radio lists loop) |
| Play / Pause | Pause or resume whatever is playing |
| Volume + / − | The car's media volume (the app plays as normal media audio) |

The buttons follow the current source: after you start Bluetooth, they control the phone until you play a station or a song again.

## Features

- **Radio:** stations by country from the free [Radio Browser](https://www.radio-browser.info) directory. Your home country (Armenia by default) comes first, then Russia, Germany, the USA, Georgia and France. Hand-picked stations (`assets/stations_<country>.json`) are shown first and still work offline.
- **Search:** station names worldwide plus matching countries and your songs. Words can be in any order. Case, accents, double letters and the alphabet don't matter, so `avtoradio` finds `Ավտոռադիո`.
- **Favorites:** tap the heart on any station or song, in a list or in the mini player.
- **Music:** songs the media scanner finds on the car and on USB sticks. **Choose folder** opens the app's own folder browser (car storage and every USB volume), because DiLink refuses Android's folder picker. **Shuffle** applies to songs only; radio always plays in list order.
- **Bluetooth:** shows and controls what your phone plays over the car's Bluetooth. The car still plays the audio. On a BYD, pressing play makes Bluetooth the source and can briefly open the car's own Media Center to do it. Song covers are looked up online (iTunes, then Deezer), because the phone sends no pictures over Bluetooth.
- **Big player:** after 12 s without a touch, what is playing fills the screen. Tap to go back.
- **Reliable playback:** reconnects after network drops, retries a silent station and then skips it, waits for the network when offline, and resumes the last station when the car starts.
- **Home-screen widget** with Previous / Play-Pause / Next, for launchers that can hold Android widgets.
- **Settings** (gear, top right): language (English, Русский, Հայերեն), screen size (Small to Extra large), theme (dark, light, or auto by time of day and the car's night mode), auto-play on start, weak-coverage mode (40 s instead of 20 s before a silent station is retried or skipped), big player, online covers, home country, and the wheel-button log.

## How wheel buttons reach the app

BYD units don't all route wheel keys the same way, so the app listens on three routes at once and de-duplicates presses (400 ms):

1. **MediaSession** (standard Android). `RadioService` is a Media3 `MediaSessionService`, so media keys routed to the active session just work, also with the app in the background.
2. **Focused window.** With the app on screen, BYD hands `KEYCODE_MEDIA_NEXT/PREVIOUS` straight to the activity (`MainActivity.dispatchKeyEvent`). The car test confirmed this route.
3. **BYD broadcast.** `com.byd.multimediaservice` re-broadcasts wheel presses as `APP_REV_DATA` with a byte frame `[4, 1, code]` (`BydWheelKeyReceiver`).

**Settings → Show wheel button log** lists every press from every route, plus Bluetooth and cover lookups, so one drive shows what the car sends.

Known limit: `CHANNEL_UP` / `CHANNEL_DOWN` aren't media keys, so they only work while the app is on screen.

## Which APK

| APK | For |
|---|---|
| `app-car-release.apk` | The head unit. Includes the notification listener that the Bluetooth tab can use to see other players. |
| `app-phone-release.apk` | Testing on a phone. Leaves the notification listener out, because Google Play Protect blocks sideloaded apps that have one. |

Release APKs are signed with the debug key so they can be sideloaded without a keystore. A build installs over an earlier one only if both were signed on the same machine.

## Build

Requirements: JDK 17 and the Android SDK (platform 34, build-tools 34). In `local.properties`, use forward slashes: `sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk`.

```bash
./gradlew assembleCarRelease assemblePhoneRelease   # app/build/outputs/apk/<car|phone>/release/
./gradlew assembleCarDebug                          # debug build for development
```

Without a local SDK, push to GitHub: the **Build APK** workflow builds the debug APKs, runs the unit tests and uploads `wheel-radio-debug-apk`.

## Install on the car

Newer DiLink firmware blocks APK installs from USB by default. Owners enable ADB or an unlocked package installer first, e.g. per https://github.com/ahmada3mar/BYD (firmware after 2407). Then install from USB, or over wireless ADB:

```bash
adb install -r -g app-car-release.apk
```

Optional, for the Bluetooth tab's view of other players:
`adb shell cmd notification allow_listener dev.wheelradio/dev.wheelradio.MediaListener`.
Without it, Bluetooth still works through the AVRCP controller and the car's Media Center.

## Tests

```bash
./gradlew testCarDebugUnitTest            # JVM + Robolectric, hermetic (no live streams), also runs in CI
./gradlew connectedCarDebugAndroidTest    # on the BYD_DiLink_API29 emulator: Compose UI, MediaController, wheel keys
```

Instrumented playback uses a local fake stream server, and the station directory is faked in unit tests, so no test depends on a live station.
Test results and the bug log are in [`test-results/`](test-results/bugs.md).

## Stations

- `app/src/main/assets/stations.json` is the starter list for the very first launch.
- `assets/stations_<country code>.json` (e.g. `stations_am.json`, Armenia) holds hand-picked stations shown first in that country and merged with Radio Browser, skipping duplicates.

## Code map

| File | What it does |
|---|---|
| `RadioService.kt` | ExoPlayer + MediaSession, station playlist, reconnect on network drops |
| `StationSwitchingPlayer.kt` | Makes next/previous always switch station; debounces duplicate presses |
| `StreamRecovery.kt` | Retries, skips, no-audio watchdog, offline wait |
| `BydWheelKeyReceiver.kt` | BYD `APP_REV_DATA` decoder |
| `MainActivity.kt` | Media controller, foreground key handling |
| `Ui.kt` / `AppModel.kt` | Screens (tabs, country grid, lists, mini and big player, settings, key log) and their state |
| `AppSettings.kt` | User settings; UI text is in `res/values{,-ru,-hy}/strings.xml` |
| `RadioBrowser.kt` / `StationRepository.kt` / `CuratedStations.kt` | Station directory, caching and hand-picked lists |
| `StationSearch.kt` | Word search across the directory, own stations and favorites |
| `LocalMusic.kt` | Device / USB / chosen-folder music scanning |
| `BluetoothBridge.kt` / `BluetoothMediaSession.kt` / `CarPlayerLauncher.kt` | Bluetooth: finding the phone's player, making it play, home-screen strip |
| `CoverSearch.kt` | Online covers for Bluetooth songs |
| `PlayerWidget.kt` | Home-screen widget |
| `KeyLog.kt` | Diagnostics (also in logcat, tag `WheelRadio`) |
