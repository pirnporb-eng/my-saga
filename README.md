# My Saga

Android Auto on a Proton Saga's car screen, for screens that only have CarbitLink (EasyConnection). The phone runs Android Auto, and this app sends the picture to the car over the USB cable and brings your touches back.

[Download](https://github.com/pirnporb-eng/my-saga/releases/latest) · [Changelog](CHANGELOG.md)

This is a modified version of [Saga Auto](https://github.com/moatazgalaleldin/Saga-auto) by Moataz Galal Eldin, which is based on [AA Bridge](https://github.com/alimorgaan/AA-Bridge) by Ali Morgan and [CarAALink](https://github.com/JObersi10/CarAALink) by JObersi10.

## What is different from Saga Auto

- Right-hand-drive layout
- An own home screen on the car display (`home/`), in the look it shares with the player app (`looks/`)
- USB cable only, with the wireless screens hidden
- Up to 60 frames a second, more touch updates, and old frames are skipped instead of queued
- In-app updates from GitHub releases
- Home pages with widgets that can be moved (`home/HomeBoard.kt`)
- A car simulator for Windows (`simulator/`)
- YouTube's website on the car screen, only while parked (`youtube/`)
- Without a cable to your own phone, through a spare phone that stays in the car (`carphone/`, a first test version)

## Setup

You need Android 10 or newer with Android Auto, and a USB data cable. Do this while parked.

1. Install the app and allow what it asks for.
2. In Android Auto's settings, tap **Version** 10 times, then **⋮** and **Start head unit server**. Start the server again after every phone restart.
3. Open EasyConnection on the car screen and plug in the phone. Choose **My Saga**, then **Always**.

Sound plays through the car's Bluetooth.

## Trying it without a car

My Saga Car Simulator is a Windows program that plays the car. The phone sends it the same picture as to a real screen, and the mouse is your finger.

1. Put the phone and the computer on the same Wi-Fi.
2. In My Saga, open **Settings**, **Test on a computer**, and tap **Start the test**.
3. Open `My-Saga-Car-Simulator-<version>.exe` and type the code from the phone.

It needs Microsoft Edge or Google Chrome. The speed slider makes My Saga think that the car drives; Android Auto still gets the phone's real GPS. The code is in `simulator/`.

## Building

Needs JDK 17 or newer and Android SDK 34.

```bash
./gradlew assembleDebug testDebugUnitTest
```

The simulator needs Go 1.27 or newer:

```bash
cd simulator
go run github.com/tc-hib/go-winres@latest make --arch amd64
GOOS=windows GOARCH=amd64 go build -ldflags "-H windowsgui -s -w" -o My-Saga-Car-Simulator.exe .
```

Release builds need a `keystore.properties` file, which is not in this repo.

## Releasing an update

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and update the changelog.
2. Build with `./gradlew assembleRelease`, signed with the same key as always.
3. Make a GitHub release tagged `v<version>` with the file `My-Saga-<version>.apk`. The points in its notes show in the app as what's new.

The app checks for the latest release each time it opens. Before installing, it checks the file's SHA-256, package name, signing key and version code. The repo has to be public for this to work.

## License

GPL-3.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

Not affiliated with Google, Proton, or the makers of CarbitLink. Android Auto is a trademark of Google LLC.
