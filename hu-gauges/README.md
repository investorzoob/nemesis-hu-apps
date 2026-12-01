# Stinger HU Gauges

## Stinger version

This `stinger` branch of the fork adds the Kia Stinger (2022, Gen5W) adaptation of HU Gauges. `main` stays the untouched upstream code so it can keep syncing with [nathanflippi-rgb/nemesis-hu-apps](https://github.com/nathanflippi-rgb/nemesis-hu-apps).

**What changed from the G70 version**

- New Android id `com.zubie.stingergauges` (sources in `src/com/zubie/stingergauges`) and NEMESIS id `zubie.stinger-hu-gauges`, so it installs next to the original instead of replacing it. App name: **Stinger Gauges**.
- Stinger layouts and profiles (a "Stinger OEM" layout, 2.5T RWD dyno profile) and Stinger performance/custom pages.
- Signed with the v1 SHA-1 scheme the KitKat head unit needs (`BUILDING.md`); signing keys are never committed.
- Still read-only toward the car, and not run on a Stinger yet.
- The Stinger splash image (`res/drawable-nodpi/splash.jpg`) is **not** on this branch (a binary file the push tool could not carry); the upstream splash is used until it is added.

**Install options** (park first; NEMESIS must already be installed)

1. **NEMESIS app package (recommended).** `./build.sh` or a release zip: put `NEMESIS.data` and `packages/` on the root of a FAT32/exFAT stick and confirm in NEMESIS.
2. **HMG-API tile + star key, installed through NEMESIS.** With [HMG-API](https://github.com/Open-HMG/HMG-API) 1.1.0+ installed, `hmgapi/` builds `stinger-gauges-shortcut` (tile and star key for the app from option 1) and `stinger-gauges` (bundles the app; use instead of option 1, not with it) and wraps them as NEMESIS packages. See [hmgapi/README.md](hmgapi/README.md).


Gauges, a live graph, CSV logging, a performance timer and a physics dyno for a **2022 Kia Stinger** Gen5W head unit (Android 4.4 / API 19, 1920×720). It is a fork of [HU Gauges](https://github.com/nathanflippi-rgb/nemesis-hu-apps/tree/main/hu-gauges), retargeted so it does not overwrite the original `com.nathan.hugauges` package.

**Read-only toward the car.** Every call to a car service goes through one allowlist gate (`VehicleSource.call`), plus one passive drive-mode listener (`BcmDriveMode`). The gate only allows getter names. The app never writes to CAN, never sends diagnostics and never flashes anything.

The head unit does **not** provide RPM or boost. Those do not appear as live gauges. Demo mode and the dyno rpm axis (if you enter a gear) are estimates only.

This has **not** been run on a Stinger yet.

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

NEMESIS is required (`S5W_M`, firmware 250818 or later). Park, unzip `Stinger-HU-Gauges-USB-0.10.zip` so `NEMESIS.data` and `packages/` are on the USB root, plug in after the nav screen is up, and confirm install. Or use the combined Stinger Cockpit bundle zip (`type=list`) and install both packages from the Package Store.

This build uses a **new local key** (`CN=Stinger HU Gauges`). It cannot update the original HU Gauges app. Uninstall that first if it is present, then install this package with `type=install`.

## License

[GPL-3.0](LICENSE). See [NOTICE](NOTICE). See [BUILDING.md](BUILDING.md) to build from source.

Upstream: https://github.com/nathanflippi-rgb/nemesis-hu-apps
