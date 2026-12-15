# Radio_BYD QA bugs

Screenshots and dumps referenced below are in
`QA scratch folder ui/ (local only, not committed)`.
Device: emulator-5554, API 29, 1920x1080 @160dpi (portrait = `user_rotation 1`).

## [AUDIO] Aurora Media host answers HTTP 403: four curated Armenian stations are silent
- **Status: SKIPPED BY THE OWNER (2026-12-15).** The four stations stay in `stations_am.json` unchanged: the host may only block networks outside Armenia, so they may still play in the car. If they don't, the player retries and moves on by itself. Found 2026-12-15 while testing the 0.5.8 release build.
- **Severity:** Medium (content). The player retries 3 times, then skips to the next station, so each one costs the driver about 26 s of silence.
- **Steps:** release build 0.5.8 on the emulator → Radio → Armenia → Ավտոռադիո.
- **Expected:** the station plays.
- **Actual:** "Can't reach the station – retrying (1/3)…", then the auto-skip to the next station. The key log says `[Player] error: ERROR_CODE_IO_BAD_HTTP_STATUS HTTP 403 on "Ավտոռադիո"`. From the dev PC, every mount on `de.auroramedia.am` returns `403 text/html` (also with a browser User-Agent), not only Ավտոռադիո: `am:01` Ավտոռադիո `/autoradio`, `am:09` Ռադիո Ավրորա `/aurora.mp3`, `am:16` Ռադիո Ջազ `/jazz.mp3`, `am:29` Ռադիո Kiss FM `/kissfm.mp3`. On 2026-11-24 the same mounts answered 206 `audio/mpeg`.
- **Evidence:** emulator logcat 2026-12-15 23:33; `curl -r 0-2000 https://de.auroramedia.am/<mount>` → 403 for all four.

## [UI] Bluetooth tab opened right after picking a station: the radio takes over again
- **Status: FIXED in 0.5.8 and CONFIRMED IN THE CAR (owner's car test 2026-12-15: "everything works"; no photo or log).** If the phone still reads "playing" when the tab opens, `BluetoothBridge.onTabOpened` now pauses the radio, makes Bluetooth the source and sends the phone "play", which cancels the pause that is on its way. The key log says `Bluetooth tab opened: Bluetooth plays, the radio stops`. Test: `test/BluetoothTabTest.opening_the_tab_while_the_phone_still_reads_playing_stops_the_radio`; on the old code it fails with "expected to be true" (the radio wasn't paused). The emulator has no Bluetooth player, so the car has to confirm it.
- **Severity:** Low
- **Steps:** car build 0.5.7 → the phone plays over Bluetooth → pick a radio station → open the Bluetooth tab within about a second.
- **Expected:** the radio stops and the phone plays.
- **Actual (from the log):** picking the station sends the phone "pause" and makes the radio the source (`09:54:26.660 home-screen media: back to the player`). The tab opened while the phone still read "playing" (`09:54:27.042 showing Bluetooth`), so `onTabOpened` only marked Bluetooth as the source and didn't stop the radio. The station kept starting, and when it played it took the source back (`09:54:28.773 back to the player`). The tab had to be opened again (`09:54:30.611 Bluetooth tab opened: switching to Bluetooth`), and that start took 9 s because the phone had paused by then. This reading comes from the code: only `onTabOpened` makes Bluetooth the source without writing a log line, and only a playing station gives it back.
- **Evidence:** car photo 2026-12-13 (wheel button log, Bluetooth filter, 09:54:26–09:54:30).

## [UI] No online cover for "Song - 1990 Remaster" style titles
- **Status: FIXED on branch `feature/settings` (0.5.7, 2026-12-07).** The lookup searches with the title without its extras first, then with the full title (`CoverSearch.queryTitles`); results are still matched against the full title as before. iTunes check: "Led Zeppelin Babe I'm Gonna Leave You - 1990 Remaster" returns other Led Zeppelin songs, "Led Zeppelin Babe I'm Gonna Leave You" returns the song first. Test: `test/CoverSearchTest.searches_with_the_plain_title_first_then_the_full_one`.
- **Severity:** Low
- **Steps:** car build 0.5.6 → play "Babe I'm Gonna Leave You - 1990 Remaster" (Led Zeppelin) from the phone over Bluetooth.
- **Expected:** the song's cover.
- **Actual:** `[BT] no cover online for "Babe I'm Gonna Leave You - 1990 Remaster" by Led Zeppelin`.
- **Evidence:** car photo 2026-12-07 (wheel button log, 20:51:44).

## [UI] Wheel button log: key presses lost among cover and diagnostics lines
- **Status: FIXED on branch `feature/settings` (0.5.7, 2026-12-07).** The log has All / Keys / Bluetooth filters and a Covers switch, off by default, that hides the online cover lookups (`KeyLog.shows`). Keys shows each route's press plus what it did (`[BT] wheel …`, `[Player] seekTo…`). Test: `test/KeyLogTest`. Emulator: media Next → Keys shows `[Activity]` DOWN / UP and `[Player] seekToNext`.
- **Severity:** Low
- **Evidence:** car photos 2026-12-07 (wheel button log, about half of it cover lines).

## [UI] Home-screen media strip shows the paused radio while Bluetooth plays
- **Status: CONFIRMED IN THE CAR (0.5.7, 2026-12-13), see "Car test 0.5.7" below.** The strip shows the phone's song while Bluetooth plays. It is labelled "Music", not "Wheel Radio", so it may be following Media Center's session rather than ours. While Bluetooth is the source, `BluetoothMediaSession` publishes a second Wheel Radio media session with the phone's song, cover and play state; its buttons and the media keys it gets go to `BluetoothBridge`. It is released when the radio or a local song plays again. Unit tests: `test/BluetoothMediaSessionTest`. The emulator has no Bluetooth player, so only the "no extra session while Bluetooth isn't the source" case was checked there. Whether BYD's strip picks this session needs the car (the key log shows "home-screen media: showing Bluetooth").
- **Severity:** Low
- **Steps:** car build 0.5.6 → play the phone over Bluetooth from Wheel Radio → Home.
- **Expected:** the strip shows the phone's song with ⏸.
- **Actual:** it shows "Wheel Radio" with the radio's last song ("…кинофильма «Цирк»") and ▶. The phone was the source (last key-log entry 20:52, "Black" over Bluetooth), so the radio's session really was paused.
- **Evidence:** car photo 2026-12-07 20:54 (BYD home screen).

## [UI] Picking a folder the media scanner indexed lists its songs twice
- **Status: FIXED on branch `feature/settings` (0.5.7, 2026-12-07).** Folder songs whose file the media scanner also indexed (same path, from `MediaStore.Audio.Media.DATA`) are dropped from the folder list and kept the scanner's way, with their tags (`LocalMusic.merge`). Test: `test/LocalMusicFolderTest.a_song_in_both_the_folder_and_the_media_scanner_is_listed_once`. Emulator: indexed `Music/QA_Folder/Sub/qa_tone.mp3` → Use this folder → 4 songs, `qa_tone` once (5 before).
- **Severity:** Low
- **Steps:** Music → Choose folder → pick a folder on internal storage → look at the list.
- **Expected:** each song once.
- **Actual:** each song twice: "Folder · Sub" (file://) and "Device" (content://), because the list was only deduplicated by id.
- **Evidence:** emulator, 2026-12-07.

## [UI] Choose folder: the car refuses Android's folder picker
- **Status: FIXED on branch `feature/settings` (2026-12-07); confirmed in the car with 0.5.7 on 2026-12-13 with a folder on a USB stick (tester: "works perfect"; no photo).** Choose folder now opens the app's own folder browser (car storage and every readable USB volume → folders → "Use this folder"). The folder is saved as a `file://` URI and walked on every scan (`LocalMusic.storageRoots` / `subfolders` / `scanDirectory`); `requestLegacyExternalStorage` lets Android 10 read it. Tests: `test/LocalMusicFolderTest`. Emulator: Car storage → Music → QA_Folder → Use this folder → "Folder: QA_Folder", its song from `Sub/` listed as "Folder · Sub" and played (`state=3`).
- **Severity:** Medium
- **Steps:** car build 0.5.6 → Music → Choose folder.
- **Expected:** a folder picker.
- **Actual:** BYD shows "Multimedia system does not support this operation." No exception reaches the app, so the old "no folder picker" note never appeared.
- **Evidence:** car photo 2026-12-07 (Music tab, Choose folder dialog).

## [UI] Bluetooth tab asks for notification access the car can't give
- **Status: FIXED on branch `feature/settings` (2026-12-07).** On cars with BYD Media Center the ADB / notification-access text is no longer shown, and "setup needed" falls back to the "No Bluetooth music found" screen with the car's Bluetooth music button. The car log shows Bluetooth works without the access: AVRCP connected, title / Next / Previous worked, and step 4 (open Media Center and come back) started playback.
- **Severity:** Low
- **Steps:** car build 0.5.6 → Bluetooth tab with nothing playing.
- **Expected:** no setup step the driver can't do in the car.
- **Actual:** an orange text asks for `adb shell cmd notification allow_listener …`; the car doesn't open the settings page.
- **Evidence:** car photos 2026-12-07 (Bluetooth tab, wheel button log "notification access MISSING" while AVRCP plays).

## [UI] "Open the car's Bluetooth music" shows a list that includes the FM radio
- **Status: FIXED on branch `feature/settings` (2026-12-07).** The button, and step 4 of starting Bluetooth, always open Media Center's Bluetooth Music (`com.byd.mediacenter.music.view.BTMusicActivity`), else Media Center itself, with no list. Media Center's Radio screen (`.radio.view.RadioActivity`) is never offered. Test: `test/CarBluetoothAppTest.bluetooth_always_opens_byd_media_center_bluetooth_music`.
- **Severity:** Low
- **Steps:** car build 0.5.6 → Bluetooth → Open the car's Bluetooth music.
- **Expected:** Media Center opens on Bluetooth.
- **Actual:** a list: Media Center, Radio, Bluetooth Music (all `com.byd.mediacenter`), Kuwo, KuGou Music.
- **Evidence:** car photo 2026-12-07 (Bluetooth tab with the app list).

## [UI] Search query is ignored while a country station list is open
- **Status: FIXED on branch `feature/settings` (2026-12-02; the tester confirmed the bug was still in the car build 0.5.4).** A query of 2+ characters now shows its search results even while a country is open (`AppModel.searchActive` is checked before `openCountry` in `CountriesTab`). The country stays open underneath: clearing the query, or Back (`AppModel.back()`), shows it again, and a second Back closes it. Test: `test/AppModelTest.search_shows_over_an_open_country_and_back_returns_to_the_country` (JVM; a cancelled scope keeps the directory search from running). Emulator: Armenia → type `jazz` → jazz results from the directory; Back hides the keyboard, Back returns to the Armenia list, Back returns to the country grid.
- **Severity:** Medium
- **Steps:**
  1. By countries tab → tap the Armenia tile.
  2. Tap the search field and type `jazz`; wait 5 s.
- **Expected:** search results for "jazz", or the open country list filtered by "jazz".
- **Actual:** the Armenia list stays unchanged. `CountriesTab` checks `openCountry != null` before `q.length >= 2`, so the results never render. The network search still runs in the background. The results only appear after pressing Back.
- **Evidence:** `L30_search_while_country_open.png/.xml`; `Ui.kt` `CountriesTab` `when` order.

## [UI] Portrait: search country chips overflow and crush the last chip
- **Status: FIXED on branch `feature/settings` (0.5.6, 2026-12-03).** The chip row scrolls sideways and each chip stays on one line. Emulator, portrait (`user_rotation 1`), `Islands`: five chips 21 px tall in one row. A swipe brings the sixth (British Virgin Islands) into view. The station list starts right below the chips.
- **Severity:** Medium
- **Steps:**
  1. Rotate to portrait (1080x1920).
  2. By countries → type `Islands` in search; hide the keyboard.
- **Expected:** chips wrap or scroll horizontally; the result list starts right below the chips.
- **Actual:** the chip `Row` is neither scrollable nor wrapping. The 6th chip is squeezed to `[1040,158][1080,639]` (40 px wide, 481 px tall, text unreadable and practically untappable). The 5th chip wraps to 2 lines. The station list is pushed down to y=657, leaving ~450 px of empty space. Landscape is fine.
- **Evidence:** `P05_search_islands.png/.xml` (portrait), `L49_search_islands.xml` (landscape OK); `Ui.kt` `SearchResults` `Row(...)`.

## [UI] Curated Armenian stations unreachable when the countries request fails
- **Status: FIXED on branch `feature/settings` (2026-12-02).** When the directory can't be reached, the grid shows the countries that have their own station list (`CuratedStations.countries`, today Armenia with 44 stations), with a banner "No internet: showing the app's own stations." and Try again (`countries_offline`, EN/RU/HY). The country opens and plays from the curated list as before. `MainActivity` watches the network (`NetworkMonitor`, a new one per `onStart`) and reloads the full grid as soon as the internet is back, or when the app comes to the front. Test: `test/CuratedStationsTest.offline_grid_offers_armenia_with_its_own_stations`. Emulator: Wi-Fi + data off → Armenia tile `44 Stations` + banner → Armenia opens with all its stations → network on → full grid without the banner, nothing tapped.
- **Severity:** Medium
- **Steps:**
  1. `adb shell svc wifi disable; adb shell svc data disable`
  2. `am force-stop dev.wheelradio; am start -n dev.wheelradio/.MainActivity`; wait ~25 s.
- **Expected:** the bundled Armenian stations (`assets/stations_am.json`, 46 stations) stay browsable. The code comment says "curated alone still works when the directory is down".
- **Actual:** the whole By countries tab is replaced by `Couldn't load countries. Check the internet connection.` + `Try again`. No tile is rendered, so `stationsFor("AM")`'s curated fallback can never be reached. In a car with patchy data, this blocks the owner's main use case until the network returns.
- **Evidence:** `L51_offline.png/.xml`; `AppModel.loadCountries` / `CountriesTab`.

## [UI] Country tile station count changes after opening the country
- **Status: FIXED on branch `feature/settings` (0.5.6, 2026-12-03).** Opening a country no longer overwrites its tile, so the tile keeps the directory's total (plus the app's own stations). When the directory has more stations than the list holds (`RadioBrowser.COUNTRY_LIMIT` = 300), the list header says so, e.g. "Germany · The 288 most listened" (300 asked for, 12 with a repeated name dropped). A full list shows no number, because broken and same-name stations make it shorter than the tile's count. Test: `test/AppModelDirectoryTest.opening_a_country_keeps_its_tile_count_and_marks_a_capped_list`. Emulator: Germany 6666 before and after opening it; header "The 288 most listened".
- **Severity:** Low
- **Steps:** By countries → note `Russia 2494 Stations`, `Germany 5620 Stations`, `Armenia 56 Stations` → open each country → go back.
- **Expected:** a consistent count.
- **Actual:** the tiles now read `292`, `289` and `51` Stations. The grid count is the directory total (+ curated, ignoring duplicates). The list is capped at `limit=300` and deduplicated, and `showCountry` overwrites the count. The counts reset again when the activity is recreated.
- **Evidence:** `L01_countries.xml` vs `L08_grid.xml`; `RadioBrowser.stationsByCountry` `limit=300`.

## [UI] Search IME action does nothing; the keyboard can only be dismissed with system Back
- **Status: FIXED on branch `feature/settings` (2026-12-02).** The search field uses `ImeAction.Search`; the keyboard's Search / Enter key clears the focus, which hides the keyboard and leaves the results on screen. Clearing with × still keeps the keyboard open, on purpose, because the driver usually types again. Emulator: type `avto` → Enter → `mInputShown=true` becomes `false`, and `Ավտոռադիո` stays listed.
- **Severity:** Low
- **Steps:** tap search → type `jazz` → press Enter/Done on the IME.
- **Expected:** the keyboard hides (ImeAction.Search/Done).
- **Actual:** nothing happens; `mInputShown=true` stays. Clearing with × also keeps the IME open. In landscape the IME covers ~40 % of the screen.
- **Evidence:** `L26_search_jazz.png`; `TopBar` TextField has no `keyboardOptions`/`keyboardActions`.

## [UI] No UI to choose a music folder: USB folder fallback is unreachable
- **Status: FIXED on branch `feature/settings` (0.5.6, 2026-12-03).** Music has a "Choose folder" button (`OpenDocumentTree`). The app keeps read access (`takePersistableUriPermission`), shows "Folder: <name>" and scans the folder together with the media store. If the car has no document picker, the tab says "This car has no folder picker. Use Rescan for USB sticks." instead of crashing (EN/RU/HY). Emulator: a folder with `.nomedia` (not indexed) holding the QA tone → Choose folder → Allow → "QA Folder Tone · Folder · QAFolder" is listed and plays; after `am force-stop` and a restart it is still listed and resumes. With `com.android.documentsui` disabled, the message shows. **Car answers:** DiLink refuses Android's document picker (2026-12-07), so 0.5.7 replaced it with the app's own folder browser, which reads a folder on a USB stick (2026-12-13). See "Choose folder: the car refuses Android's folder picker" above.
- **Severity:** Medium
- **Steps:** open Local & USB. Look for a "choose folder" control.
- **Expected:** a folder picker (`ActivityResultContracts.OpenDocumentTree`) so USB sticks that MediaStore does not index can be scanned. `LocalMusic.scanFolder` documents this as the fallback.
- **Actual:** only `Rescan device & USB` / `Shuffle all (n)` exist. `AppModel.setMusicFolder()` has no caller, so `music_folder` is never written and `scanFolder` never runs. Source-inferred: not testable on the emulator without a real non-indexed USB stick.
- **Evidence:** `grep setMusicFolder` → only its definition in `AppModel.kt`; `L42_local_after_rescan.png`.

## [UI] Offline, the player walks through the whole queue and the last station is lost
- **Status: FIXED on branch `fix/playback-bugs`.** `RadioService.onPlayerError` now asks the new `NetworkMonitor` whether the default network has internet. If a network stream (`http`/`https`) fails while offline, it keeps the station, schedules no retries and does not skip; when connectivity returns it retries the same station with a fresh set of retries. With the network up, the old 3-retries-then-skip rule is unchanged, so dead stations are still skipped. Local/USB files never wait for the network.
  - Regression tests: `androidTest/RadioServicePlaybackTest.offline_outage_does_not_walk_through_the_queue` (no longer `@Ignore`d, passes), and the new hermetic JVM test `test/RadioServiceRetryPolicyTest.offline_stream_errors_keep_the_station_and_retry_when_the_network_returns`, which fails without the fix (`expected: 0 but was: 1`).
  - Manual check on the emulator: `SomaFM Groove Salad` playing, Wi-Fi + data off for 60 s (session goes to ERROR, the station is kept, key log `offline, keeping the station until the network returns`), network back on, and the same station is PLAYING again within 1 s (`network back, retrying the same station`).
  - Remaining gap: a network that keeps its INTERNET capability but carries no data (weak cellular signal) still looks "online", so the old retry/skip rule applies there. During the outage the UI shows no "waiting for network" state; that belongs to the separate "no error state" bug below.
- **Severity:** High for a car (raised from Medium after step 2's confirmation)
- **Steps:**
  1. Play `SWR3` from the Germany list (queue index 1).
  2. Disable wifi and data. Force-stop and relaunch (or just wait). Wait ~60 s.
  3. Re-enable the network.
- **Expected:** the player keeps retrying the user's station (or pauses) and resumes it when connectivity returns.
- **Actual:** after 3 retries per station, `RadioService.onPlayerError` calls `seekToNextMediaItem()`. Offline, every station fails, so it cycles `SWR3 → 80s80s Radio → … → 1LIVE`, and `onMediaItemTransition` persists `last_index=6`. Back online, `1LIVE` plays instead of `SWR3`. The key log shows repeated `[Player] error: ERROR_CODE_IO_NETWORK_CONNECTION_FAILED`.
- **Evidence:** `L51_offline.xml` (mini player `80s80s Radio` / `Connecting…`), `L54_online_again.xml` (`1LIVE`), `L55_keylog_errors.xml`, radio.xml `last_index` 1 → 6.
- **[AUDIO] Confirmed by audio-session-tester (step 2).** Reproduced mid-playback without a force-stop.
  - **75 s outage** while `SWR3` (Germany queue idx 1) was playing: BUFFERING at +6 s; first `[Player] error: ERROR_CODE_IO_NETWORK_CONNECTION_FAILED` at +19 s; 4 errors per station; **SWR3 → `80s80s Radio` at +41 s → `Deutschlandfunk` at +66 s**. Back online at +75 s, DLF played instead of SWR3. `last_index` 1 → 3.
  - **15 s outage**: the same station recovered (+22 s) with no app-level error, so short drop-outs are fine.
  - **Threshold:** an outage of about 40 s loses the station. Each further ~24.5 s offline costs one more.
  - **Suggested severity:** Medium → High for a car (tunnels and underground parking easily exceed 40 s).
  - **Root cause:** `RadioService.onPlayerError` treats a network-wide outage (`ERROR_CODE_IO_NETWORK_CONNECTION_FAILED` / `_TIMEOUT` with no default network) the same as a dead station. Fix direction: check `ConnectivityManager` before skipping and wait for `onAvailable`; do not persist `last_index` for automatic skips.
  - **Evidence:** `test-results/audio-session-report.md` section 4.

## [UI] Mini-player favorite button contentDescription does not reflect state
- **Status: FIXED on branch `fix/failure-handling`.** The mini player's heart now reads `Add to favorites` / `Remove from favorites`, the same as the list hearts. Test: `androidTest/MiniPlayerAndShuffleTest.mini_player_heart_exposes_its_state` (no longer `@Ignore`d, passes; toggles both ways). Tests that selected the old `Favorite` label were updated.
- **Severity:** Low (accessibility / testability)
- **Steps:** play any station → tap the mini-player heart → inspect the node.
- **Expected:** `Add to favorites` / `Remove from favorites` (as in the list rows), or a stateDescription.
- **Actual:** always `Favorite`. Only the tint (white vs red) changes, so TalkBack users and UI tests cannot tell the state.
- **Evidence:** `L31_hearted.xml` (filled heart, desc `Favorite`); `Ui.kt` `MiniPlayer`.

## [UI] Curated Armenian stations are not found by search
- **Status: FIXED on branch `feature/settings` (2026-12-02), together with a word search.** The tester reported having to type a station's full name. Radio Browser's `name=` search only matches the whole query as one piece, so `plus europa`, `europaplus`, `autoradio` and `public radio armenia` found nothing. The new `StationSearch` asks the directory for the longest query word (and, for a long word, also its first 5 letters, in parallel). It also searches the app's own stations (every `stations_*.json`, `stations.json`) and the radio favorites on the device. It keeps a station when every query word appears, in any order, in its name or subtitle. Case, spaces, punctuation, accents and double letters don't matter, and Armenian and Cyrillic letters are compared as Latin ones. Own stations show at once (also offline) and get a small bonus. Tests: `test/StationSearchTest` (JVM; the directory is faked). Emulator: `plus europa` → Europa Plus stations; `avtoradio` → `Ավտոռադիո` first, then the Russian Avtoradio stations; `europaplus` → Europa Plus stations; `jazz armenia` → `Ռադիո Ջազ`.
  - **Limit:** the directory is still asked in the user's own script, so `avtoradio` doesn't bring directory stations named only in Cyrillic (`Авторадио Латвия`). Type `авторадио` for those.
- **Severity:** Low
- **Steps:** By countries → type `Arm` (or a curated name such as `Ավտոռադիո`).
- **Expected:** curated `am:*` stations appear in the results.
- **Actual:** only Radio Browser API results appear (`Radio Armisa`, `Armin van Buuren (Record)`, …). `AppModel.updateQuery` only calls `RadioBrowser.search`; curated stations are never searched. The `🇦🇲 Armenia` chip is the only way in.
- **Evidence:** `L28_search_arm.xml`.

## [AUDIO] A station whose host never answers stays "Connecting…" for about 9 minutes before the dead-station skip
- **Status: FIXED on branch `fix/failure-handling`.** The new `StreamRecovery` (used by `RadioService`) runs a "first audio" watchdog: if an attempt is still BUFFERING 20 s after it started, and has not played yet, it counts as a failure. A stalled station gets one retry (each attempt already cost 20 s), then the usual skip. The watchdog only covers the start of an attempt; a stream that stalls mid-play is still left to ExoPlayer's own reconnect.
  - Real network, `am:16` `Ռադիո Ջազ` (`http://am.radioaurora.am:8010/jz`) seeded as the queue: `no audio after 20 s` twice, then `station unavailable, skipping to the next one` at **+44 s** (was about +535 s), then `Ռադիո Մարիամ` PLAYING.
  - Tests: `test/RadioServiceRetryPolicyTest.station_that_never_answers_is_skipped_after_the_no_audio_watchdog` (local socket that never replies, fake clock) and `androidTest/RadioServicePlaybackTest.station_that_never_answers_is_skipped_within_a_minute` (`MockWebServer` `NO_RESPONSE`, skipped after 42 s).
- **Severity:** Medium
- **Steps:**
  1. By countries → Armenia list → play `Ռադիո Ջազ` (`am:16`, `http://am.radioaurora.am:8010/jz`). The same happens with `Ayp-FM` (`am:35`).
  2. Watch `adb shell dumpsys media_session` and `adb logcat -s WheelRadio`.
- **Expected:** a dead station is abandoned within about 20–30 s (as it is for 404 or refused connections), so the driver is not left in silence.
- **Actual:** the player stays in BUFFERING with `Connecting…` for **130 s** before the first `ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT`. The 2nd error comes 133 s later. Each attempt is ExoPlayer’s 8 s connect timeout × several resolved addresses × ExoPlayer’s internal load retries. With the app’s 3 back-off retries, the skip comes at about +535 s (about 9 min). The next station in this list is also black-holed.
- **Evidence:** logcat `14:37:01.7 tap` → `14:39:12.014 [Player] error: ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT` (`SocketTimeoutException: failed to connect to am.radioaurora.am/2606:4700:3035::ac43:acb2 (port 8010) … after 8000ms`) → `14:41:25.171` 2nd error. `audio-session-report.md` section 4. Fix direction: an overall "time to first audio" watchdog in `RadioService` (for example 15 s in BUFFERING → count as an error), and/or a custom `LoadErrorHandlingPolicy` with fewer retries for live streams.

## [AUDIO] Dead streams in the curated / bundled station lists
- **Severity:** Low (content). Each one costs the driver about 26 s of silence before the auto-skip, or about 9 min for timeouts (see above).
- **Steps:** play each station on the emulator (Armenia list rows, or a temporary favorites queue).
- **Expected:** curated stations play.
- **Actual (device, 2026-11-21):**
  - `am:01` Ավտոռադիո `https://de.auroramedia.am/autoradio.mp3` → **HTTP 404**
  - `am:07` Ռադիո Ազալիա `https://stream-153.zeno.fm/s865660v7hhvv` → **HTTP 401**
  - `am:16` Ռադիո Ջազ `http://am.radioaurora.am:8010/jz` → **connect timeout**
  - `am:35` Ayp-FM `https://stric6.streamakaci.com/radioayp.mp3` → **connect timeout**
  - `stations.json` `jazz24` `https://live.wostreaming.net/direct/ppm-jazz24aac-ibc1` → **DNS failure** (`CONNECTION_FAILED`)
  - The other 41 Armenian URLs answered `200/206 audio/*` from the host. `am:40` (`;stream.nsv`) and Radio Paradise also play on the device.
- **Evidence:** logcat `InvalidResponseCodeException: Response code: 404` / `401`; host probe `QA scratch folder audio/curl_results.txt`. The lists were not edited (guardrail). The owner needs to update the URLs.

## [AUDIO] Double press of Play/Pause skips to the next station
- **Status: FIXED on branch `fix/playback-bugs`.** `RadioService` now overrides `MediaSession.Callback.onMediaButtonEvent`. Media3 calls it before its own double-tap logic, and only for ACTION_DOWN. PLAY_PAUSE and HEADSETHOOK are handled there with `Util.handlePlayPauseButtonAction` (play / pause, re-preparing an errored or ended player as Media3 did) and consumed, so a double press can no longer become "next". Each press is logged as `[Session] <key>`. Tests: `WheelKeyRouteTest.double_play_pause_never_switches_station` (enabled, passes) and the new `double_headsethook_in_background_never_switches_station`. Manual: background `input keyevent 85 85` and `79 79` stay on `SomaFM Groove Salad`.
- **Severity:** Medium
- **Steps:**
  1. Play any station (foreground or background).
  2. `adb shell input keyevent 85 85` (two presses within about 300 ms). Also `79 79` (HEADSETHOOK).
- **Expected:** pause then resume, or pause only. Never a station change.
- **Actual:** the station changes (Δ index +1, `[Player] seekToNext`). Media3’s default media-button handling treats a PLAY_PAUSE / HEADSETHOOK double-tap as "next". On a steering wheel, a quick double press, a bouncing switch, or BYD delivering one press twice switches the station. Presses 420 ms apart work correctly (pause → play).
- **Evidence:** foreground `Sunshine Live - Techno` (idx 22) → `WDR 2 Rheinland` (idx 23), only `[Activity] KEYCODE_MEDIA_PLAY_PAUSE` DOWN/UP ×2 then `[Player] seekToNext`. Background: idx 20 → 21 for `85 85`, 21 → 22 for `79 79`. `audio-session-report.md` section 3. Fix direction: handle PLAY_PAUSE in the session callback / override media-button handling so a double-tap is not mapped to next.

## [AUDIO] CHANNEL_UP / CHANNEL_DOWN wheel keys do nothing unless the activity window has focus
- **Status: PARTLY FIXED on branch `fix/playback-bugs`.**
  - **Key log open: fixed.** The key log is now an overlay in the activity's own window instead of a `Dialog` window, so keys keep reaching `MainActivity.dispatchKeyEvent`. CHANNEL_UP/DOWN work with it open, and the log shows the real `[Activity]` route. It still closes on Close, Back or a tap outside. Tests: `WheelKeyRouteTest.channel_up_switches_station_while_key_log_dialog_is_open` (enabled, passes) and the new `MainActivityUiTest.key_log_closes_with_a_tap_outside_but_not_on_the_panel`.
  - **App in the background: not fixable inside the app.** Android routes only media keys (`KeyEvent.isMediaSessionKey`: play, pause, next, previous, …) to a background MediaSession. CHANNEL_UP/DOWN go to whichever window has focus, so a background app never receives them. The only way to catch them would be an AccessibilityService with key filtering, which the driver has to enable by hand in Settings; that is a product decision. `channel_up_switches_station_with_the_app_in_background` stays `@Ignore`d as a platform limit. Whether this matters depends on what the BYD wheel actually sends: if it sends MEDIA_NEXT/PREVIOUS (or the `APP_REV_DATA` broadcast), the background route already works. The in-car key log will tell.
- **Severity:** Medium (if the DiLink wheel sends CHANNEL keys; the app maps them explicitly, so the author expects it to)
- **Steps:**
  1. Play a station. Press HOME (or swipe the app from recents, or open the in-app `Key log` dialog).
  2. `adb shell input keyevent 166` and `167`.
- **Expected:** next / previous station, as when the activity is focused.
- **Actual:** nothing happens and nothing is logged. CHANNEL_UP/DOWN are handled only in `MainActivity.dispatchKeyEvent`. They are not media-session keys, so the system never routes them to the MediaSession. MEDIA_NEXT/PREVIOUS (87/88) do work in the background through the session.
- **Side effect:** while the `Key log` dialog is open, the dialog window takes the keys. The `[Activity]` route is never logged and 166 is ignored. The diagnostic screen therefore hides the route it is meant to reveal.
- **Evidence:** background `KEY 166 | before idx=20 | after idx=20`, no KeyLog line. Foreground: `[Activity] KEYCODE_CHANNEL_UP DOWN` → `[Player] seekToNext`. With the dialog open: `87` → only `[Player] seekToNext`; `166` → nothing. `QA scratch folder audio/s3_keylog_dialog_open.xml`.

## [AUDIO] Failed station shows no error state; single-station queue stays silent with a plain Play button
- **Status: FIXED on branch `fix/failure-handling`.**
  - **Status line:** `StreamRecovery` publishes a status line through the MediaSession's session extras, and the mini player shows it in amber in place of "Connecting…" or the song title:
    - `Can't reach the station – retrying (n/3)…` (`n/1` for a station that never answers)
    - `No internet – the station resumes when it's back`
    - `Station unavailable – press Play to try again`
    - It clears as soon as something plays or the station changes.
  - **Play on a failed station:** it now gets a fresh set of retries. `StationSwitchingPlayer.prepare()` reports a user retry, which resets the count and cancels pending timers, and the mini player prepares an idle player before `play()`.
  - **Next / Previous in a one-station queue:** they now start a new attempt (see the next bug).
  - **Tests:**
    - `androidTest/PlaybackStatusUiTest`: retrying → unavailable → Play retries; the status clears when a working station plays.
    - `test/RadioServiceRetryPolicyTest.status_line_reports_retries_then_unavailable_for_a_single_dead_station`
    - `play_on_a_failed_station_gets_a_fresh_set_of_retries` (4 → 8 errors)
    - `offline_status_line_says_waiting_for_internet`
    - Status assertions added to `RadioServicePlaybackTest`.
- **Severity:** Low (UX). The UI is not frozen.
- **Steps:**
  1. Favorites containing one dead URL (test data `http://127.0.0.1:9/dead.mp3`) → tap it.
  2. Wait about 30 s.
- **Expected:** a visible "Station unavailable / Retry" state (or similar).
- **Actual:**
  - During the whole retry cycle the mini player alternates between `Connecting…` and a blank subtitle. The button always reads `Play`, so it looks paused.
  - After the 4th error the session stays in `state=7 error=Source error` and the UI shows only the station name + `Play`.
  - Tapping Play (or wheel `85`) makes exactly one new attempt. The retry counter is not reset because `onIsPlayingChanged(true)` never fires.
  - Next / Previous (`87`, mini-player Next) log `seekToNext` but do nothing (single item, player IDLE).
- **Evidence:** `QA scratch folder audio/s5_single_dead_final.png/.xml`, `s5_dead_midretry.png/.xml`; logcat errors at 14:41:52 / 57 / 04 / 13, then a single retry at 14:42:46 after the Play tap.

## [AUDIO] Next/Previous during an error back-off waits for the stale retry timer
- **Status: FIXED on branch `fix/failure-handling`.** `StationSwitchingPlayer.skip()` now prepares an idle player right after seeking, and every station change or user retry cancels the pending back-off timer (`StreamRecovery.reset`). Test: `test/RadioServiceRetryPolicyTest.next_during_error_back_off_starts_the_new_station_immediately` (no longer `@Ignore`d, passes).
- **Severity:** Low
- **Steps:** queue with a dead first station → wait for the first error (state 7) → press `87` at once.
- **Expected:** the next station starts buffering immediately.
- **Actual:** `StationSwitchingPlayer.skip` only seeks and sets `playWhenReady`. It does not call `prepare()` while the player is IDLE after an error. The new station starts only when the earlier `handler.postDelayed({ exo.prepare() }, 2000L * retries)` fires: BUFFERING +1.8 s, PLAYING +2.7 s here; up to 6 s in the 3rd back-off window. In a single-item queue there is no pending timer, so it never starts (see above). The pending callbacks are also never cancelled on a station change.
- **Evidence:** `14:43:30.070 error` → `14:43:30.378 [Player] seekToNext` → `Հանրային ռադիո` state 6 at +1.8 s, state 3 at +2.7 s.

## [AUDIO] BYD APP_REV_DATA frames with an unexpected payload are dropped without any KeyLog entry
- **Status: FIXED on branch `fix/failure-handling`.** `BydWheelKeyReceiver` now logs every payload that is not a `byte[] [4, 1, code]` wheel-key frame as `[BYD] unrecognised: …`, with its type and contents (`byte[]` hex, `int[]`, `long[]`, `String`, other, or the extra names when there is no `list` extra). It still never acts on them.
  - **Flood protection:** the head unit may broadcast other data constantly, so each distinct payload is logged once, up to 50, then a single "not logging any further ones" line. Wheel-key frames are always logged, so they can't be pushed out of the 100-line key log.
  - **Manual check:** step 2's `am broadcast -a APP_REV_DATA` commands (`--eia`, `--ela`, `--es`, `--ei`, no `list`) now each show one line in the key log; a repeated `int[]` frame is not logged twice; no station change.
  - **Tests:** `test/BydWheelKeyReceiverTest.every_app_rev_data_frame_is_logged` (no longer `@Ignore`d, passes), plus new tests for de-duplication and the 50-payload cap with a wheel key after it. The three tests that asserted "ignored silently" now expect a single log line and no action.
- **Severity:** Low (diagnostics)
- **Steps:** `adb shell am broadcast -a APP_REV_DATA --eia list 4,1,3` (also `--ela`, `--es`, `--ei`, a short `4,1`, wrong group `5,1,3`).
- **Expected:** per the class comment ("every frame is logged to KeyLog"), each received broadcast shows up in the Key log, so the real BYD format can be learned in the car.
- **Actual:**
  - Delivered (the receiver is registered and exported) but silently ignored: no KeyLog line, no action.
  - `onReceive` returns before logging if `list` is not a `ByteArray` or the frame is not group 4 / sub 1. If the head unit sends `int[]`, a different extra name, or another group, the in-car log shows nothing.
  - The receiver is exported with no sender permission, so any app can skip stations. This is probably needed for BYD, but worth noting.
  - The positive `byte[]` path cannot be delivered with `am` (it has no byte-array extra). It needs a unit or instrumented test.
- **Evidence:** `dumpsys activity broadcasts` (`Action: "APP_REV_DATA"` → dev.wheelradio, historical `BroadcastRecord{… APP_REV_DATA}`); before/after state unchanged; `logcat -s WheelRadio` empty.

## [AUDIO] Holding a wheel key in the background repeats the skip (session route ignores auto-repeat)
- **Status: FIXED on branch `fix/playback-bugs`.** `RadioService.onMediaButtonEvent` consumes every auto-repeat DOWN (`repeatCount > 0`), the same rule `MainActivity.dispatchKeyEvent` applies, and logs `[Session] <key> held, repeats ignored` once per hold. Test: `WheelKeyRouteTest.holding_media_next_in_background_switches_one_station` (enabled, passes; a 2 s hold now moves exactly one station). Manual: background `input keyevent --longpress 87` moved exactly one station.
- **Severity:** Low (partly inferred)
- **Steps:** app in background → `adb shell input keyevent --longpress 87`.
- **Expected:** one station per press, as the Activity route does (`repeatCount == 0` check).
- **Actual:** the MediaSession route forwards the auto-repeat DOWN to `seekToNext`. Here: `[Player] seekToNext` + `[Player] seekToNext ignored (duplicate within 400ms)`, so only the debounce prevented a 2nd skip. A real hold (repeats every 50 ms after 500 ms) would skip about one station per 400 ms held [S]. A true hold cannot be simulated on this emulator (there is no key input device).
- **Evidence:** `audio-session-report.md` section 3, `--longpress 87` row.
- **[TEST] Verified by test-writer (step 3)** — now [V], no longer inferred. `WheelKeyRouteTest.holding_media_next_in_background_switches_one_station` injects a real 2 s hold through `UiAutomation.injectInputEvent` (DOWN, then auto-repeat DOWNs every 50 ms after 500 ms, then UP) with the app behind HOME. Result: **Δ index = 2** (expected 1). The same hold with the activity in front gives Δ = 1 (`holding_media_next_in_foreground_switches_one_station`, passes), because `dispatchKeyEvent` checks `repeatCount == 0`. A longer hold costs more stations.

## [TEST] Regression tests for the bugs above (step 3: test-writer)
- **Severity:** n/a (tracking note, not a new defect)
- Each confirmed bug that can be reproduced hermetically now has a test that asserts the **expected** behaviour. The test is marked `@Ignore("Known bug <ID> ...")` so the suite stays green while the bug is open. Before ignoring, each test was run once without `@Ignore` and **failed on the bug assertion** (2026-11-21, emulator-5554). Remove the `@Ignore` when the bug is fixed.

| Bug | Test | Observed failure when un-ignored |
|---|---|---|
| U7 offline queue walk (**fixed**, test now enabled) | `androidTest/RadioServicePlaybackTest.offline_outage_does_not_walk_through_the_queue` (Wi-Fi + data off via `svc`, local fake stream refusing connections, 60 s) | Failed with `expected: 0 but was: 1` before the fix; passes on `fix/playback-bugs`. |
| U8 mini-player heart description (**fixed**, test now enabled) | `androidTest/MiniPlayerAndShuffleTest.mini_player_heart_exposes_its_state` | Failed with no node `Remove from favorites` (label stayed `Favorite`) before the fix; passes on `fix/failure-handling`. |
| [AUDIO] Double Play/Pause skips (**fixed**, test now enabled) | `androidTest/WheelKeyRouteTest.double_play_pause_never_switches_station` | Failed with `expected: qa:ok:1 but was: qa:ok:2` before the fix; passes on `fix/playback-bugs`. |
| [AUDIO] CHANNEL_UP/DOWN with key log open (**fixed**, test now enabled) | `WheelKeyRouteTest.channel_up_switches_station_while_key_log_dialog_is_open` | Failed with no switch within 5 s before the fix; passes on `fix/playback-bugs`. |
| [AUDIO] CHANNEL_UP/DOWN in background (**platform limit**, stays ignored) | `WheelKeyRouteTest.channel_up_switches_station_with_the_app_in_background` | No switch within 5 s; Android never routes these keys to a background app. |
| [AUDIO] Hold repeats skip in background (**fixed**, test now enabled) | `WheelKeyRouteTest.holding_media_next_in_background_switches_one_station` | Failed with `expected: 1 but was: 2` before the fix; passes on `fix/playback-bugs`. |
| [AUDIO] Next during back-off waits for stale timer (**fixed**, test now enabled) | `test/RadioServiceRetryPolicyTest.next_during_error_back_off_starts_the_new_station_immediately` (Robolectric, fake clock) | Failed with `playbackState` staying `STATE_IDLE` (1) after `seekToNext()` before the fix; passes on `fix/failure-handling`. |
| [AUDIO] APP_REV_DATA frames dropped without KeyLog (**fixed**, test now enabled) | `test/BydWheelKeyReceiverTest.every_app_rev_data_frame_is_logged` | Failed with 0 KeyLog lines for an `int[]` and a group-5 frame (expected 2) before the fix; passes on `fix/failure-handling`. |

Not covered by an automated test:
- U1–U6 and U9 need the live Radio Browser directory. `RadioBrowser` is an `object` with hard-coded hosts, so it cannot be stubbed without a production seam.
- The ~9 min hang on a host that never answers (`SocketPolicy.NO_RESPONSE`) would take minutes per run.
- Dead curated URLs are content: they are checked by the network probe in step 2, never in tests.

Positive path verified for the first time: a real `byte[]` `APP_REV_DATA` frame `[4,1,0x03]` switches exactly one station, both in Robolectric (`RadioServiceRetryPolicyTest.byd_next_frame_switches_the_service_player_once`) and on the emulator through an in-process `sendBroadcast` (`WheelKeyRouteTest.byd_app_rev_data_next_frame_switches_one_station`).

## [AUDIO] "System UI keeps stopping" while a station with a 320 px wide logo plays — FIXED
- **Severity:** High (on a 1920x1080 Android 10 head unit the system UI crash-loops for as long as the station is the active media session).
- **Steps:** on `BYD_DiLink_API29` (1920x1080), play Radio Marshall (Armenia, logo `radiomarshall.am/images/logo.png`, 320x87).
- **Expected:** the station plays; the system UI is unaffected.
- **Actual:** "System UI keeps stopping" about every 3 s. `logcat -b crash`: `IllegalArgumentException: cannot use a recycled source in createBitmap` at `com.android.systemui.statusbar.MediaArtworkProcessor.processArtwork(MediaArtworkProcessor.kt:54)`.
- **Cause:** an Android 10 SystemUI bug. It scales session artwork so the longer side is `max(screenW, screenH) / 6` (320 px here). When the artwork already has that size, `createScaledBitmap` returns the artwork itself, SystemUI recycles it, and the next pass crashes. Any station logo with a longer side of exactly 320 px triggers it.
- **Fix:** `SystemUiSafeBitmapLoader` (session bitmap loader) scales such artwork up by 1 px, so SystemUI always works on a copy. Verified on the emulator: 0 SystemUI crashes in 45 s with Radio Marshall playing (about 15 before). Unit tests: `SystemUiSafeBitmapLoaderTest`.

## [AUDIO] Bluetooth tab shows "Nothing playing" while the car's Bluetooth Music plays the phone (BYD Yuan Plus)
- **Severity:** High (the Bluetooth tab and wheel-to-Bluetooth routing don't work on the real car).
- **Steps:** on a BYD Yuan Plus (DiLink, Android 10), play music from a phone through the car's own Bluetooth Music app, then open Wheel Radio → Bluetooth.
- **Expected:** the phone's song (title, artist, art) with working play / pause / next / previous.
- **Actual:** "From your phone · Bluetooth (AVRCP)", "Nothing playing". "Open the car's Bluetooth music" offered `BT Phone · com.byd.bluetoothcall`.
- **Cause:** the AOSP AVRCP controller service (`com.android.bluetooth`) accepts the connection on DiLink but stays empty, because BYD's own app plays Bluetooth. `BluetoothBridge` stopped there and never looked at other media sessions. The car-app finder scored "bluetooth" in `bluetoothcall` as a match and kept one activity per package.
- **Fix (0.5.3, still to be confirmed in the car):** `BluetoothBridge` watches the AVRCP service and every other app's media session at once and follows the one that is playing (or has a song). The tab asks for notification access when that is what hides the sessions. The finder drops call / phone apps, prefers "Bluetooth Music", and keeps separate activities. Unit test: `CarBluetoothAppTest`.
- **Evidence still needed:** the key log's `[BT] media sessions: …` and `[BT] using …` lines from the car.
- **Car test, 2026-11-24 (build 0.5.2, before the fix; key-log text `connected to AVRCP controller service` and BT Phone listed first):** the tab said "Nothing playing". Opening **Media Center (`com.byd.mediacenter`)** from the list switched the car to its Bluetooth source, and back in Wheel Radio the **AVRCP** source showed the song ("Perpetual Motion · LukHash · Better Than Reality") with working controls and "Wheel buttons control Bluetooth music". So the AVRCP service is not always empty on DiLink. It fills once Media Center makes Bluetooth the active source. Kuwo (`cn.kuwo.kwmusiccar`) and KuGou (`com.kugou.android.auto`) are online-music apps, not Bluetooth players.
- **Follow-up for 0.5.3:** `carAppScore` gave Media Center, Kuwo and KuGou the same score (2, "music"/"media"), so the order followed the launcher and Kuwo could come first. **Fixed:** `com.byd.mediacenter` / "Media Center" now scores 0 (`CarBluetoothAppTest.byd_media_center_comes_before_online_music_apps`).
- **Also reported from the car (0.5.2):** the bottom bar kept showing the paused radio station while Bluetooth played, the big player never showed Bluetooth, and there was no cover art (only "BT"). **Fixed in 0.5.3:** the mini player and big player follow Bluetooth whenever it is the chosen source (`BluetoothBridge.inUse`), with a source icon (radio / music / Bluetooth) in front of the title. For covers, Android 10's AVRCP controller has no cover art (cover art arrived in Android 11), so `BluetoothBridge` now uses any picture or picture link in the session and otherwise takes the cover from another app's session playing the same title (e.g. Media Center, with notification access). It logs `[BT] song "…" from …, cover: …` for each song. Whether Media Center publishes the cover still has to be confirmed in the car.
- **Without opening Media Center (0.5.3, still to be confirmed in the car):** Play on the Bluetooth tab, the mini player, the wheel's play key, and the app start after Bluetooth was the last source now run `BluetoothBridge.activate()`. It stops as soon as Bluetooth plays: (1) Play via the AVRCP controller, (2) Play on the car player's media session, (3) Play through the car player's MediaBrowserService, (4) only while Wheel Radio is in front: open Media Center and come back after 2 s. Each step logs `[BT] step n/4: …`, and the result is `Bluetooth plays: step n worked` or `still silent`. Settings → Show wheel button log → **Bluetooth diagnostics** logs the Bluetooth profile states, every media session (state, actions, metadata keys), every MediaBrowserService and Media Center's exported components. Verified on the emulator (no Bluetooth there): steps 1–3 report "not available", and step 4's open-and-return worked with a stand-in player, then was limited to real car Bluetooth players.

## [AUDIO] Ռադիո Ջազ (am:16) fails with ERROR_CODE_IO_BAD_HTTP_STATUS on the car — fixed
- **Severity:** Medium (one curated station; recovery retries, then skips).
- **Steps:** BYD Yuan Plus, Radio → Armenia → Ռադիո Ջազ.
- **Expected:** the station plays.
- **Actual:** the mini player stays on "Connecting…"; the key log shows `[Player] error: ERROR_CODE_IO_BAD_HTTP_STATUS` (12:04:28 and 12:04:48).
- **Evidence:** `http://am.radioaurora.am:8010/jz` from `stations_am.json`. The server answers with a non-2xx status. From the dev PC the host didn't answer at all within 10 s, so the station is down or geo-restricted. This needs a new URL; it's content, not a code fix.
- **Fix (2026-11-24):** `https://de.auroramedia.am/jazz.mp3`, the same Aurora Media server as Ավտոռադիո and Kiss FM (200 `audio/mpeg`, 256 kbps). It is the stream of the directory's "Jazz FM 106.9 Yerevan Radio" entry, so the merge now drops that duplicate row from the Armenia list.

## [AUDIO] After an app restart, the first wheel Next goes to the radio while the phone plays over Bluetooth (BYD Yuan Plus)
- **Severity:** High (the wheel switches the car from the phone's music to a radio station).
- **Steps:** play the phone through the car's Media Center and Wheel Radio's Bluetooth tab (wheel buttons control Bluetooth). Let Wheel Radio's process restart (seen in the car between 19:02 and 19:03:51; cause unknown, possibly a system kill while Media Center was in front). Press wheel Next.
- **Expected:** the phone skips to the next song.
- **Actual:** key log `19:04:01.629 [Activity] KEYCODE_MEDIA_NEXT DOWN scan=270 src=0x101` → `[Player] seekToNext`. Wheel Radio started the next radio station. At 19:04:40 the Bluetooth tab showed "Nothing playing" again.
- **Cause:** `BluetoothBridge.active` and the chosen source live only in memory, so they reset with the process. After the restart the AVRCP service had connected (19:03:51) but reported no playing song, so `handle()` returned false and the key fell through to the radio. Starting the radio probably also took audio focus from Media Center, which pauses the phone.
- **Evidence:** car photos of the key log, 2026-11-24 19:03:51–19:04:27. The log starts at 19:03:51 because `KeyLog` is in memory only.
- **Fix (0.5.3; confirmed in the car with 0.5.5 on 2026-12-03, including wheel Next/Previous after a restart, see "Car test 0.5.5" below):** `BluetoothBridge.active` is saved (`bt_active` in the `radio` prefs) and restored on start. When Bluetooth was the last source, `RadioService` doesn't auto-play the radio (`[Player] Bluetooth was the last source: not starting the radio`). Media-button keys that reach the session go to Bluetooth while it is the source, like the activity and BYD routes. Playing any station clears the flag. The open tab was already remembered (`last_tab`). Verified on the emulator: Bluetooth tab and no auto-play after a restart with `bt_active=true`; the flag clears when the radio plays.

## [AUDIO] Ավտոռադիո (am:01) returns HTTP 404 — fixed
- **Severity:** Medium (a curated station near the top of the Armenia list; recovery retries 4 times over ~22 s, then skips).
- **Steps:** BYD Yuan Plus, wheel Next from Հանրային ռադիո (am:00).
- **Expected:** Ավտոռադիո plays.
- **Actual:** `[Player] error: ERROR_CODE_IO_BAD_HTTP_STATUS` at 19:04:05, 19:04:11, 19:04:18 and 19:04:27, then `station unavailable, skipping to the next one`, landing on Իմ Ռադիո (am:02).
- **Evidence:** `https://de.auroramedia.am/autoradio.mp3` from `stations_am.json` returns **404** from the dev PC too. The same host still serves `aurora.mp3` and `kissfm.mp3` (206), so the Avtoradio mount was renamed or removed. This needs a new URL. It is a content fix, not a code fix.
- **Fix:** the mount is `https://de.auroramedia.am/autoradio` (no `.mp3`), which answers 206 `audio/mpeg`. Verified on the emulator: Armenia → Ավտոռադիո plays.
- **Logging gap (fixed):** the player error line now names the station and the HTTP status, e.g. `[Player] error: ERROR_CODE_IO_BAD_HTTP_STATUS HTTP 404 on "Ավտոռադիո"`.

## [AUDIO] Armenian stream check, 2026-11-24: Ռադիո Ազալիա and Ռադիո Վեմ are dead at the source
- **Method:** every stream in `stations_am.json` (46) and every Armenian Radio Browser station not already in it (6) was read for 8 s with the player's user agent, recording the HTTP status, the content type and the bytes received.
- **Result:** 48 of 52 streamed audio. Failures:
  - **Ռադիո Ազալիա (am:07)** `https://stream-153.zeno.fm/s865660v7hhvv`: HTTP **401**, also through `stream.zeno.fm` and with a browser user agent. The station's other known page (radioazalia.microwav.fm) no longer resolves. No current stream found.
  - **Ռադիո Վեմ (am:25)** `https://eu1.stream4cast.com/proxy/vemradio/stream`: HTTP **404** on eu, eu1 and eu2. vem.am's own web player uses the same URL, so the station's stream is down at the source. Re-check later before replacing it.
  - **Ռադիո Ջազ (am:16)**: no answer from the old host. Fixed, see above.
  - **Voice of Van (am:40)**: false alarm. It is a SHOUTcast v1 server (`ICY 200 OK`, `audio/mpeg`, 32 kbps). curl rejects that old reply without `--http0.9`, but the app plays it (verified on the emulator).
- **Impact:** a dead station costs the driver about 22 s (4 tries) before the player skips it, every time it comes up in the list.
- **Resolved:** am:07 and am:25 were removed from `stations_am.json` (44 stations now). The other ids keep their numbers, because favorites and the saved queue refer to stations by id. If either station comes back, add it again under a new id (am:46 and up).

## [AUDIO] Car test 0.5.3 (BYD Yuan Plus, 2026-11-25): Bluetooth tab and big-player issues — fixed in 0.5.4
- **Severity:** High (Bluetooth start and coming back to the app are unreliable in the car).
- **Evidence:** car photos of the key log and Bluetooth diagnostics, 20:05–20:07. Phone over AVRCP: `actions=0x244037`, metadata `ALBUM,ARTIST,DURATION,GENRE,NUM_TRACKS,TITLE,TRACK_NUMBER`. Media Center (`com.byd.mediacenter`) exports no MediaBrowserService, and notification access is MISSING.
1. **"Open settings" shows BYD's "Multimedia system does not support this operation."** DiLink refuses the system notification-access page. The connected layout's text also ended in "run this once over ADB:" without showing the command.
   **Fix:** both layouts always show the ADB command. When `com.byd.mediacenter` is installed, the Settings button is hidden and the text says the car doesn't open that page (`bt_setup_text_adb`, EN/RU/HY).
2. **Opening the Bluetooth tab doesn't start Bluetooth.** The tab only refreshed, and the radio kept playing.
   **Fix:** a tap on the tab runs `BluetoothBridge.onTabOpened`: it pauses the radio and calls `activate()`. It skips this only when Bluetooth reports no phone (A2DP sink, AVRCP controller and HFP client all disconnected), so the radio isn't stopped for nothing.
3. **Media Center sometimes had too little time** (fixed 2 s before coming back).
   **Fix:** step 4 now returns once Bluetooth plays, but not before 3 s, and at the latest after 5 s (`timeToReturn`, `CarBluetoothAppTest`).
4. **Sometimes Wheel Radio doesn't come back from Media Center.**
   **Cause:** Android 10 blocks background activity starts unless the app's *own* activity started or finished in the last 10 s. Opening Media Center didn't count. The return worked only within ~10 s of opening Wheel Radio (the auto-start after launch), and silently failed for a Play pressed later. Reproduced on the emulator with a stand-in "Bluetooth Music" app and 0.5.3: Play 15 s after launch, the key log says `back to Wheel Radio`, the stand-in stays in front, and logcat shows `ActivityTaskManager: Background activity start [callingPackage: dev.wheelradio … isCallingUidForeground: false …]`.
   **Fix:** Media Center is opened through `CarPlayerLauncher`, an invisible activity of ours that starts and finishes at once, which restarts that window. Same emulator run with 0.5.4: back after 5.1 s. The key log now also says `Android blocked the return` if it ever still happens.
5. **Tapping the timeline doesn't seek on Bluetooth.** This is not fixable from the head unit. AVRCP has no "go to position" command, and the phone's session offers no seek or fast-forward (`0x244037` = stop, pause, play, previous, next, prepare, repeat, shuffle).
   **Fix:** for a source without `ACTION_SEEK_TO`, the big player shows a read-only progress bar instead of a slider that jumps back (`BluetoothBridge.canSeek`, `CarBluetoothAppTest.phone_over_avrcp_cannot_seek`).
6. **Back on the big player returns to the list, then the big player is back after 1 s.**
   **Cause:** Back is a key, not a touch, so the idle time wasn't restarted and the 1 s idle check reopened it at once.
   **Fix:** closing the big player restarts the idle time (`AppModel.bigPlayer`, `AppModelTest.closing_the_big_player_restarts_the_idle_time`). Emulator: the list is still shown 4 s after Back, and the big player comes back only after the full 12 s.
7. **No cover for Bluetooth songs; Media Center shows one.** Android 10's AVRCP controller passes only text. In the car the metadata keys were `ALBUM,ARTIST,DURATION,GENRE,NUM_TRACKS,TITLE,TRACK_NUMBER`, and the key log said `cover: none`. Bluetooth cover art (AVRCP BIP) came with Android 11, and Media Center gets its covers through BYD's own stack, which apps can't reach. Borrowing the cover from Media Center's media session needs notification access, and the car has none.
   **Fix:** when there is no other cover, `CoverSearch` looks the song up on the iTunes Search API, then Deezer (no key needed). A result counts only if title and artist match, and one from the same album wins. A cover from the phone or Media Center still replaces the online one. Settings → Playback → "Find Bluetooth song covers online" (on by default) turns it off. The key log says `cover for "…" found online (iTunes|Deezer)` or `no cover online for …`. Tests: `CoverSearchTest` (recorded response shapes, no network) and `AppSettingsTest`.
   **Car photo, 2026-11-24:** Media Center shows the real cover for a Spotify song from a Pixel 7 Pro ("Perpetual Motion · LukHash", album *Better Than Reality*), so BYD's own Bluetooth stack does receive pictures. The iTunes lookup returns that same album cover. **Next step:** Bluetooth diagnostics now connect to Media Center's exported `com.byd.music.data.AudioDataService` (no permission). They log its interface, its methods, the fields of its data classes and callbacks (read from Media Center's own classes), and the protection level of the permission on `.main.MediaService`. On the emulator this was checked against a stand-in service. A car run shows whether Wheel Radio can take the cover straight from Media Center.
- **Still to confirm in the car:** items 1–4 and 7. In particular, whether Media Center keeps the Bluetooth source when we come back after 3 s. **Update:** items 2, 3, 4, 5 and 7 were confirmed in the car on 2026-12-02. See the next entry.

## [AUDIO] Car test 0.5.4 (BYD Yuan Plus, 2026-12-02): Bluetooth start, return and online covers work
- **Severity:** n/a (verification of the 0.5.4 fixes above)
- **Evidence:** car photos of the Bluetooth tab, the big player, the key log and Bluetooth diagnostics, 21:56–22:00. The phone plays over AVRCP (`com.android.bluetooth [playing] actions=0x244037`, metadata `ALBUM,ARTIST,DURATION,GENRE,NUM_TRACKS,TITLE,TRACK_NUMBER`).
- **Confirmed:**
  - **Item 2, Bluetooth tab starts Bluetooth:** opening the tab switches to the car's Bluetooth player, waits until Bluetooth plays, and comes back to Wheel Radio on its own. The tab then shows "From your phone · Bluetooth (AVRCP)" with the song and "Wheel buttons control Bluetooth music."
  - **Item 3, Media Center timing:** Media Center keeps the Bluetooth source after the return. The phone keeps playing.
  - **Item 7, online covers:** `21:58:53.694 [BT] song "Keep Talking" from com.android.bluetooth, cover: none, looking online` → `21:58:55.669 [BT] cover for "Keep Talking" found online (iTunes)`, about 2 s later. The correct album cover ("Still Got The Blues", Gary Moore) shows on the Bluetooth tab, the mini player (with the Bluetooth icon) and the big player.
  - **Item 5, timeline:** the big player shows a progress bar (00:22 / 06:10) for the Bluetooth song.
  - **Item 4, return from Media Center:** Wheel Radio comes back to the front after Media Center starts Bluetooth. The tester counts it as working.
- **Not checked:** item 1 (the ADB command on the notification-access screen; the Settings button hidden on BYD). The restart-then-wheel-Next case (see "After an app restart, …" above) was also not checked.
- **Media Center's `AudioDataService` (diagnostics result):** `com.byd.music.data.AudioDataService` binds without a permission (`connected, interface com.byd.mediacenter.api.IAudioDataService`). Its interface has 2 methods, `registerAudioDataListener(IAudioDataListener)` and `unregisterAudioDataListener(IAudioDataListener)`. `com.byd.mediacenter.api.IAudioDataListener` has 1 method, `onAudioDataChanged(byte[])`. `.main.MediaService` is guarded by `com.byd.mediacenter.STARTSERVER`, which is **signature** (BYD apps only). Media Center 1.0 also exports `.main.MediaActivity`, `.radio.view.RadioActivity`, `.music.view.BTMusicActivity` and the receiver `.MediaReceiver`.
  **Next step:** register a listener and log what `onAudioDataChanged` delivers (size and first bytes) while a Bluetooth song plays. The `byte[]` might be audio samples (for a visualiser) rather than song data with a cover. The name doesn't say which.
- **Key log noise (not a bug):** the bursts of `[Activity] KEYCODE_DEL DOWN/UP scan=0 src=0x101` at 21:58:19 and 21:58:33, about 50 ms apart, were the tester deleting text in the search box with the on-screen keyboard. The key log records every key the activity sees, keyboard keys included.

## [AUDIO] Car test 0.5.5 (BYD Yuan Plus, 2026-12-03): restart with Bluetooth as the last source, search and offline work
- **Severity:** n/a (checks of the 0.5.5 changes and the 0.5.3 restart fix)
- **Evidence:** 5 car photos of the key log and Bluetooth diagnostics, 21:13–21:14. Head unit: Android 10 (API 29), Qualcomm trinket, arm64, `com.byd.mediacenter` 1.0.
- **Tester:** "everything is good". Search works properly (word search, search over an open country, the keyboard's Search key). With no internet, the Armenian stations are shown. Wheel Next and Previous work perfectly, also after the restart. There are no photos of those screens.
- **Restart with Bluetooth as the last source: confirmed.** The key log starts at app start (`21:12:12.103`, it is kept in memory only): `[BT] Bluetooth was the last source` → `[Player] Bluetooth was the last source: not starting the radio` (`21:12:13.821`). The radio did not start, and Bluetooth was brought back:
  - `21:12:14.082 AVRCP controller service connected` → `using Bluetooth (AVRCP) (com.android.bluetooth) [state 7]`. State 7 is `STATE_ERROR`: right after the start, the phone's AVRCP session was in an error state and not playing.
  - Step 1 (play via AVRCP, `21:12:14.675`) did not start Bluetooth within 3 s. Steps 2 and 3 were "not available". Step 4 opened Media Center (`21:12:17.839`) and returned to Wheel Radio after 5.0 s, with Bluetooth playing (`21:12:22.920`). The log then shows `Bluetooth plays: step 4 worked`.
  - Online covers: "Have a Cigar" took 2.1 s and "Maneater" took 0.6 s, both from iTunes.
  - **Wheel Next/Previous after the restart:** the tester confirmed they work (they control the phone, not the radio). No key press was in the photographed part of the log.
- **Observations (no action needed yet):**
  - `[Player] Bluetooth was the last source: not starting the radio` appears a second time at `21:12:23.253`, just after the return from Media Center. The line is written in `RadioService.onCreate`, and the earlier lines are still in the in-memory log, so the process kept running and only the service was recreated. A `MediaSessionService` that plays nothing is not in the foreground, so it stopped once the activity left the front and came back with it. This is harmless here (`BluetoothBridge.start` runs again). While it lasts, though, the app has no media session in the background.
  - Diagnostics list `AVRCP controller off` among the profile states (`getProfileConnectionState(12)`), but the AVRCP controller service is connected and playing ("Maneater", actions `0x244037`). On this car, profile 12 is not a reliable phone-connected signal. `onTabOpened` still works because A2DP sink and HFP client both read `connected`.
  - Notification access is still `MISSING`, so other apps' media sessions are hidden and covers come only from the online lookup. Everything works without it, so granting it stays optional. It could let step 2 start Bluetooth without showing Media Center, give covers offline, and let the app follow Kuwo or KuGou. Item 1 of 0.5.4 (the ADB command shown, the Settings button hidden) was not photographed.
  - Media Center `AudioDataService`: same result as 0.5.4 (binds without a permission; `IAudioDataListener.onAudioDataChanged(byte[])`; `.main.MediaService` needs the signature permission `STARTSERVER`). Registering a listener needs a code change first.
- **Still not checked:** which key codes the wheel sends with the app in the background (CHANNEL_UP/DOWN vs. MEDIA_NEXT/PREVIOUS; see the CHANNEL_UP/DOWN entry above).

## [AUDIO] RadioService stopped while Media Center was in front — fixed in 0.5.6
- **Severity:** Low (seen in the 0.5.5 car log; no wrong behaviour reported)
- **Evidence:** the 0.5.5 car log has `[Player] Bluetooth was the last source: not starting the radio` twice (21:12:13.821 and 21:12:23.253). The process kept running, but `RadioService` was destroyed and created again while Media Center was in front. A `MediaSessionService` that plays nothing lives only while a controller is bound, and `MainActivity` released its `MediaController` in `onStop`.
- **Fix (`feature/settings`, 0.5.6):** `MainActivity` keeps the controller from `onCreate` to `onDestroy`, and connects again in `onStart` if the service went away (`onDisconnected`). The session and the BYD `APP_REV_DATA` receiver now stay up while another app is in front. Emulator: pause, Settings in front for 75 s, `dumpsys activity services` still shows the `RadioService` record created at launch. Back in the app it is the same record, and Play resumes. Instrumented suite: 62 tests, 0 failures, 1 skipped (the known CHANNEL_UP background limit).
- **Still to check in the car:** the second "not starting the radio" line should be gone after Bluetooth starts through Media Center.

## [AUDIO] Media Center `AudioDataService`: listener added to Bluetooth diagnostics (0.5.6)
- **What:** Bluetooth diagnostics now register a listener on `com.byd.music.data.AudioDataService` for 30 s and log the first 6 `onAudioDataChanged(byte[])` calls (size, first 32 bytes in hex, readable text), then a total: `audio data: N calls, M bytes in 30 s`. The transaction codes are read from Media Center's own `IAudioDataService$Stub` / `IAudioDataListener$Stub` classes. Nothing acts on the data. Test: `test/MediaCenterAudioDataTest` (stand-in service; codes from fake stubs).
- **To do in the car:** play a song from the phone over Bluetooth, open Settings → Show wheel button log → Bluetooth diagnostics, wait 30 s, and photograph the `audio data` lines. Readable title text, or a large picture-sized call, would mean the cover can come from Media Center. Many small calls of numbers would mean audio samples for a visualiser.

## [AUDIO] Car test 0.5.7 (BYD Yuan Plus, 2026-12-13): wheel keys, home-screen strip and Bluetooth start work
- **Severity:** n/a (checks of the 0.5.7 changes)
- **Evidence:** 4 car photos, car clock 09:53–11:02: BYD home screen, the wheel button log (Keys and Bluetooth filters), and BYD's notification panel. "Version 0.5.7" is shown under the log.
- **Confirmed:**
  - **Wheel keys in front:** the wheel sends `KEYCODE_MEDIA_NEXT` (scan 270) and `KEYCODE_MEDIA_PREVIOUS` (scan 268), `src=0x101`, to the activity, and each press goes to the phone (`[BT] wheel NEXT -> Bluetooth`, `[BT] wheel PREVIOUS -> Bluetooth`). The song changed each time ("Behind Blue Eyes" → … → "Driver's Seat").
  - **Home-screen media strip:** at 09:53 the strip shows "Music · Driver's Seat" while the phone plays over Bluetooth. In 0.5.6 it showed the paused radio. The label is "Music", not "Wheel Radio", so the strip may be following Media Center rather than `BluetoothMediaSession`. The driver sees the right song either way.
  - **Bluetooth tab starts Bluetooth, with the 1 s AVRCP wait:** `09:54:30.611` tab opened → step 1 AVRCP (`30.629`) → steps 2 and 3 not available (`31.63`, after 1 s instead of 3 s) → step 4 opens Bluetooth Music (`com.byd.mediacenter/.music.view.BTMusicActivity`, not the list and not the FM radio) at `31.791` → back to Wheel Radio after 5.0 s, Bluetooth still silent (`36.883`) → song "Driver's Seat" (`37.471`) → `Bluetooth plays: step 4 worked` (`39.804`). From the tab tap to playback took 9.2 s (11 s in 0.5.6).
  - **Radio notification:** BYD's notification panel shows Wheel Radio's media notification ("Relax FM Instrumental", "The Russian Federation · instrumental", the station logo, ⏮ ⏸ ⏭). BYD writes its age as "0minute ago".
- **Observations (no action needed yet):**
  - The phone started 2.9 s after Wheel Radio came back from Media Center. Media Center kept the Bluetooth source, so returning at the 5 s limit was fine. If it starts failing, the limit (`CAR_APP_MAX_WAIT_MS`) could go up to about 8 s.
  - The log shows `home-screen media: back to the player` / `showing Bluetooth` twice between 09:54:26 and 09:54:30. This was a bug, fixed in 0.5.8: see "Bluetooth tab opened right after picking a station" at the top.
  - The home screen shows a plain "Wheel Radio" card from BYD's launcher, without the 0.5.7 widget's buttons. It is not known yet whether BYD's launcher can hold Android widgets.
- **Folder browser:** the tester reports that Choose folder (the app's own folder browser) works perfectly with a folder on a USB stick. There is no photo.
- **Not checked (no photos):** the second `not starting the radio` line being gone after Media Center (0.5.6 service fix); the online cover lines (the Covers filter is off); Media Center `AudioDataService` diagnostics (`audio data: …`); wheel keys with the app in the background.
