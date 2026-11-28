# Look Up — Technical Architecture & Reference

This document details the internal architecture, mathematical engines, data providers, persistence layer, and UI rendering pipeline of **Look Up** (`com.lookup.app`).

---

## 1. High-Level Spatial Pipeline

**Look Up** decouples slow network polling (8s–15m intervals) from a fast, pure-Kotlin **On-Device Spatial Engine** that propagates, projects, and declutters every object smoothly in real time.

```mermaid
flowchart TD
    subgraph Providers["Pluggable Data Providers (Zero-Key)"]
        ADSB["AviationProvider (Local SDR -> airplanes.live -> adsb.fi -> OpenSky + HexDB)"]
        TLE["OrbitalProvider (CelesTrak TLE -> Room Cache + Offline Seed)"]
        LL2["LaunchProvider (Launch Library 2)"]
        CREW["SpaceCrewProvider (Open Notify)"]
        DRONE["DroneRemoteIdProvider (BLE ASTM F3411 0xFFFA)"]
        WEATHER["SkyWeatherProvider (Open-Meteo)"]
        SIM["VirtualSkySimulator (Animated Indoor/Emulator Sky)"]
    end

    subgraph Engine["On-Device Spatial & Physics Engine"]
        REPO["SkyRepository (Unified SkyObject sealed hierarchy)"]
        DR["DeadReckoning (Aircraft/Drone extrapolation + trails)"]
        SGP4["Sgp4Propagator (J2/drag Kepler + GMST + Sunlit check)"]
        EPH["CelestialEphemeris (Sun, Moon, 4 Planets + 8 Meteor Showers)"]
        GEO["GeoMath (WGS-84 -> ECEF -> Observer ENU -> Az/El/Range)"]
        SENSOR["OrientationEngine (Rotation Vector + GeomagneticField + Adaptive Filter)"]
        PROJ["CameraProjection (True-FOV Pinhole + Roll + Spring Decluttering)"]
        REWIND["SkyRewindBuffer (15-min 180-frame ring buffer)"]
    end

    subgraph UI["Adaptive Sky Glass UI (Jetpack Compose)"]
        DOME["VirtualSkyDomeBackground + SkyHudVectorOverlay"]
        AR["SkyArCameraView (CameraX + Camera2 FOV + OpticalCvSnapAnalyzer)"]
        RADAR["SkyRadarScope (360° Polar PPI Scope)"]
        SHEETS["TargetDetail / SkyDex / SkySchedule / SkySearch / Calibration / Settings"]
    end

    ADSB --> REPO
    TLE --> REPO
    LL2 --> REPO
    CREW --> REPO
    DRONE --> REPO
    SIM -.-> REPO
    REPO --> DR
    REPO --> SGP4
    EPH --> GEO
    DR --> GEO
    SGP4 --> GEO
    REPO --> REWIND
    SENSOR --> PROJ
    GEO --> PROJ
    PROJ --> DOME
    PROJ --> AR
    PROJ --> RADAR
    WEATHER --> SHEETS
    REPO --> SHEETS
```

---

## 2. Package & File Map (`app/src/main/java/com/lookup/app/`)

### Core Domain (`core/model/`)
| File | Responsibility |
| :--- | :--- |
| `GeoModels.kt` | `GeoPoint`, `HorizontalCoordinate`, `DeviceOrientation`, `UnitSystem`, `SkyCategory`, `SkyViewMode` (`VIRTUAL_DOME`, `AR_CAMERA`, `RADAR_MAP`), `TrajectoryPoint`, `ProjectedSkyTarget`, `CalibrationOffset` |
| `SkyObject.kt` | Sealed hierarchy: `Aircraft`, `Satellite`, `RocketLaunch`, `Drone`, `CelestialBody` (+ `AircraftKind`, `SatelliteGroup`, `CelestialKind`) |

### Pure-Kotlin Math & Physics Engine (`core/math/`)
| File | Responsibility |
| :--- | :--- |
| `GeoMath.kt` | WGS-84 ↔ ECEF (Bowring's method) ↔ local Observer ENU → `(azimuthDeg, elevationDeg, slantRangeMeters)`, Bennett atmospheric refraction, spherical great-circle angular separation & destination projection |
| `DeadReckoning.kt` | Velocity-vector kinematic extrapolation for aircraft (up to 45s) & drones (up to 15s), contrail/predicted path builder, and ascending rocket plume arc builder |
| `Sgp4Propagator.kt` | Standard NORAD 2-line TLE parser, Brouwer-Lyddane J2 secular precession + first-order drag + Kepler solver, GMST ECI→ECEF transform, cylindrical Earth-shadow sunlight check, orbital sky arc builder |
| `PassPredictor.kt` | On-device 48-hour overhead pass scanner (`elevation >= 10°`, `maxEl >= 15°`) combining SGP4 with solar twilight depression (`Sun < -5°`) to flag naked-eye visible passes |
| `CelestialEphemeris.kt` | Offline Schlyter/Meeus ephemeris for Sun, Moon (with topocentric parallax & illumination phase %), Venus, Mars, Jupiter, Saturn, plus 8 calendar-active major meteor shower radiants |
| `CameraProjection.kt` | 3D tangent-plane pinhole frustum projection with device roll compensation + iterative spring-repulsion label decluttering with bounded leader-line drift |
| `UnitFormatter.kt` | Unit conversion and formatting across `AVIATION` (ft/kts/nm + km for space), `METRIC`, and `IMPERIAL`, plus `T-minus / T+` mission clocks |

### Sensors, Storage & Theme (`core/sensors/`, `core/database/`, `core/ui/theme/`)
| File | Responsibility |
| :--- | :--- |
| `OrientationEngine.kt` | Fuses `TYPE_ROTATION_VECTOR` (or Accel+Mag fallback) into True-North back-camera pointing `(az, pitch, roll)` using `GeomagneticField` declination, adaptive gain smoothing, and calibration offsets |
| `LocationEngine.kt` | `FusedLocationProviderClient` GPS stream with clean fallback to default anchor when permission or fix is unavailable |
| `PreferencesStore.kt` | Jetpack DataStore persistence for units, category filters, simulator, BLE drone scan, trails, edge arrows, Night Vision, Optical CV Snap, Voice Spotter, local ADS-B URL, and calibration offsets |
| `VoiceSpotter.kt` | Android `TextToSpeech` eyes-free sky announcer with 25s per-target cooldown and clean lifecycle shutdown |
| `LookUpDatabase.kt` | Room DB (v2) with `cached_satellites`, `cached_aircraft_meta`, and `skydex_sightings` tables |
| `Theme.kt` | Adaptive Sky Glass Material 3 palette (`SkyPalette`) supporting daylight glass, low-light twilight glass, and true crimson Night Vision astronomy mode |

### Data Layer (`data/` & `di/`)
| File | Responsibility |
| :--- | :--- |
| `AviationProvider.kt` | Fallback chain: optional local `dump1090`/`tar1090` URL → `airplanes.live` → `adsb.fi` → `OpenSky`, rolling 16-point contrail history, lazy `HexDB.io` enrichment cached in Room |
| `OrbitalProvider.kt` | `CelesTrak` TLE sync (`stations`, `visual`, `starlink`) cached 12h in Room + built-in offline seed TLEs (ISS, Tiangong, Hubble) |
| `LaunchProvider.kt` | `Launch Library 2` upcoming/in-flight launches cached 15 minutes |
| `SpaceCrewProvider.kt` | `Open Notify` live ISS & Tiangong crew roster cached 6 hours |
| `DroneRemoteIdProvider.kt` | Passive Android BLE scanner filtering ASTM F3411 Service UUID `0xFFFA` and decoding Basic ID (`0x0`) & Location/Vector (`0x1`) packets |
| `SkyWeatherProvider.kt` | `Open-Meteo` live cloud cover, visibility, and wind speed cached 15 minutes |
| `VirtualSkySimulator.kt` | Animated multi-category synthetic sky anchored to the observer's live coordinates |
| `SkyRepository.kt` | Unified coordinator merging live providers, offline caches, simulator mode, trails, SkyDex Room DAO, and pass prediction |
| `AppModule.kt` | Hilt Singleton DI module providing `Json`, `OkHttpClient`, `LookUpDatabase`, and `SkyCacheDao` |

### Presentation & Feature Layer (`feature/`)
| File | Responsibility |
| :--- | :--- |
| `sky/SkyViewModel.kt` | 30 FPS spatial projection loop, auto-lock reticle, `SkyRewindBuffer` recording, `HeadsUpAlert` proximity detector, `VoiceSpotter` trigger, and UI state holder |
| `sky/SkyScreen.kt` | Main tri-mode HUD (`DOME | AR | RADAR`), permissions, category chips, `NEXT` cycler, `REWIND` scrubber, `SNAP AR` shutter, haptic lock-on, and modal sheets |
| `sky/SkyDomeCanvas.kt` | Virtual Sky Dome background + shared vector HUD (3D trails, leader lines, category reticles, `CV LOCK` bracket, roll/pitch avionics sight) |
| `sky/SkyArCameraView.kt` | CameraX `PreviewView` + `ImageAnalysis`, Camera2 focal-length/sensor FOV extraction, pinch-to-zoom FOV scaling, and live frame bitmap snapshot |
| `sky/OpticalCvSnapAnalyzer.kt` | ~6 Hz Y-plane central ROI luminance contrast detector for visual sky-object lock assistance |
| `sky/SkyRadarCanvas.kt` | 360° Polar Sky Radar PPI scope with rotating FOV cone, animated sweep, heading vectors, and tap-to-inspect |
| `sky/EdgeArrowsOverlay.kt` | Perimeter directional arrows guiding the user toward tracked targets, ISS, and active rocket launches |
| `sky/SkyRewindBuffer.kt` | 15-minute (180-frame @ 5s) rolling ring buffer |
| `details/TargetDetailSheet.kt` | Rich telemetry sheet per `SkyObject` subtype, flight phase badges, ISS crew roster, track/log/postcard actions |
| `skydex/SkyDexSheet.kt` & `SkyPostcardGenerator.kt` | Sightings journal, 7 unlockable badges, MediaStore PNG postcard generator (live AR photo or radar graphic) + 1-tap share |
| `schedule/SkyScheduleSheet.kt` | Open-Meteo sky visibility briefing, 48h SGP4 station passes, upcoming launches, and Calendar reminder intents |
| `search/SkySearchSheet.kt` | Live search across all tracked sky objects with 1-tap `Track & Locate` |
| `calibration/CalibrationSheet.kt` | 1-Tap Sun/Moon calibration lock + manual azimuth nudge (`-5° / -1° / +1° / +5°`) |
| `settings/SettingsSheet.kt` | Unit switcher, Simulator, Trails, Edge Arrows, Night Vision, Optical CV Snap, Voice Spotter, BLE Drone scan, and local SDR URL |

---

## 3. Data Providers & Caching Strategy

| Provider | Endpoint / Transport | Refresh / Cache TTL | Offline Behavior |
| :--- | :--- | :--- | :--- |
| **Local SDR (Optional)** | User LAN `aircraft.json` (`dump1090`/`tar1090`) | 8s poll | Works on LAN without internet |
| **Aviation ADS-B** | `airplanes.live` → `adsb.fi` → `OpenSky` | 8s poll | Graceful offline pill; cached metadata retained |
| **Aircraft Enrichment** | `HexDB.io` (aircraft + IATA route) | 24h Room cache | Served from Room cache |
| **Orbital TLEs** | `CelesTrak` GP TLE (`stations`, `visual`, `starlink`) | 12h Room cache | Propagates 100% offline via SGP4 + seed TLEs |
| **Rocket Launches** | `Launch Library 2` (`upcoming`) | 15m memory cache | Retains last fetched list |
| **Space Crew** | `Open Notify` (`astros.json`) | 6h memory cache | Gracefully omitted if unreachable |
| **Drone Remote ID** | Android BLE `0xFFFA` scan | Real-time (30s prune) | Works 100% offline |
| **Celestial & Showers** | On-device `CelestialEphemeris` | Real-time | Works 100% offline |
| **Sky Weather** | `Open-Meteo` (`cloud_cover`, `visibility`, `wind`) | 15m memory cache | Gracefully omitted if unreachable |

---

## 4. Verification & Automated Tests

Unit tests live in `app/src/test/java/com/lookup/app/core/math/SkyMathEngineTest.kt` and verify:
- WGS-84 ↔ ECEF millimeter round-trip accuracy
- Zenith (`90°`) and cardinal (`0°` North / `45°` elevation) ENU conversions
- NORAD TLE parsing and SGP4 ISS altitude (`~418 km`) & orbital speed (`~7.66 km/s`)
- Offline ephemeris for Sun, Moon, 4 planets, and active calendar meteor showers (`Leonids Radiant`)
- Aircraft dead-reckoning extrapolation & past/predicted trajectory trails
- Pinhole camera projection centering, rear-hemisphere rejection, and spring label decluttering
- Unit formatting (`AVIATION`, `METRIC`, `IMPERIAL`) and rocket `T-minus / T+` clocks
- 48-hour SGP4 ISS pass prediction (`PassPredictor`)
- 15-minute `SkyRewindBuffer` recording and historical frame lookup
