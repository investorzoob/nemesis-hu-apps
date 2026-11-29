# HU Gauges (NEMESIS package `nathan.headunit-gauges`)

Gauges, a live graph, CSV logging and a performance timer for the Gen5W (S5W_M) head unit on Hyundai, Kia and Genesis cars, using only data the head unit already gets from the car through MICOM. No OBD dongle is needed.

**Read-only.** Every call to a car service goes through one allowlist gate (`VehicleSource.call`), plus one passive drive-mode listener registration (`BcmDriveMode`). The gate only allows getter names and refuses anything that starts with set, request, req, reset, send, write or clear. The app never writes to CAN, never sends diagnostics and never flashes anything.

## Signals
| Signal | Service and getter |
|---|---|
| Speed | tm_hscan `getCarSpeed(0)`, then BCMManager `getSpeed_KMHUnit`/2, then VehicleInfoManager `getVehicleSpeed` |
| Throttle pedal | tm_hscan `getAccelPdlVal` (auto or manual calibration to %) |
| Brake pressure | tm_hscan `getCylPrsrVal` (raw, scaled to % with calibration) |
| Steering angle | tm_hscan `navi_getSasAngleVal` (signed, 0.1°), then `getSasAngleVal` |
| Gear / P | micom.system `getGearPStatus`, tm_hscan `getGearPosition` |
| Parking brake | micom.system `getEPBStatus`, then `getParkingBrakeStatus` |
| Drive mode | passive `IBCMListener.onDriveModeChanged` registered on `com.hkmc.micom.bcm` (BCM `getDriveMode()` is NOT called: it sends a MICOM request) |
| GPS speed | Android LocationManager GPS provider (timer cross-check only) |
| Odometer | tm_hscan `getOdometer` |
| Outside temp | DATC `getAmbientTempF` / DatcStatus |
| 12V charge | tm_hscan `getBatSoc` |
| Derived | longitudinal g (from speed), lateral g estimate (speed² · tan(steer/ratio) / wheelbase), trip distance |

The Self-test tab shows which of these your car reports, their raw values and how often they update.

## What's new in 0.9 (HMG-API launch)
- Same gauges as 0.8. The app can now also be installed as an HMG-API mod, so it can
  appear as a tile in the head unit's app menu and as a star-key action, without
  opening NEMESIS Manager. The original NEMESIS package still works on its own.
- Uninstalling the HMG-API mod puts the menu and star-key entries back to stock and
  removes this app (if it was installed by the mod). Stay read-only toward the car.

## What's new in 0.8 (G70 cluster look)
- New "G70 Cluster dial" style, drawn after photos of a 2022 G70 analog cluster: black face, thick brushed-chrome bezel,
  white numerals and fine ticks, red/orange lit sweep up to a white needle, chrome centre cap, optional thin blue glow arc
  (gauge colour Blue) and red zone (gauge zones). Speed dials add the small inner km/h scale and a small bottom sub-dial,
  which shows 12V charge because fuel level is not a confirmed head-unit signal.
- New "G70 MID panel" style: gear (A + letter in D, M + number if the car ever reports manual gears), outside temp (shows
  "--" until confirmed), Driving Info bar list (throttle, brake, steering, accel g) in blue, trip / drive mode (red, only
  when the car reports one) / odometer.
- New "G70 OEM" layout: speedometer 0-180 mph left, MID panel centre, right dial = THROTTLE % (the real cluster's tach is
  not reproduced: the head unit has no RPM signal). Added after Street; existing layouts are untouched.

## What's new in 0.7 (matches OBD Gauges v1.0.5)
- Same look as the phone app's JB4 gauge style: 240° dials with coloured arc, silver bezel, zone ring, glowing blue hub,
  slim needle and segmented bar; dark graph tiles with a live trace. Quantico Bold Italic font (SIL OFL, assets/fonts).
- Built-in layouts redone like the phone app's landscape presets, using only signals the head unit really gives:
  Street (default), JB4 Classic, Drag, Cruise, plus OEM+ Sport / Comfort (drive-mode dial removed).
- Per-gauge colour (gauge menu → Colour) and colour zones (green/orange/red) for JB4 styles.
- Tab bar moved to the bottom, selected tab in red, status line (LIVE/DEMO, Hz, layout) like the phone app.
- Not shown, no source on the head unit: RPM, boost, other engine data, Dragy, LED lights. Drive mode is hidden from the
  gauge picker until a source is confirmed; outside temp is marked "unconfirmed".
- Self-test, diag/BT probes, parking-brake learn and extra readings are unchanged from 0.6. Still read-only.

## What's new in 0.6 (from the second in-car self-test)
- Outside temp: falls back to hscan getTemperatureF / getTemperatureC (found by the probe) when the climate service gives nothing.
- Self-test "Extra readings": raw values of 15 probe-found getters (temperature, longitudinal accel sensor, steering speed, engine run time, fuel level, both parking-brake readings, three drive-mode candidates), with first → now and change counts, also in the saved report.
- Parking brake: Settings > Calibration > "Parking brake is ON now (learn)" stores which raw value means applied (v0.4/0.5 guessed 2; the car reports 1 when parked).
- Safety: the getter gate now also refuses any method that returns nothing (a void "getter" is really a request to the car).
- Bluetooth: report says plainly that BLE is off in the head unit's stack when the GATT service isn't running, and whether classic discovery actually started.

## What's new in 0.5 (fixes from the first in-car self-test)
- Diag probe no longer crashes (v0.4 hit NoClassDefFoundError on a Bluetooth log-filter interface); it falls back to the method names in the AIDL Stub and skips what it can't load.
- New probe section: every method name on the car-service managers the gauges use (hscan, system, BCM, VehicleInfo, DATC, power), with temperature/drive-mode/engine names highlighted, to find getters for outside temp and drive mode. Names only, nothing called.
- Self-test "Save report to USB" runs the probe first and includes the full probe output.
- BLE scan waits 1.5 s after classic discovery and retries up to 3 times; the report says whether the head unit's GATT (BLE) service is running.

## What's new in 0.4
- Auto-hide top bar + touch lock: after 10 s with no touch (editable, reset to default) the tabs hide, the gauges go full screen and taps, long-presses and swipes are ignored. Double-tap anywhere unlocks; any touch restarts the timer. Modes: Auto-hide (default), Always hidden (double-tap still shows the tabs for the timeout), Always shown. Optional small lock icon; a REC/PULL tag shows while locked if a log is recording. Never hides on Settings or Self-test, while editing the dashboard, or with a dialog or menu open.
- Settings > Tabs & screen lock: show/hide each tab and reorder them. Settings can't be hidden. Hidden tabs keep working in the background (logging, auto-log, timer, dyno recorder, theme swap all run in the background service loop).

## What's new in 0.3
- Self-test > **Diag probe** (read-only): lists the head unit's binder services and interface names, the method names on those interfaces that look like trouble-code functions (never called), system classes and app components with diagnostic names. Save the report to USB. Auto-clear is not included: no public evidence that the head unit can clear ECU codes.
- Self-test > **BT probe** (read-only): Bluetooth adapter presence and state, BLE feature flag, paired devices, and a user-confirmed 10 s classic + 10 s BLE scan that flags OBDLink, Dragy and ELK-BLEDOM/BanlanX devices. Never turns Bluetooth on, pairs, connects or changes discoverability.

## What's new in 0.2
- OEM+ Sport (red) and OEM+ Comfort (white/blue) G70-cluster presets, plus Street, Drag and Cruise; splash screen; duplicate gauge, reset layout to preset.
- Drive-mode theme swap: Sport -> OEM+ Sport, Comfort/Eco/Snow/Default -> OEM+ Comfort, each raw value remappable, toggle off, manual ◐ button fallback.
- Auto-log pulls on the throttle pedal (80 % start, 0.3 s hold, 3 s pre-buffer, stop under 30 % for 3 s, 120 s max; all editable, reset to defaults). Files are named `pull_<date>_<time>_pk_<mph>_<g>_<whp>.csv`.
- Issue markers: pedal drop mid-pull, brake in pull, speed plateau at WOT, accel dip, possible wheelspin, steering at WOT. Events list, PNG/CSV export.
- Physics dyno (mass, Cd·A, rolling resistance, drivetrain loss, SAE J1349): enter the gear for an rpm/torque axis, otherwise power vs speed. Save, compare up to 4, PNG/CSV export.
- Timer: GPS cross-check, 1-ft rollout option, live splits, accuracy estimate.

## Build
`./build.sh` uses JDK 17 and Android build-tools 34, and targets API 19. It writes the APK, the store zip and the USB installer zip to `../nemesis-gauges-out`. The signing keystore is created in `keystore/` on the first build. Keep it private; it is not part of the source zip.

## Install
Unzip `HU-Gauges-USB-0.6.zip` to the root of a FAT32 USB stick and plug it in with NEMESIS installed.

License: GPL-3.0
