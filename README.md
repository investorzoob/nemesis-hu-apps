# NEMESIS head-unit apps

Source for two NEMESIS packages for Hyundai / Kia / Genesis Gen5W (S5W_M) head units running Android 4.4 (API 19). These packages are meant to be listed in the [NEMESIS Package Store](https://xwtk.cloud/services/nemesis/#package-store).

| Package | Folder | NEMESIS id | Android package | Version |
|---|---|---|---|---|
| [HU Gauges](hu-gauges/) | `hu-gauges/` | `nathan.headunit-gauges` | `com.nathan.hugauges` | 0.10 |
| [BT Scanner](bt-scanner/) | `bt-scanner/` | `nathan.bt-scanner` | `com.nathan.btscanner` | 0.3 |

## What they do

**HU Gauges** shows live gauges, a graph, CSV logging, a timer and a dyno page on the head unit using only signals the unit already receives from the car. No OBD dongle is required. It is read-only: it does not write to CAN, send diagnostics, or flash anything.

**BT Scanner** is a one-screen Bluetooth and Wi-Fi AP probe for the Gen5W unit. It reports what classic discovery, BLE, pairing, SPP and GATT the head unit actually allows, can pair a classic device such as an OBDLink MX+ from the head unit (including numeric passkey confirmation and root fallbacks), can start or stop a Wi-Fi hotspot, and can export a timestamped log (including to a USB stick). It does not write to the car.

## Install via USB / NEMESIS

NEMESIS must already be installed on the head unit.

1. Build the USB zip with each folder's `build.sh`, or use a pre-built `HU-Gauges-USB-0.10.zip` / `BT-Scanner-USB-0.3.zip`.
2. Format a USB stick as FAT32 or exFAT and leave it empty.
3. Unzip the USB archive to the **root** of the stick so `NEMESIS.data` and `packages/` are at the top level, not inside a folder.
4. Plug the stick into the head unit and install the package through NEMESIS (USB install). After testing, uninstall from NEMESIS to confirm the unit returns to how it was.

Each folder also has a store-format package descriptor in `pkg/NEMESIS.data` (descriptor 1.2, with favicon) for the NEMESIS Package Store.

## Building

You need a JDK, Android SDK build-tools and `platforms/android-34`, and [NEMESIS `make_nemesis_package.py`](https://github.com/xwtk/hmg_nemesis).

Create a local release keystore in each app's `keystore/` directory (this folder is gitignored). Set `JAVA_HOME`, `ANDROID_HOME` (or `ANDROID_SDK`), `NEMESIS_PACKAGER`, and the app's keystore password environment variable (`HUGAUGES_KEYSTORE_PASS` or `BTSCANNER_KEYSTORE_PASS`). Then run `./build.sh` in that app folder.

Do not commit keystores, passwords, APKs, or signing keys.

## License

- **HU Gauges** is licensed under the GNU General Public License v3.0. See [hu-gauges/LICENSE](hu-gauges/LICENSE).
- **BT Scanner** is licensed under the MIT License. See [bt-scanner/LICENSE](bt-scanner/LICENSE).

## Stinger version (branch `stinger`)

The `stinger` branch of this fork carries a Kia Stinger (2022, Gen5W) adaptation of HU Gauges (`com.zubie.stingergauges`, NEMESIS id `zubie.stinger-hu-gauges`) in `hu-gauges/`, plus HMG-API menu-tile mods in `hu-gauges/hmgapi/`. See [hu-gauges/README.md](hu-gauges/README.md#stinger-version). `main` stays in step with upstream.
