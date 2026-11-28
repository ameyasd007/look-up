# Look Up — Field & User Guide

Welcome to **Look Up**! This guide covers how to get the best accuracy outdoors, explore every view mode, and use all of the sky-watching tools.

---

## 1. Switching Between the 3 View Modes

Use the **top-right segmented toggle** (`DOME | AR | RADAR`) anytime:

- **`DOME` (Virtual Sky Dome):** Best for sweeping the whole sky at a glance, using indoors, or checking what is behind clouds. Shows horizon rings, elevation lines (`15°–75°`), cardinal markers, and your horizon-stabilized roll/pitch sight.
- **`AR` (Sky Glass Live Camera):** Overlays live floating callout tags, 3D contrail/orbital ribbons, and off-screen edge arrows directly onto your back camera feed.
  - **Pinch to Zoom:** Zoom up to 6× on distant aircraft—**Look Up** automatically rescales the camera FOV so labels stay aligned.
  - **`CV LOCK` (Optical CV Snap):** When enabled, an emerald bracket appears whenever the camera detects a high-contrast bright dot (night satellite/landing light) or dark aircraft silhouette near your center sight.
- **`RADAR` (360° Polar Sky Radar):** Top-down scope centered on your position. The glowing wedge shows the exact direction your phone is pointing. Tap any blip to inspect it.

---

## 2. Color & Reticle Key

| Category | Color (Day/Twilight) | Reticle Shape |
| :--- | :--- | :--- |
| **Flights (Aircraft / Helicopters / Military)** | Electric Cyan | Diamond |
| **Space (ISS / Tiangong / Hubble / Starlink)** | Starlight Violet | Orbital Ring |
| **Rockets (Upcoming & In-Flight Launches)** | Flame Amber | Double Ring + White Core |
| **Drones (Local BLE Remote ID)** | Radar Emerald | Corner Brackets |
| **Planets, Moon, Sun & Meteor Showers** | Celestial Gold | Glowing Halo |

> **Tip:** Tap any **category filter chip** along the top (`Flights`, `Space`, `Rockets`, `Drones`, `Planets & Moon`) to show/hide that layer. Each chip displays a live count of objects currently in range.

---

## 3. Compass Calibration & Beating Magnetic Drift

Phone magnetometers can drift by `5°–15°` near cars, buildings, or metal roofs. **Look Up** handles this in three ways:
1. **Automatic True North:** Geomagnetic declination is applied automatically from your GPS coordinates.
2. **Interference Alert:** If your phone reports low compass accuracy, an amber **`COMPASS INTERFERENCE`** banner appears—wave the phone in a gentle figure-8 motion, or tap the banner to calibrate.
3. **1-Tap Sun/Moon Lock & Manual Nudge:** Tap the **target icon** (top-right) to open Calibration:
   - Point your center crosshair at the **Moon** (or briefly align with the Sun's glare edge—never stare directly at the Sun) and tap **Lock Crosshair** for `< 1°` alignment.
   - Or use **`-5° / -1° / +1° / +5°`** to fine-tune azimuth alignment while looking at a visible jet in **AR** mode.

---

## 4. Power Features Along the Bottom Bar

- **`SEARCH`:** Filter every live flight, space station, rocket, drone, or planet in range by callsign, route, airline, or name. Tap the crosshair icon on any result to lock **Off-Screen Edge Guide Arrows** onto it.
- **`NEXT`:** 1-tap cycler that jumps through the highest-priority rockets, space stations, and overhead aircraft one by one—just follow the perimeter edge arrow!
- **`SKYDEX`:** Your personal sky journal. Tap any object → **`Log SkyDex`** to record sightings and unlock all 7 badges (*First Contact*, *Aviation Spotter*, *Orbital Spotter*, *Rocket Watcher*, *Drone Hunter*, *Stargazer*, *Night Owl*).
- **`SNAP AR` / Save Telemetry Sky Postcard:** Captures your real live camera sky photo (in AR mode) or a stylized radar card (in Dome/Radar mode) with a frosted avionics telemetry watermark into `Pictures/LookUp`. Tap **`SHARE`** on the confirmation banner—or the share icon inside **SkyDex**—to send it anywhere.
- **`PASSES`:** Opens your **Heads Up** sky briefing:
  - Live **Open-Meteo** cloud cover %, visibility (km), and wind speed.
  - On-device SGP4 **48-hour ISS & Tiangong overhead passes** (`★ VISIBLE` marks sunlit passes against a dark sky).
  - Upcoming global **Rocket Launches** with 1-tap Calendar Reminders.
- **`REWIND`:** Opens the **15-minute Sky Rewind** time-scrubber. Heard a loud jet roar and ran outside too late? Scrub backward to see exactly what just flew over your house, then tap **`JUMP LIVE`**.
- **`VOICE`:** Turns on the **Eyes-Free Voice Sky Spotter**—**Look Up** calmly announces each newly locked flight, space station, rocket, drone, or planet aloud so you can keep your eyes on the sky.
- **Night Vision (Moon icon at top-right):** Flips the entire UI, Virtual Dome, AR tint, and sheets into deep red-light astronomy mode to preserve dark-adapted night vision.

---

## 5. Testing Indoors with Virtual Sky Simulator

Tap **`SIM`** in the bottom-right corner (or toggle **Virtual Sky Simulator** in Settings):
- **Drag anywhere on screen** to pan smoothly across the sky without needing to hold the phone up.
- Spawns an animated demo sky relative to your location: `UAL892` Boeing 787-9 (`SFO → NRT`), `GEC8410` Boeing 777F Cargo, `LIFEF1` Airbus H145 Medevac Helicopter, `RCH401` C-17 Military Transport, an overhead **ISS (ZARYA)** pass, **Starlink**, an ascending **Falcon 9** launch plume, a nearby **DJI Mavic 3 Pro** Remote ID drone, plus the real astronomical Sun, Moon, planets, and active meteor showers.

---

## 6. Optional Local SDR (`dump1090` / `tar1090`) Receiver

If you run a Raspberry Pi RTL-SDR ADS-B receiver on your home Wi-Fi:
1. Open **Settings** (gear icon, top-right).
2. Under **Optional Local SDR / dump1090 Receiver**, paste your receiver's `aircraft.json` URL (e.g., `http://192.168.1.50/tar1090/data/aircraft.json`).
3. **Look Up** will query your local receiver first for ultra-low-latency radio tracking and automatically fall back to public ADS-B APIs when you leave home.

---

## 7. Permissions & Offline Graceful Degradation

| Scenario | How Look Up Responds |
| :--- | :--- |
| **No Camera Permission** | Virtual Sky Dome and 360° Polar Radar work completely; tapping **`AR`** prompts politely for camera access. |
| **No Location Permission** | Falls back to a default observer coordinate so orbital, celestial, and Simulator modes remain usable; granting Location unlocks local live flights & exact local horizon passes. |
| **No Bluetooth Permission** | Local Drone Remote ID stays disabled (opt-in inside Settings); all other categories work normally. |
| **Offline / Airplane Mode** | Cached **SGP4** satellites (ISS, Tiangong, Hubble, bright sats), **Sun/Moon/Planets**, **Meteor Showers**, and **BLE Drone Remote ID** continue operating 100% offline. |
