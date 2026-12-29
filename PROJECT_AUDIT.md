# My Saga: project audit

Audited: 30 December 2026 (Malaysia time), commit `8de57c3`, app 0.10.0, simulator 0.10.1.
Method: reading the source, building, running the tests, one small experiment with the real `DrivingPolicy` class, and looking at earlier preview pictures. **No phone, car, Windows computer or real Android Auto was used for this audit.** No application code was changed.

How sure each statement is:
- **Verified**: seen in the code, or reproduced here.
- **Suspected**: the code allows it, but nobody has seen it happen.
- **Design**: an opinion or proposal.
- **Owner reported**: seen by the owner on a phone or in the car.

Paths without a prefix are below `app/src/main/kotlin/dev/caraalink/`.

> **Update:** S1, S2 and S3 were changed after this audit, on the branch `develop` (140 Kotlin tests pass). The owner decided S3: the setting is now "Unlock while moving" and unlocks everything except video. They still need a try in the simulator and on a real drive. R1 (no picture after a failed encoder start) and most of R2 are fixed in 0.11.0 (`link/EncoderKeeper.kt`), tested with an encoder that fails on purpose. The text below describes the code before these changes.

## Summary

- The app builds, and all 140 automatic tests pass. The base is good: clear pipeline, careful protocol comments, bounded queues, sensible retry limits.
- One safety gap needs fixing before new features: **when the GPS goes quiet, the driving lock can stay open** (S1, S2).
- A few lifecycle gaps can lose the picture or leave resources behind in rare cases (R1, R2).
- Most features since 0.5.0 have not been confirmed in the car.
- The repository has no separate work branch.

---

## 1. Project overview

My Saga (`app.mysaga`) is an Android app that shows Android Auto on the original screen of a Proton Saga MC2 Premium S. The screen only has CarbitLink / EasyConnection. The phone plays two parts at once:
1. towards the car: the EasyConnection phone app,
2. towards Android Auto on the same phone: a car ("head unit").

It decodes Android Auto's video, draws its own home screen over it, encodes the result again and sends it by USB. It descends from CarAALink, AA Bridge and Saga Auto (GPL-3.0).

## 2. Verified project configuration

| Item | Value | Source |
|---|---|---|
| Application id / namespace | `app.mysaga` / `dev.caraalink` | `app/build.gradle.kts` |
| Version | 0.10.0 (12) | same |
| SDK | min 29, target 34, compile 34 | same |
| Java target | 17 (built here with JDK 21) | same |
| Gradle / AGP / Kotlin | 8.9 / 8.5.2 / 1.9.24 | wrapper, `build.gradle.kts` |
| Compose compiler / BOM | 1.5.14 / 2024.06.00 | `app/build.gradle.kts` |
| Media3 | 1.4.1 | same |
| Release build | not minified, signed from `keystore.properties` (not in Git) | same |
| Modules | `:app`, `:looks`, `:player`, `:protocol` | `settings.gradle.kts` |
| Simulator | Go, `simulator/` | `simulator/go.mod` |

All values given in the owner's instruction match. `:protocol` contains one intentionally empty object. `:player` (`app.mysaga.player` 0.4.0, SDK 17) is a separate app for an older Saga screen.

## 3. Git branch and repository status

- Remote: `https://github.com/pirnporb-eng/my-saga`, public.
- Branch: `main`, equal to `origin/main` at `8de57c3`. The tree was clean before the audit, so there were no user changes to protect in this copy. A copy on the owner's own computer could not be seen.
- Other remote branch: `downloads` (APKs). **The separate project branch mentioned in the instruction does not exist on GitHub.** None was created.
- Tags: v0.4.0, v0.5.0, v0.6.0, v0.7.0, v0.7.1, v0.8.0. There is no tag for 0.9.0 or 0.10.0.
- After the audit: two new, uncommitted files, `CLAUDE.md` and `PROJECT_AUDIT.md`.

## 4. Application architecture

```
Android Auto  --TLS/H.264-->  AaSessionProbe --> AaVideoDecoder --> NewestFrameGate
                                                                        |
car screen <--USB-- AdbTransport <-- CarSession <-- CarVideoEncoder <-- CarDisplay/CarWindow
     |                                                                  (Android Auto + CarHome)
     +--touch--> MirrorControlChannel --> CarSession.onTouch --> CarDisplay.touch --> page or Android Auto
```

**Ownership**

| Owner | Owns | Freed in |
|---|---|---|
| `UsbLinkForegroundService` | `CarSession`, wake lock, retry timers, receivers, notifications | `cleanUp()`, `onDestroy()` |
| `CarSession` | transport, `CarVideoEncoder`, `AaVideoDecoder`, `CarDisplay`, watchdogs, server poll | `release()` (line 125) |
| `CarDisplay` | virtual display, `CarWindow`, `GpsSpeed`; stops `Radio` | `release()` (line 182, posted to main) |
| `AaSessionProbe` | socket, TLS channel, 3 executors, `AaMicCapture`, `AaAudioPlayer`, `DrivingGuard` | `stop()` (line 348) |

State for the phone screens goes through `ConnectionStateHolder`. `AaSessionProbe.active` is the one live Android Auto session.

**Threads.** Main: car display, phone screens, timers. Own threads: USB reader and writer, encoder callback, decoder, AA reader, AA touch/media/audio executors, server check, `DrivingGuard`, log writer. `frameLock` guards the outgoing picture queue and `codecLock` the encoder's end against its last draw. Both are needed.

**Settings.** `settings/AppSettings.kt` reads the default SharedPreferences. Separate stores exist for trips, battery sign, parking spot, updates and the crash marker. A change to a video setting restarts the Android Auto session through `AaReconnectBus`.

## 5. CarbitLink communication flow

1. `AdbTransport` waits 300 ms, writes 24 zero bytes (up to 50 tries) and exchanges `CNXN`. Then the car opens streams. One `WRTE` is in flight until `OKAY`.
2. `tcp:10922` **PxcChannel**: 16-byte little-endian head (command, length, XOR, extra) and mostly JSON. Handles `CLIENT_INFO` 0x10010, answers GPS 0x10430 and network 0x10750 through `CarFeatures`, and sends heartbeat 0x70000000 each second.
3. `tcp:10921` **MirrorControlChannel**: `CONFIG_CAPTURE` 0x10, touch and keys 0x20, version 0x30, heartbeat 0x40, start video 0x70. Unknown types get 0x7F02.
4. `CarSession.onCaptureConfig` (line 429) builds the encoder, attaches the display, and opens Android Auto once per session. A repeated identical request is ignored on purpose.
5. `tcp:10920` **MirrorDataChannel**: the car sends 0x72 for each picture. Answer: length and Annex-B H.264. Four zero bytes mean "none now".

The owner's MC2 answers as USB accessory "Carbit / CarbitDriverOversea" according to the filter and the project notes. No raw log of that car is in the repository, so this audit cannot confirm it independently. `QdTransport` serves another maker (Neusoft QDriveLink) and is not used by this car.

## 6. Android Auto communication flow

1. `CarSession.openAndroidAuto` (line 171): the flag `openingAa` stops double starts. `AndroidAutoServer.isRunning()` tests port 5277 by **binding**, never by connecting.
2. Server off: page WAITING, notification, check every 2 s. Server on: wait 2 s, then start `AaSessionProbe`.
3. Version request, TLS 1.2 as client (`AaTlsChannel`, `SSLEngine` inside messages), auth complete, service discovery from `AaServiceDiscovery.configFromSettings`, channel opening, then video.
4. Offered: H.264 up to 60 fps, 720p at first, margins for the car's shape, touch, MEDIA key, microphone, sensors for driving status, night and location, right-hand drive.
5. Before the first success: 8 tries, 2 s apart, then NOT_RESPONDING with a new try every 5 s. After a success: unlimited reconnects, until the 30 s "lost server" rule ends it.
6. `SHUTDOWN_REQUEST` (line 832) or native video focus means the user or Android Auto closed it: no reconnect, page CLOSED.

The head unit identity in `assets/aa/` is the public aasdk certificate (JVC Kenwood's). `PROVENANCE.md` there explains origin and risk. Google can change or refuse any of this in an Android Auto update.

## 7. USB connection lifecycle

| Event | What happens |
|---|---|
| Cable in | Android matches `accessory_filter.xml` > `MainActivity.maybeAutoStartOnAttach` > service `ACTION_START_SESSION` > `CarSession.start` > `UsbAccessoryConnection.open` |
| Activity recreated | `isRepeatedAttach` stops a second start |
| Read or write failure, or open fails | `scheduleTransportReconnect`: 2, 4, 8, 16 s, then the service stops. The counter resets once video streams |
| Clean end by the car | service stops |
| Cable out | detach receiver: stop after 30 s, unless it comes back |
| Service end | session, receivers and wake lock freed; parking spot saved; reminder about the server |
| Phone restart | the owner must start the head unit server by hand; the next plug-in starts My Saga |
| Android kills the process | `START_NOT_STICKY` (line 180): no restart by itself |

`beginSession` ignores the end of a session that has already been replaced (`session !== s`), so an old session can't stop a new one.

## 8. Video and audio pipeline

**Video.** `AaVideoDecoder` (async, low latency) draws to a surface. `NewestFrameGate` holds one picture for at most 100 ms while the car is busy. The virtual display is encoded by `CarVideoEncoder`: baseline, key frame every 3 s, repeats a still page after 100 ms. `CarSession` keeps at most 4 encoded pictures and after a drop sends nothing until a key frame. If no picture comes within 200 ms the car gets an empty answer. Freshness is therefore handled well by design.
Bit rate: the car's wish, or at least 12 Mbit/s with "Best picture on the car" (on by default, **never tried in the car**).

**Audio.** In the default route `phone_direct` Android Auto is offered only a small 16 kHz system channel, whose data is acknowledged and dropped. Music and guidance stay on the phone, and Android's Bluetooth takes them to the car. The other two routes play through `AaAudioPlayer`, which does **not** request audio focus. Radio uses ExoPlayer with audio focus and stops with the drive. Microphone: the phone's, 16 kHz, through `AaMicCapture`.

## 9. UI and navigation structure

**Phone (Compose):** setup, home, settings, advanced, help, about, computer test, and the hidden wireless page. A found update is shown first, unless the car is connected.
**Car (views):** `CarWindow` = Android Auto or `CarStatusView`, a home bar, and `CarHome` on top: dock with Home, Speed, Radio, Android Auto, Settings. Home is a 4 x 4 grid of eight widgets, "Map" and "Cards" layouts, six themes.

### Assessment for use in the car

Based on source sizes and the preview pictures of 0.6.0 to 0.8.0. No picture of the 0.10.0 pages was available, and nothing was seen on the real panel. Sizes are design pixels on 600 height.

**Good:** strong visual identity, very large clock and speed, dock buttons, one tap between Android Auto and home, pre-blurred glass instead of live blur, time-based springs, one update per second.

| # | Finding | Evidence | Kind |
|---|---|---|---|
| U1 | Small light text on bright wallpaper is hard to read. Measured on the 0.7.1 picture: "Trip A" line 3.5:1, "Live radio" 2.8:1. The usual minimum is 4.5:1 | measured; `Colors.MUTED`, `looks/Style.kt` | Verified on pictures |
| U2 | Much secondary text is 16 to 18 high | `home/Widgets.kt`, `drive/DrivePage.kt:101`, `radio/RadioPage.kt:28` | Verified |
| U3 | My Saga's own pages have no day or night version. Only Android Auto gets night mode | `aa/NightMode.kt`; no use in `home/` | Verified |
| U4 | Home bar is 220 x 30. The swipe helps, a tap is a small target | `video/CarWindow.kt:43` | Verified |
| U5 | Trip reset, edit buttons and the minus and resize badges are small too. Editing is for standing still, trip reset isn't limited | `drive/DrivePage.kt`, `home/CarHomePage.kt:109`, `home/HomeBoard.kt` | Verified |
| U6 | "Waiting", "Not responding" and "Closed" pages use the original project's colours and font, not My Saga's | `video/CarStatusView.kt` | Verified |
| U7 | While Android Auto starts, its page is plain black | `video/AaCarView.kt` | Verified |
| U8 | The dock is on the left, the far side for a right-hand driver | `home/CarHome.kt` | Design, ask the owner |
| U9 | Dock icons have no words | pictures | Design |
| U10 | Four switches in Advanced do nothing (see D5) | `ui/AdvancedScreen.kt:115-130, 225` | Verified |

## 10. Safety implementation

`DrivingGuard` listens to the phone's GPS and feeds `DrivingPolicy`. From 2.0 m/s it locks at once. It opens after 5 s at 0.8 m/s or less. Without permission, or with GPS switched off, it locks. The result goes to Android Auto as driving status: 0 parked, or 1+2+8+16 (no video, no keyboard, no setup, short messages). Widget editing uses `GpsSpeed.kmh()`, which becomes unknown after 5 s without a fix.

### S1. Driving lock treats unknown speed as parked (Verified, reproduced)

`aa/DrivingPolicy.kt:10` starts **open** when location is allowed, and nothing locks it when fixes stop: `DrivingGuard`'s 2-second tick only calls `onAccess`. The existing test `startsParkedWithLocationAndLockedWithoutIt` even fixes the open start. Output of the real class in an experiment outside the repository:

```
start, location allowed, no speed ever measured: restricted=false
parked, then 10 min of silence from GPS (only ticks): restricted=false
first speed fix 20 m/s: restricted=true
```

Example: park or start in a covered car park and drive off without GPS reception. Android Auto is told "parked" until the first fix of 2 m/s or more. If the GPS goes quiet while *driving*, the lock stays closed, which is right.

### S2. Editing widgets continues with unknown speed (Verified by reading)

`home/CarHomePage.kt:82` uses `(GpsSpeed.kmh() ?: 0) > STOPPED_KMH`. Starting to edit correctly needs a known speed (line 119), but once editing, an unknown speed counts as 0.

### S3. "Allow typing while moving" (Verified, existing choice)

Off by default, with a warning. It makes `DrivingGuard.publish` (line 137) report *parked* at any speed, so it lifts all four restrictions, including the one for video, not only typing. This conflicts with the owner's rule "Do not bypass driving restrictions". **The owner has to decide** whether to keep it, narrow it to the keyboard, or remove it.

A test on a computer replaces the GPS by the simulator's speed (`PretendDrive`). It should never be used while driving.

## 11. Build and testing results

Run in a Linux container: JDK 21, Android SDK 34, Go 1.27.5.

| Check | Result |
|---|---|
| `./gradlew assembleDebug`, runs 1 and 2 | **Failed.** Maven Central answered HTTP 429 (too many requests). *Environment issue*, not the project |
| `./gradlew assembleDebug`, run 3, nothing changed | **Passed**, APKs made |
| `./gradlew testDebugUnitTest` | **Passed**: 136 tests (app 130, looks 6), 0 failed, 0 skipped. `player` and `protocol` have none |
| `go vet ./...` and `go test ./...` | **Passed**: 4 tests |
| `./gradlew :app:lintDebug` (extra) | **Failed** with 21 existing errors, *source code issues*, see below |
| Release build | Not run: it needs the signing key |

Lint errors: 18 texts without an Arabic translation (update and setup texts), `AppCompatCustomView` in `drive/DrivePage.kt:123`, `Range` in `wireless/WirelessLink.kt:100` (hidden feature), and a missing `includeSubdomains` in a debug-only file. None stops the normal build.
Kotlin warnings: 22, mostly shadowed names and old Android calls. `AaFraming.kt:213` has a duplicate `when` label. It only affects a name in the log.

**Not covered by tests:** the USB transport, a complete Android Auto session, encoder and decoder lifecycle, service recovery, the car pages as pictures, a real update.

## 12. Documentation inconsistencies

Compared: `README.md`, `CHANGELOG.md`, `docs/CarbitLink-Protocol.md`, comments in the code, and the owner's information file (kept outside Git).

**Accurate:** versions, modules, ports, message numbers, retry times, watchdog limits, widget sizes, update checks, 136 Kotlin tests, build steps, credits.

| # | Kind | Document says | Code says |
|---|---|---|---|
| D1 | Conflict | Unknown speed counts as moving; editing needs a known speed | Not always, see S1 and S2 |
| D2 | Outdated | `docs/CarbitLink-Protocol.md`, "Starvation fallback": resend the last picture after 80 ms | Empty answer after 200 ms, never an old picture (`CarSession.kt:561`) |
| D3 | Outdated | The same file describes a 1920x720 dongle and says touch is not mapped | This car is about 1024x600, and touch works |
| D4 | Outdated comments | `UsbLinkForegroundService.kt:53` "Currently only drives UsbSnifferDiagnostic"; `AaServiceDiscovery.kt:42` "Default is 1920x1080" | It runs the whole session; settings choose 720p at first |
| D5 | Shown, not implemented | Settings > Advanced: Stereo, sample rate, "Reconnect automatically", USB role | Saved, but no code reads them. Reconnecting always happens |
| D6 | Documented, unused | Message 0x20030 "app in background" | `CarSession.kt:637` defines it, nothing sends it |
| D7 | Missing | | Hidden Wi-Fi Direct code still has a Bluetooth receiver in the manifest; log files are never cleaned up; crash logs go to the public Downloads folder by default; partly Arabic texts |
| D8 | Dead references | `roadmap.md`, `research_notes`, an older `CLAUDE.md` | Not in this repository |
| D9 | Conflict | The instruction: the project has its own branch | Only `main` and `downloads` exist |
| D10 | Conflict | Release notes of 0.10.0: 142 checks | 140 now (136 + 4). The difference could not be explained |

Existing documents were left unchanged. D2 and D3 hold useful history: mark them as history rather than delete them.

## 13. Known issues and their verified status

| Issue | Status | What the evidence says |
|---|---|---|
| Head unit server needs a manual start after a phone restart | **Still true** (Verified) | The code only detects the server and asks the driver (`AndroidAutoServer.kt`). No call to start it was found |
| Android Auto closes at once (Galaxy S23, Android 16, AA 18.1) | **Cause unknown.** Owner reported working again | Android Auto itself sent the shutdown. My Saga then shows "Tap to start" each time and has no advice for repeated quick closings |
| Waze missing in Android Auto | **Appears again** on the owner's phone (Owner reported) | My Saga has no code that filters apps |
| Phone battery drains | **Open** | The -2,800 mA reading isn't proven: `BatteryFlow` learns which sign means "charging" only while it is shown without a cable. Android Auto keeps decoding while the home screen covers it |
| WhatsApp call looks answered | **Open, cause unknown** | No call-handling code exists. Phone status messages are ignored. Needs a log and a test without the cable |
| Two fingers | **Not supported** (Verified) | `MirrorChannels.kt:157` reads the finger number and throws it away. Whether the car ever sends a second finger is unknown |

| Planned feature | Status in the code |
|---|---|
| YouTube page, parked only | No code. Stopped by the owner. Must wait for S1 |
| Accessibility service for the server | No code. Agreed as an idea. Needs a trial on the real phone |
| Battery saver | No code. Offered |
| Wireless dongle | No code. Only the hidden Wi-Fi Direct code from the original project (`wireless/`) |

**In the car, confirmed by the owner:** 0.1.0 (connection, picture, touch) and 0.4.0 (home screen). The features from 0.5.0 on have no complete car test on record.

## 14. Technical risks

1. **Android Auto updates** can break the session at any time. There is no official interface for this use, and the head unit certificate is not our own.
2. **Little automatic protection** for the most fragile code (USB, AA session, lifecycle).
3. **One car, one phone type.** Settings such as 12 Mbit/s may behave differently in reality.
4. **Large classes** with much shared state: `AaSessionProbe` 1,106 lines, `UsbLinkForegroundService` 820, `CarSession` 672.
5. **Target SDK 34** is getting old. Newer Android versions tighten foreground services.
6. **Double video work** (decode and encode) costs heat and battery, while the car's USB gives little power.
7. **Privacy:** logs can hold device details and, when detailed, message contents. Don't post them publicly.
8. **Unused code** makes wrong conclusions easy: `UsbAttachReceiver`, `AaTlsReceiver`, the support page, `sendP2C`, `decodeServiceDiscovery`.

## 15. Prioritised development roadmap

P0 critical or safety, P1 high, P2 important quality, P3 optional.
Each item: situation and evidence, files, proposal, complexity, risk, test.

### 15.1 Critical stability (and safety)

**S1. Lock when the speed is unknown. P0, Verified**
- Situation: see section 10. Starts open, never expires.
- Files: `aa/DrivingPolicy.kt`, `aa/DrivingGuard.kt` (`tick`), `DrivingPolicyTest.kt`.
- Proposal: start locked. Remember the time of the last speed. On each tick, lock if it is older than 5 s, the limit that `GpsSpeed` already uses. Unlock only after 5 s of measured standstill.
- Complexity: low. Risk: parked without GPS reception, the keyboard stays locked. That follows the rule but the driver will notice it, so it needs a short text.
- Test: unit tests for silence, start and return; simulator slider; real drive out of a covered car park.

**S2. Stop editing when the speed is unknown. P0, Verified**
- Situation and file: `home/CarHomePage.kt:82`, `refresh()`.
- Proposal: end editing unless a known speed is 3 km/h or less.
- Complexity: very low. Risk: editing ends after a short GPS gap; the layout is already saved.
- Test: unit test of a small rule function; simulator.

**S3. Decide on "Allow typing while moving". P1, Verified, owner decision**
- Situation: `DrivingGuard.kt:137` lifts all four restrictions.
- Files: `aa/DrivingGuard.kt`, `ui/SettingsScreen.kt` (`TypingRow`), `AppSettings`.
- Proposal: remove it, or lift only the keyboard flag (2).
- Complexity: low. Risk: Android Auto may treat a single flag differently. Test: real phone.

**R1. Recover when the video encoder can't start. P1, Verified by reading**
- Situation: `CarSession.kt:450-462`. After a failure the new encoder isn't released, `encoder` still points to the released old one, and the remembered values make the next identical request look finished. No picture until the cable is pulled.
- Proposal: release the failed one, clear `encoder` and the remembered values, so the car's next request tries again.
- Complexity: low. Risk: a retry loop on a broken phone, so limit it. Test: unit test with a failing encoder; simulator.

**R2. Create nothing after release. P1, Suspected**
- Situation: `onCaptureConfig` (line 429) never checks `released`. If the cable goes out while it runs, an encoder, virtual display and GPS listener can be made after `release()`.
- Files: `link/CarSession.kt`, `video/CarDisplay.kt`.
- Proposal: check `released` before and after creating, under one owner rule. Also check in `CarDisplay.attach`.
- Complexity: medium (threads). Risk: deadlock if a lock is held too long. Test: repeated quick unplugging with the simulator, then the car.

**R3. Guard touches at the end of a session. P2, Suspected**
- Situation: `AaSessionProbe.kt:271` runs `touchExecutor.execute` without the protection that `pressKey` and `ping` have. A touch in the moment of `stop()` could crash the app.
- Proposal: the same `runCatching`. Complexity: very low. Risk: none seen. Test: unit test.

### 15.2 Connection reliability

**C1. Help with repeated quick closings. P1, Verified gap**
- Situation: after a shutdown, `CarSession.kt:313-317` always shows CLOSED. In the S23 case the driver could tap forever.
- Files: `aa/AaSessionProbe.kt`, `link/CarSession.kt`, `video/CarStatusView.kt`, `aa/AndroidAutoServer.kt`.
- Proposal: count sessions that end within a few seconds. After three, say "Force stop Android Auto, then start its server".
- Complexity: low to medium. Risk: wrong advice after a normal Exit, so count only very short ones. Test: a pretend server; real phone.

**C2. Start and stop the head unit server with an accessibility service. P2, planned**
- Situation: no interface exists, the driver taps by hand.
- Files: new service, manifest, setup page.
- Proposal: first a small experiment on the owner's phone. Only for Android Auto's settings page, switched on by the driver.
- Complexity: high. Risk: powerful permission, menus change with updates and languages, Android may restrict it. Test: real phone, several restarts.

**C3. Recover if Android ends the process while driving. P2, Suspected**
- Situation: `START_NOT_STICKY`, `UsbLinkForegroundService.kt:180`.
- Proposal: first find out from logs whether it happens. Then decide.
- Complexity: medium. Risk: restart without USB permission or microphone. Test: real phone.

### 15.3 Android Auto

**A1. A pretend Android Auto for tests. P1, Verified gap**
- Situation: 4 tests for a class of 1,106 lines.
- Files: `app/src/test/.../aa/`.
- Proposal: a small local server that speaks version, TLS, discovery, video and shutdown.
- Complexity: medium to high. Risk: only as good as the logs behind it. Test: it is the test.

**A2. Wait for a key frame after a lost picture. P2, Verified by reading, effect suspected**
- Situation: `AaVideoDecoder.feed` (line 89) drops a picture when no buffer is free within 10 ms and goes on with the next.
- Proposal: count it in logs first ("AA decoder misses"). If it really happens, skip until the next key frame.
- Complexity: medium. Risk: a longer still picture. Test: phone under load.

**A3. Microphone loop after an error. P3, Suspected**
- Situation: `AaMicCapture.kt:76` repeats without a pause if `read` keeps failing. Proposal: end after an error code. Complexity: low. Risk: voice stops too early. Test: real phone, call during voice input.

### 15.4 CarbitLink

**L1. Learn about two fingers. P2**
- Situation: the finger number is dropped (`MirrorChannels.kt:157`).
- Proposal: write it to the log first. Build pinch only if the car really sends a second finger.
- Complexity: low to log, medium to build. Risk: guessing the protocol, so no guessing. Test: the car.

**L2. Record this car's own log. P1**
- Situation: the protocol notes come from another device.
- Files: `docs/CarbitLink-Protocol.md`.
- Proposal: a log of one drive with "Detailed logs", private parts removed, as the reference.
- Complexity: low. Risk: privacy. Test: the car.

### 15.5 Video and audio

**V1. Confirm 12 Mbit/s in the car. P1, not tested**
- Situation: `CarSession.kt:439, 636`, on by default. The car asks for about 4.
- Proposal: compare on and off with the "stats 5s" lines. If it lags, use a lower value or turn it off at first.
- Complexity: low. Risk: late touch until tested. Test: the car, 10 minutes of map.

**V2. Audio focus for the other sound routes. P3, Verified gap**
- Situation: `AaAudioPlayer` asks for no focus. The default route isn't affected.
- Proposal: request focus by channel type. Complexity: medium. Risk: music pauses at the wrong time. Test: real phone.

**V3. Calls that look answered. P2, cause unknown**
- Proposal: collect evidence first: the same call with and without cable, and a log. No code before that.
- Files: none known. Complexity: unknown. Test: phone and car.

### 15.6 UI and UX (a preview picture first for each)

**X1. Readable small text. P1, Verified on pictures (U1, U2)**
- Files: `looks/Style.kt`, `looks/Glass.kt`, `home/Widgets.kt`, `drive/`, `radio/`.
- Proposal: slightly darker glass behind text, brighter secondary text, at least 20 high.
- Complexity: low to medium. Risk: less glass effect. Test: contrast measured for all six themes; day and night in the car.

**X2. Status pages in My Saga's style. P2 (U6, U7)**
- Files: `video/CarStatusView.kt`, `video/AaCarView.kt`. Complexity: medium. Risk: text must stay clear. Test: simulator.

**X3. Night look for My Saga's pages. P2 (U3)**
- Files: `looks/Theme.kt`, `home/`, using `aa/NightMode.kt`. Complexity: medium. Risk: a visible jump at sunset. Test: car at night.

**X4. Bigger targets. P2 (U4, U5)**
- Files: `video/CarWindow.kt`, `drive/DrivePage.kt`, `home/HomeBoard.kt`. A larger invisible touch area for the home bar must not take touches from Android Auto. Complexity: low. Test: car.

**X5. Remove or connect the switches that do nothing. P2, Verified (D5)**
- Files: `ui/AdvancedScreen.kt`, `settings/AppSettings.kt`, `CarProfiles.kt`. Removing a visible option needs approval. Complexity: low. Risk: old saved profiles. Test: unit tests.

**X6. Dock on the driver's side. P3, Design (U8)**
- Files: `home/CarHome.kt`. An optional setting. Complexity: medium. Risk: swipe and layout. Test: preview, car.

### 15.7 Power and battery

**B1. Prove the battery number. P1**
- Files: `home/BatteryFlow.kt`. Test first: open the phone app unplugged for a minute (it learns the sign there), then compare with the percentage over a drive. Complexity: low. Risk: none.

**B2. Battery saver button. P2, offered**
- Situation: 30 fps, 720p and the lower bit rate exist as separate settings.
- Files: `settings/`, `ui/`, `CarSession`. Proposal: one switch that sets them together. Complexity: low to medium. Risk: Android Auto restarts briefly. Test: milliamps before and after, on the phone.

**B3. Rest while Android Auto is covered. P3, Suspected gain**
- Situation: it keeps decoding under the home screen, partly needed for the live map. Complexity: medium. Risk: slower return, live map. Measure first.

### 15.8 New functionality

**N1. YouTube page, parked only. P3, stopped by the owner.** Only after S1. Files: `home/CarHome.kt`, new page. Complexity: high. Risk: safety, YouTube's rules, no sign-in. Test: lock at 7 km/h and without GPS.
**N2. Wireless through a spare phone. P3.** Situation: idea only; `AdbTransport` takes a `UsbAccessoryConnection` today. Complexity: high. Risk: delay, a second device. Test: hardware needed.

### 15.9 Long-term architecture

**T1. Limit log storage. P2, Verified**
- Situation: `DiagnosticLogger.kt` starts a new file at 4 MB and at each start, and deletes nothing by itself. Proposal: keep the newest 10 files or 40 MB. Complexity: low. Risk: losing an old log. Test: unit test.
**T2. Split the three largest classes. P3.** Only after A1 exists. Complexity: high. Risk: high for the connection. Test: everything.
**T3. Newer target SDK and libraries. P2, needs approval.** Complexity: medium. Risk: foreground service rules. Test: Android 10 and the newest version.
**T4. Remove unused code. P3, needs approval.** Files: section 14, point 8. Complexity: low. Risk: low, keep the credits.
**T5. Correct the outdated documents and comments. P2.** D2, D3, D4. Complexity: low. Risk: none.

## 16. Recommended first development task

**S1 and S2 together: "unknown speed means moving".**

Why first: it is a verified gap in a safety rule, it is small (about three files), it can be fully unit tested, it touches neither protocol nor video, and every later parked-only feature depends on it.

Done when:
1. The policy starts locked and locks within 7 s after the last speed.
2. It opens only after 5 s of measured standstill.
3. Editing ends when the speed is unknown.
4. New tests cover silence, start without GPS, and the return of GPS. All old tests pass, except the one that fixes the open start, which changes on purpose.
5. The simulator shows the lock at 20 km/h and the release at 0.
6. The owner has tried it once on a real drive.

Next in line: R1 and R2, then V1 and B1 in the car, then X1.

**Needed first:** the owner's permission to change code, and a work branch.
