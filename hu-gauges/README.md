# Stinger HU Gauges

## Stinger version

This `stinger` branch of the fork adds the Kia Stinger (2022, Gen5W) adaptation of HU Gauges. `main` stays the untouched upstream code so it can keep syncing with [nathanflippi-rgb/nemesis-hu-apps](https://github.com/nathanflippi-rgb/nemesis-hu-apps).

**What changed from the G70 version**

- New Android id `com.zubie.stingergauges` (sources in `src/com/zubie/stingergauges`) and NEMESIS id `zubie.stinger-hu-gauges`, so it installs next to the original instead of replacing it. App name: **Stinger Gauges**.
- Stinger layouts and profiles (a "Stinger OEM" layout, 2.5T RWD dyno profile) and Stinger performance/custom pages.
- Signed with the v1 SHA-1 scheme the KitKat head unit needs (`BUILDING.md`); signing keys are never committed.
- Still read-only toward the car. On the Stinger, 0.12 showed outside temp LIVE (55 °F). 12V charge still needs a valid percentage from the battery sensor or BCM.

**Install options** (park first; NEMESIS must already be installed)

1. **NEMESIS app package (recommended).** `./build.sh` or a release zip: put `NEMESIS.data` and `packages/` on the root of a FAT32/exFAT stick and confirm in NEMESIS.
2. **HMG-API tile + star key, installed through NEMESIS.** With [HMG-API](https://github.com/Open-HMG/HMG-API) 1.1.0+ installed, `hmgapi/` builds `stinger-gauges-shortcut` (tile and star key for the app from option 1) and `stinger-gauges` (bundles the app; use instead of option 1, not with it) and wraps them as NEMESIS packages. See [hmgapi/README.md](hmgapi/README.md).


Gauges, a live graph, CSV logging, a performance timer and a physics dyno for a **2022 Kia Stinger** Gen5W head unit (Android 4.4 / API 19, 1920×720). It is a fork of [HU Gauges](https://github.com/nathanflippi-rgb/nemesis-hu-apps/tree/main/hu-gauges), retargeted so it does not overwrite the original `com.nathan.hugauges` package.

**Read-only toward the car.** Every call to a car service goes through one allowlist gate (`VehicleSource.call`), plus passive drive-mode (`BcmDriveMode`) and climate (`DatcOutsideTemp`) listeners. The gate only allows getter names. The app never writes to CAN, never sends diagnostics and never flashes anything.

The head unit does **not** provide RPM or boost. Those do not appear as live gauges. Demo mode and the dyno rpm axis (if you enter a gear) are estimates only.

On the Stinger, 0.12 showed outside temp LIVE at 55 °F via `IDATCListener.onTemperatureInformation`. 12V charge still has no valid percentage: `hscan.getBatSoc` −1, `getBatSoc_M` −1, `getBatSocSegment` 255.

## What's new in 0.12 (outside temp from the climate listener, 12V SoC from BCM)

Live 0.11 on the Stinger: outside temp and 12V charge still showed NO DATA. `dumpsys com.hkmc.micom.datc` had outside temp (`mAmbientTempF: 59.0`); `DATCManager` on this firmware has no `getAmbientTempF/C` getter. `hscan.getBatSoc` stayed invalid (`-1`, dumpsys `mBatterySoc: 255`) after the car sat undisturbed for over 4 hours.

- **Outside temp** is taken from the climate service's push: `DATCManager.addDATCListener` → `onDatcStatus` → `DatcStatus.getAmbientTempF/C`, and `addTemperatureListener` → `onOuterTempChanged` / `onAllTemperatureChanged`. Listeners are built with a Java dynamic proxy (no HKMC SDK jar). If a listener type is a class rather than an interface, the same `DatcStatus` is read from an `IDATCListener` binder, with transaction codes looked up by name. Existing getter and hscan fallbacks stay. Listeners are removed when the car sleeps or the source is closed, and registered again on wake.
- **12V charge** tries `hscan.getBatSoc` first, then BCM `getBatSoc_M` and `getBatSocSegment` when the value is 0–100. `getSocStatus` is a status flag (live car: 0), not a charge percent, so it is listed in Extra readings only. Extra readings also show `hscan.getBATSNSRState` / `Invalid` / `Error`.
- Still read-only: listener registration only receives pushes; new names on the allowlist are getters.

## What's new in 0.11 (12V charge, outside temp, sleep after ignition off)

- **Sleeps after the car is switched off.** Before 0.11 the 20-per-second poll loop and the GPS request ran for as long as the app process lived, ignition off included, which can keep the head unit and the car's modules awake and drain the 12V battery. Now `CarPower` puts polling to sleep when no car signal (speed, gear or odometer) has been readable for 60 s, when the screen is off and the car is not moving for 30 s, when no Stinger Gauges screen is showing and the car is not moving for 2 min, or at system shutdown. While asleep, GPS updates are removed, any drive log is closed, and the car is read once every 10 s only to notice it waking up. Polling comes back at full rate when the car moves, a car signal returns, the screen comes on, or a Stinger Gauges screen opens. Self-test shows the state on the **Polling:** line, and the saved report includes it.
- **12V charge says why it is missing.** `hscan.getBatSoc` is the battery sensor's state of charge (a percentage), not a voltage. After the battery is disconnected the sensor reports an invalid value until it relearns, which needs the car to sleep undisturbed for several hours. 0.10 dropped out-of-range values silently and showed "not found"; 0.11 shows the rejected raw value in the Raw column and the reason in the Source column (for example `hscan.getBatSoc - invalid 255 (battery sensor not learned?)`), or what the head unit service threw.
- **Outside temp says why it is missing**, and tries `DATC.getAmbientTempC` (already on the allowlist, never called before) before the hscan fallbacks.
- **Extra readings** now list `hscan.getBatSoc`, and a getter that returns nothing shows why (`no such getter on this firmware`, `threw RemoteException: …`) instead of only "no value".
- Still read-only toward the car: no new getters beyond the allowlist, nothing sent to the car. Drive-mode listener unchanged (it only receives pushes).
- **Not run on the car yet.** To confirm the battery-drain part, measure the parked current draw with a clamp meter on the battery negative cable, car locked for 30 min, with 0.10 installed and then with 0.11.

## Package ids

- Android application id: `com.zubie.stingergauges`
- NEMESIS package id: `zubie.stinger-hu-gauges`
- Home-screen label: **Stinger Gauges**

Stinger Cockpit Launcher is pointed at this new id, so the HU Gauges tile opens this app.

## What you get

Layouts (Street, **Stinger OEM**, JB4 Classic, Drag, Cruise, OEM+ Sport / Comfort), chrome-bezel and JB4 dial styles, a graph, CSV logs, a 0–60 timer, a launch-ready checklist (read-only), and a physics dyno with 2022 US Stinger engine/drive presets:

| Profile | Ratios | Final drive | Dyno weight (curb + 200 lb) |
|---|---|---|---|
| 2.5T RWD (GT-Line, 300 hp / 311 lb-ft) | 3.964 … 0.565 | 3.538 | 3,811 lb (curb 3,611) |
| 2.5T AWD (GT-Line) | same as 2.5T | 3.538 | 4,014 lb (curb 3,814 **estimated**) |
| 3.3TT RWD (GT1/GT2, 368 hp / 376 lb-ft) | 3.665 … 0.556 | 3.538 | 4,029 lb (curb 3,829) |
| 3.3TT AWD (GT1/GT2) | same as 3.3TT | 3.538 | 4,223 lb (curb 4,023) |

Wheelbase default is 2.906 m (114.4 in). Units are mph and °F. Cd 0.30 is published; frontal area 2.14 m² is assumed. Commonly listed 3.3TT redline is 6,800 rpm (used only in demo / the decorative Performance page, which still shows RPM as unavailable).

## Install

NEMESIS is required (`S5W_M`, firmware 250818 or later). Park, unzip `Stinger-HU-Gauges-USB-0.12.zip` so `NEMESIS.data` and `packages/` are on the USB root, plug in after the nav screen is up, and confirm install. Or use the combined Stinger Cockpit bundle zip (`type=list`) and install both packages from the Package Store.

This build uses a **new local key** (`CN=Stinger HU Gauges`). It cannot update the original HU Gauges app. Uninstall that first if it is present, then install this package with `type=install`.

## License

[GPL-3.0](LICENSE). See [NOTICE](NOTICE). See [BUILDING.md](BUILDING.md) to build from source.

Upstream: https://github.com/nathanflippi-rgb/nemesis-hu-apps
