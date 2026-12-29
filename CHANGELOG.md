# Changelog

## [0.12.2] - 2026-12-30

### Fixed
- Without a cable: with 0.12.1 the two phones didn't link. The linking works like in 0.12.0 again, without the tiny packets that kept the Wi-Fi awake
- "Update" said to unplug the phone while My Saga was only looking for the car

## [0.12.1] - 2026-12-30

### Changed
- Without a cable: fewer pictures wait on the phone in the car, so the screen should follow a touch sooner. On very slow Wi-Fi it shows fewer pictures instead
- Without a cable: the two phones keep their Wi-Fi awake with a tiny packet every 10 ms. Not tested on phones or in a car yet
- The log says whether a phone was on a home Wi-Fi when the two phones linked

## [0.12.0] - 2026-12-30

### Added
- "Without a cable" in Settings, a first test version: a spare phone stays plugged into the car and passes everything on to your own phone over the phones' own Wi-Fi. Not tested in a car yet
- The same two phones can be tried at home with the car simulator
- A warning when the phone in the car gets too hot

### Fixed
- Reconnecting right after a disconnect could find the phone's door still closed

## [0.11.0] - 2026-12-30

### Added
- YouTube on the car screen, only while the car stands still, with its own keyboard. A video pauses when the car moves and stays covered until you park
- "Unlock while moving" in Settings, off at first: typing, setup, long messages and moving widgets at any speed. It never unlocks video

### Changed
- The car's Home button goes to the home page when another My Saga page is open
- "Allow typing while moving" became "Unlock while moving"

### Fixed
- The car screen stayed black when the phone's video encoder didn't start. My Saga now tries again by itself
- The driving lock could stay open when the GPS went quiet. An unknown speed now counts as driving

## [Car simulator 0.10.1] - 2026-12-30
- Fixed: plugging in again more than 10 seconds after unplugging kept searching until the program was restarted. The phone app is unchanged.

## [0.10.0] - 2026-12-30

### Added
- Move the widgets on the home page: hold one, then drag it, change its size, remove it, or add another. Only while the car stands still
- New widgets: radio, trips, and an Android Auto button
- Best picture on the car: 12 Mbit/s instead of the 4 the car asks for, with a switch in Settings
- Car simulator: zoom with the mouse wheel or + and -, move the map with the arrow keys, and keys for the music, Home and Back

### Changed
- Car simulator: a sharper picture, with "Real car size" to see it as the car does

## [0.9.0] - 2026-12-30

### Added
- Test on a computer: My Saga Car Simulator for Windows shows the car screen over Wi-Fi, with the mouse as your finger and a slider for the speed

### Fixed
- My Saga could close by itself when the car screen disconnected in the middle of a picture

## [0.8.0] - 2026-12-29

### Added
- The current of the phone's battery beside the percentage on the car: green when it charges, orange when it loses power
- Where I parked: pull out the cable, and My Saga saves the spot. Walk back with Google Maps, add a note like the floor, or share it

## [0.7.1] - 2026-12-29

### Changed
- "Map" home screen: a bigger map in the same shape as the car's screen, with the music bar below it, and the clock, the weather and the speed on the right

## [0.7.0] - 2026-12-29

### Added
- A second home screen, "Cards", with a big clock, the weather and three cards. Choose it in Settings on the car
- Weather on both home screens: the temperature, the sky, and when rain is likely

### Fixed
- The live window shows all of Android Auto and no longer looks zoomed in

## [0.6.0] - 2026-12-29

### Added
- Radio page with nine Malaysian stations over the phone's internet: Suria, Sinar, Era, Hitz, Hot FM, Gegar, Fly FM, Mix and Lite

### Changed
- New home screen: a bigger live Android Auto window on the left, with the clock, the music and the speed on the right

## [0.5.0] - 2026-12-28

### Added
- New 3D home screen: a live window with Android Auto in the middle, music on the left, speed on the right
- Six themes for the car's home screen: Aurora, Midnight, Ocean, Forest, Sunset and Racing. Choose one on the car or in the app's Settings
- Speedometer page with a dial, this drive, Trip A and B with reset, and an odometer. Type in your own starting numbers in the app's Settings
- Tap the music box to open Android Auto at your current music app
- A reminder to stop Android Auto's head unit server after the drive, to save battery
- From the next version on, the app asks you to update before you go on. Never while the car is connected

## [0.4.1] - 2026-12-28

### Added
- The song name, artist and player logo on the car's home screen, after turning on Song names in Settings
- Signal, battery percentage and battery at the top right of the home screen

### Fixed
- GPS speed on the car's home screen keeps working after Android Auto is closed

## [0.4.0] - 2026-12-28

### Added
- Home screen on the car display, with a clock, Android Auto, music buttons, GPS speed and phone battery
- A small bar at the bottom of Android Auto that brings the home screen back; Android Auto keeps running
- A switch on the car to open Android Auto first

### Changed
- The messages on the car screen use the same look

## [0.3.0] - 2026-12-28

### Added
- In-app updates from GitHub releases, with a card on the home screen and a check in Settings

## [0.2.0] - 2026-12-28

### Changed
- Up to 60 frames a second, unless the car screen asks for less
- More touch updates, so scrolling follows the finger better
- Old frames are skipped when the car screen falls behind

## [0.1.0] - 2026-12-28

First version, based on Saga Auto 0.2.2.

### Changed
- Right-hand-drive layout
- USB cable only
- New name and icon
