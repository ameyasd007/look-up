# Look Up — Sky Identification & AR Android App

> **"Shazam for the Entire Sky."**
> Point your Android phone at anything flying or shining overhead—commercial jets, helicopters, military aircraft, the International Space Station, bright satellites, Starlink, live rocket launches, nearby drones, planets, or active meteor shower radiants—and identify it instantly in **Virtual Sky Dome**, **Live CameraX AR ("Sky Glass")**, or **360° Polar Radar**.

---

## Feature Highlights

### Three Real-Time View Modes (`DOME` | `AR` | `RADAR`)
- **Virtual Sky Dome (`DOME`):** Full-sky interactive azimuth/elevation dome with horizon ring, cardinal ticks, elevation grid arcs, subtle starfield, and horizon-stabilized roll/pitch avionics sight. Works indoors, on emulators, and without camera permission.
- **Sky Glass Live AR (`AR`):** CameraX live viewfinder using exact **Camera2** physical focal-length/sensor intrinsics for true horizontal & vertical FOV, **pinch-to-zoom FOV scaling**, perspective-pinned floating callout cards, spring-repulsion anti-overlap decluttering, and **Optical CV Snap** (`CV LOCK`) to visually assist reticle lock against compass drift.
- **360° Polar Sky Radar (`RADAR`):** Top-down avionics PPI scope (`60° / 30° / 0°` rings) with a live rotating phone FOV cone, animated radar sweep, aircraft heading vectors, and tap-any-blip inspection.

### Full-Sky Multi-Category Catalog (Zero API Keys Required)
- **Aviation:** Live ADS-B via `airplanes.live` (primary), `adsb.fi` & `OpenSky Network` (fallbacks), Room-cached `HexDB.io` metadata/route enrichment, flight phase badges (`CLIMBING ▲ / LEVEL CRUISE ● / DESCENDING ▼`), plus optional local LAN **`dump1090` / `tar1090`** SDR receiver support.
- **Orbital Space:** `CelesTrak` TLE catalog (Space Stations, Brightest Visual, Starlink) cached in Room with built-in offline seed TLEs, propagated on-device via pure-Kotlin **SGP4** with cylindrical Earth-shadow sunlit visibility checks and live **ISS / Tiangong crew rosters**.
- **Rocket Launches:** `The Space Devs Launch Library 2` upcoming & in-flight launches with live `T-minus / T+` mission clocks, ascending horizon trajectory plumes, and webcast links.
- **Local Drones:** Passive offline Android BLE scanner for **ASTM F3411 / OpenDroneID** (`0xFFFA`) broadcasts (optional opt-in).
- **Celestial Reference & Meteor Showers:** 100% offline Sun, Moon (with illumination %), Venus, Mars, Jupiter, Saturn, and **8 active major meteor shower radiants** (Quadrantids, Lyrids, Eta Aquariids, Perseids, Orionids, Leonids, Geminids, Ursids).

### Smart Sky-Watching & Creative Tools
- **3D Sky Trajectory Trails & Off-Screen Edge Guide Arrows:** Past contrails, predicted flight/orbital arcs, rocket ascent plumes, and perimeter guide arrows pointing you toward tracked targets.
- **Live `"HEADS UP!"` Proximity Alerts:** Automatic dismissible alert banner when ISS/Tiangong rises above `10°`, a rocket launches, or a rare helicopter/military aircraft passes nearby.
- **Sky Rewind (`REWIND`):** 15-minute local rolling ring buffer so you can scrub backward in time to see what just flew over your roof.
- **SkyDex & AR Sky Postcards (`SKYDEX` / `SNAP AR`):** Log sightings to Room, unlock 7 collectible badges, capture real live camera AR photos composited with frosted avionics telemetry cards to `Pictures/LookUp`, and share with 1 tap.
- **Heads Up! Pass Predictor & Weather (`PASSES`):** On-device SGP4 48-hour ISS/Tiangong overhead pass predictions (`★ VISIBLE` sunlit dark-sky indicator), upcoming rocket launches, 1-tap Calendar reminders, and live **Open-Meteo** cloud cover & visibility briefing.
- **Eyes-Free Voice Sky Spotter (`VOICE`):** Android `TextToSpeech` announces newly locked sky objects aloud with smart cooldown deduplication.
- **Night Vision (Red-Light Astronomy Mode):** 1-tap deep crimson HUD palette that preserves dark-adapted night vision.
- **Layered Compass Calibration:** Automatic `GeomagneticField` True North declination, adaptive smoothing, magnetic interference alerts, **1-tap Sun/Moon visual lock**, and manual `-5° / -1° / +1° / +5°` azimuth nudging.
- **Sky Search (`SEARCH`) & 1-Tap `NEXT` Cycler:** Filter all live targets or cycle through the highest-priority overhead objects with haptic lock-on feedback.
- **Virtual Sky Simulator (`SIM`):** Built-in drag-to-aim animated sky (commercial jets, cargo heavy, medevac helicopter, military C-17, overhead ISS pass, Starlink, Falcon 9 ascent, drone, and real planets) for indoor and emulator testing.

---

## Documentation

- **[Architecture & Technical Reference](docs/ARCHITECTURE.md)** — 30–60 FPS spatial pipeline, math/SGP4/ephemeris formulas, data providers, Room schema, and complete module map.
- **[Field & User Guide](docs/USER_GUIDE.md)** — How to use every view mode, calibrate your compass, snap & share AR postcards, configure a local SDR receiver, and understand offline/permission fallbacks.

---

## Requirements & Build Commands

- **Android Baseline:** `minSdk 29` (Android 10+), `targetSdk 35`, `compileSdk 35`
- **Toolchain:** JDK 21 (Eclipse Temurin / Android Studio JBR), Gradle 8.13, Kotlin 2.0.21, Jetpack Compose Material 3, Hilt, Room, CameraX 1.4.0

```powershell
# Run pure-Kotlin spatial, SGP4 orbital, ephemeris, pass predictor & rewind unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APK (app/build/outputs/apk/debug/app-debug.apk)
.\gradlew.bat assembleDebug

# Install & launch over USB or Wireless Debugging (adb)
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.lookup.app/.MainActivity
```

---

## License & Data Attribution

Live data is sourced from zero-key public/community APIs with graceful offline degradation:
- Aviation ADS-B: [airplanes.live](https://airplanes.live), [adsb.fi](https://adsb.fi), [OpenSky Network](https://opensky-network.org), [HexDB.io](https://hexdb.io)
- Orbital & Spaceflight: [CelesTrak](https://celestrak.org), [The Space Devs Launch Library 2](https://thespacedevs.com), [Open Notify](http://open-notify.org)
- Sky Weather: [Open-Meteo](https://open-meteo.com)
