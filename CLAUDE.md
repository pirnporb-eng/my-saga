# My Saga: working instructions for Claude Code

Read this file completely before any task. Read `PROJECT_AUDIT.md` for the evidence behind it, the known faults and the roadmap.
The audit describes commit `8de57c3` (app 0.10.0). When code and a document disagree, the code is right: say so, and don't quietly "correct" either one.

## 1. What this project is

My Saga is an Android phone app. It shows Android Auto on the original screen of a Proton Saga MC2 Premium S, which has no Android Auto of its own. Nothing is installed on the car. The phone does all the work and the car screen only shows pictures and returns touches.

| | |
|---|---|
| Package / code namespace | `app.mysaga` / `dev.caraalink` (kept from the original project) |
| Version | 0.12.0, versionCode 14 |
| Car screen | about 1024 x 600, right-hand drive, the car is the USB **host** |
| Phone | Android 10+ (minSdk 29), target and compile SDK 34 |
| Sound | the phone's own Bluetooth to the car, not the USB link |
| Licence | GPL-3.0. Keep `LICENSE`, `NOTICE` and the credits |

**Two separate protocols. Never treat them as one:**
- **CarbitLink / EasyConnection**: phone to car, over USB accessory mode. Code in `link/` and `usb/`.
- **Android Auto**: My Saga plays the part of a car towards Android Auto on the same phone, at `127.0.0.1:5277`. Code in `aa/`.

Work as the principal engineer of a real product: understand why something exists before changing it, and decide on evidence.

## 2. Architecture in short

```
Android Auto (same phone, 127.0.0.1:5277, TLS, H.264)
  > AaSessionProbe      session, reconnect, touch out        aa/
  > AaVideoDecoder      decodes to a surface                 aa/
  > NewestFrameGate     keeps only the newest picture        video/
  > CarDisplay/CarWindow  hidden display: Android Auto page, CarHome on top, home bar
  > CarVideoEncoder     H.264 in the car's size              video/
  > CarSession          pull queue, watchdogs, owner of it all   link/
  > AdbTransport        USB accessory, ADB-like framing      link/
  > the car screen      (touches travel back the same way)
```

- `service/UsbLinkForegroundService` owns the one `CarSession`, the wake lock, retries and notifications.
- `CarSession` owns transport, encoder, decoder and `CarDisplay`, and frees them in `release()`.
- `CarDisplay` owns the virtual display, `CarWindow`, GPS and stops the radio. It runs on the main thread.
- `AaSessionProbe` owns its socket, executors, microphone, audio player and `DrivingGuard`. `AaSessionProbe.active` is the single live session.
- Phone screens are Jetpack Compose (`ui/`). Car screens are plain Android views (`home/`, `drive/`, `radio/`), styled by the `looks/` module.
- Settings: read only through `settings/AppSettings.kt`.
- `simulator/` is a Go program for Windows that plays the car over Wi-Fi. `player/` is a separate app for an older Android 4.2.2 screen. `protocol/` is an empty placeholder module (the CarbitLink code is in `link/`).

Names can mislead: `AaSessionProbe` is the real session, not a probe. `AaTlsReceiver`, `UsbAttachReceiver` and `CarScreen.SUPPORT` are leftovers that nothing uses.
Comments mention `roadmap.md`, `research_notes` and an older `CLAUDE.md`. Those belong to the original project and are not in this repository.

## 3. Rules for changing code

### 3.1 Preserve what works
- Don't rebuild, and don't replace a working part because another design looks nicer.
- Before a change: read the implementation, its callers and its dependencies, think about side effects, and decide how to test it.
- Make focused changes. No drive-by refactoring.
- A bug found on the way is **reported separately**, not fixed silently.
- If there is a better architecture, explain benefits, drawbacks and migration risks first, and wait for approval.

### 3.2 Protocols: never guess
Never guess identifiers, packet structures, message types, command values, handshake order, timing, states or USB behaviour. Use the code, captured logs, `docs/CarbitLink-Protocol.md` or reliable sources. State what is verified and what is assumed.
Don't remove handling that looks unnecessary. Facts that were learned the hard way:
- The car **asks** for each picture (`0x72`). Four zero bytes mean "none now". Never resend an old picture: the image jumps back.
- `AdbTransport` writes 24 zero bytes first, and waits for `OKAY` after each `WRTE`.
- The PXC heartbeat must go out every second, or the car ends the link after about 5 s.
- The car repeats `CONFIG_CAPTURE` with the same values. Don't rebuild the encoder for that.
- **Never connect to port 5277 just to see if it is open.** `CarSession.isListening` tests by binding, because a half-open connection leaves the server stuck. A listening port also doesn't prove that the protocol answers.
- Close an Android Auto session with a shutdown request. Cutting it in the handshake gives "Already connected" later.
- Android Auto needs about 2 s between two sessions.
- "Exit" in Android Auto must not reconnect by itself.

### 3.3 Threads, locks and ownership
- `frameLock` (`CarSession`) guards `pullQueue`, `pendingRequests`, `codecConfig`, `configSent`, `waitingForKey` and `dataStream`.
- `codecLock` (`CarVideoEncoder`) keeps "release" and "draw" apart. It fixed a real crash.
- Don't remove, move or replace a lock without showing why it is safe.
- Everything on the car display runs on the main thread. Transport callbacks don't: post first.
- Every codec, surface, display, socket, thread, listener and receiver needs one clear owner and one release path. After `released` is true nothing new may be created.
- Never allow two sessions for one connection.

### 3.4 Video
- Low latency first. Skip pictures **before** they are encoded.
- If an encoded picture must be dropped, drop all until the next key frame and request one.
- No extra buffering without a proven need. Avoid copies and allocations for each frame.
- Don't set `KEY_PRIORITY` or `KEY_OPERATING_RATE` on the encoder. They broke it on real phones.
- Never trade connection stability for a small visual gain.

### 3.5 USB and service
Think through: first connection, permission, attach and detach, read or write failure, reconnection, service end, phone restart, car screen restart. No aggressive retry loops: keep the capped, growing delays.

### 3.6 Sound
By default (`phone_direct`) Android Auto leaves music on the phone, whose Bluetooth takes it to the car. Keep it that way. Think of audio focus, interruptions and calls before changing anything here.

### 3.7 Android
- Respect foreground service types, background start limits, runtime and USB permissions, and Android 10 to current.
- Don't change minSdk, targetSdk or any library without a clear reason **and approval**. No new dependency if Android can already do it.
- Don't touch signing, the application id or the namespace.

## 4. Driving safety comes before looks and features

- Never bypass or weaken `DrivingPolicy` / `DrivingGuard`.
- No video from a new feature while the car moves. No editing while the car moves, unless the owner's setting below is on.
- **Unknown speed counts as moving.** Missing, old or refused GPS must lock.
- A feature for parked use must stay locked while driving *and* when the speed disappears. Test both.
- `DrivingPolicy` starts locked and locks again after 5 s without a speed. Never turn an unknown speed into 0 (`kmh() ?: 0`). `CarHomePage.isStanding` shows the right check.
- "Unlock while moving" (off by default) is the owner's decision: typing, setup, long messages and moving widgets then work at any speed. It never lifts the limit for video. Don't extend it to video. YouTube (`youtube/VideoLock.kt`) only plays after 5 s of standing still.

## 5. Look and use on the car screen

Goal: a premium, calm, consistent car interface. Apple's design is the reference for quality, not something to copy.

- Glass panels, wallpapers, rounded icons, Inter font, one set of corner radii, light spring motion. Use `looks/` (`Style.kt`, `Glass.kt`, `Spring.kt`), never new one-off styles.
- Sizes are drawn for a height of 600 through `Context.dp()`.
- Readability first: clear hierarchy, good contrast by day and night, few steps, stable layouts.
- For new work: touch targets of at least 76 x 76 design pixels where possible, body text of 20 or more, and 4.5:1 contrast for small text. These numbers are project targets; some older parts are below them.
- Right-hand drive: the driver sits on the right, so think about reach.
- Avoid tiny text, crowded pages, hidden gestures, live blur and heavy effects.
- **Keep swipe-up-to-home.** The owner values it.
- Simple English in all texts.

**Before a substantial UI change:** look at the current screen, describe its behaviour, make a preview picture of the proposal, name the interaction changes and the files, and build only after the owner agrees.

## 6. Build and test

Needs JDK 17+, Android SDK 34 (`ANDROID_HOME`), Go 1.27+ for the simulator. Gradle 8.9, AGP 8.5.2, Kotlin 1.9.24, Media3 1.4.1.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest          # 159 tests
(cd simulator && go vet ./... && go test ./...)   # 4 tests at 0.10.1
```

- HTTP 429 from Maven Central is a download limit, not a fault in the project. Wait and run again.
- `:app:lintDebug` fails on the existing code (21 known errors, listed in the audit). Compare with that list; don't add new ones.
- Test without a car: the Windows simulator with a real phone, or `CarPreviewActivity` in debug builds.

For each task: define the expected behaviour, find what could break, implement, build, run the tests, read warnings, review `git diff`, report what was tested, and list what still needs a phone or the car.

**A successful build proves nothing about USB, CarbitLink or Android Auto. Never say that something works in the car unless the owner tried it in the car.** Use: "unit tested", "tried in the simulator", "tried on a phone", "tried in the car".

## 7. Git

- Check branch and `git status` first. Understand changes that are already there and never discard them.
- **Never commit, push, switch or create branches, reset, or force-push without the owner's explicit permission.** Never change `main` without it.
- At the time of the audit only `main` (code) and `downloads` (APKs) existed on GitHub. There was no separate work branch. Agree on one before the first change.
- After permission: small commits with clear messages. List the changed files and why.
- Never commit `*.jks`, `keystore.properties`, logs or personal data. The repository is public.
- The debug keystore in the repository is there on purpose. The release key is not, and must stay out.

Releases: raise versionCode **and** versionName, update `CHANGELOG.md`, sign with the **same** key, tag `v<version>`, file `My-Saga-<version>.apk`. The app's updater depends on these names.

## 8. Working agreement for every request

1. Understand what the owner wants.
2. Inspect the existing code for it.
3. Find the affected parts.
4. Check that it fits the architecture.
5. Consider safety and performance.
6. Propose the implementation.
7. Ask only when something essential is missing.
8. Implement within the requested scope.
9. Build and test.
10. Review the final diff.
11. Explain what changed and why.
12. Say what still needs a real phone or the car.

Needs approval first: rewrites, protocol or architecture changes, removing features, redesigns, dependencies or SDK levels, signing or ids, anything in Git beyond reading, anything destructive.

Be honest in reports. Failed, skipped and untested things are named as such. Correctness, stability, maintainability and use in the car come first.

## 9. Keep this file useful

Update it when a permanent rule or fact changes. Put findings and plans in `PROJECT_AUDIT.md`, and protocol facts, with their source, in `docs/CarbitLink-Protocol.md`.
