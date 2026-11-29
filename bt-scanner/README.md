# BT Scanner 0.1

A one-screen Bluetooth probe for Nathan's 2022 Genesis G70 Nemesis head unit
(Gen5W, Android 4.4 / API 19, 1920x720 landscape). It reports exactly what
Bluetooth the head unit lets apps use: classic discovery, BLE, SPP, and GATT.

HU Gauges' probe on 2026-11-24 found `startLeScan` refused and no GATT service,
while classic pairing with the phone still worked. This app repeats those checks
and adds an SPP connect test (for an OBDLink MX+ / ELM327) and a GATT service list.

There is no pairing UI, no login, and no writes to the car.

## What it shows

- **Adapter** — enabled state, name, address (if readable), feature flags
  (`bluetooth`, `bluetooth_le`, multiple advertisement), GATT-service status,
  API level, and model/build props.
- **Paired devices** — name, MAC, type (classic / LE / dual), device class.
- **Classic scan** — `startDiscovery` + `ACTION_FOUND`, with RSSI and class.
  If the system refuses discovery, the log says so.
- **BLE startLeScan** — the API 18 scanner, retried up to 3 times (same approach
  as HU Gauges v0.5).
- **BLE Scanner 21+** — `BluetoothLeScanner` if that class exists at runtime.
  On Android 4.4 it should report that the class is not present.
- **Test SPP connect** — tap a device. Tries, in order: secure
  `createRfcommSocketToServiceRecord`, insecure
  `createInsecureRfcommSocketToServiceRecord`, then reflection
  `createRfcommSocket(1)`. If it connects, it sends `ATZ`, `ATI`, and `ATRV`
  and shows the replies (works with OBDLink MX+ / ELM327).
- **Test GATT connect** — tap a device, then list services and characteristics.
- **Log** — every step is timestamped. **Export log** writes a file and, if a
  USB stick is plugged into the head unit, copies it to `<stick>/BtScanner/`.

## Install (Nemesis USB Option 2)

NEMESIS must already be installed on the head unit.

1. Format a USB stick as **FAT32 or exFAT**. Leave it empty.
2. Unzip `BT-Scanner-USB-0.1.zip` to the **root** of the stick so that
   `NEMESIS.data` and `packages/` sit at the top level, not inside a folder.
3. With the car on and parked, plug the stick into the head unit and confirm
   the NEMESIS install prompt. The app is `BT Scanner`.
4. If the prompt does not appear, open **NEMESIS Manager** and install
   `nathan.bt-scanner` from the stick.
5. Uninstall later from NEMESIS Manager → My Packages.

The same folder also has the bare APK (`BtScanner-0.1.apk`) and the NEMESIS
package zip (`nathan.bt-scanner-0.1.zip`) if you already have another way to
sideload.

## Test steps (in the car)

Fully close any other app that might be using Bluetooth (OBD Gauges, DTC
Auto-Clear, JB4 Mobile). Leave the OBDLink MX+ plugged in and powered, and
turn the ignition on.

1. Open **BT Scanner**. Check the Adapter panel: enabled state, name, feature
   flags, API level, and whether the GATT service is running.
2. Confirm the MX+ appears under **Paired devices** (pair it in the car's
   Bluetooth settings first if it is missing; this app does not pair).
3. Tap **Classic scan**. Wait until the log says the scan is done. Note whether
   `startDiscovery` was accepted and whether the MX+ (or the phone) was found.
4. Tap **BLE startLeScan**. Wait for the result. The 11/24 probe saw this
   refused three times; this run will record the return value either way.
5. Tap **BLE Scanner 21+**. On this Android 4.4 unit it should report that
   `BluetoothLeScanner` is not present. If it is present, let the scan finish.
6. Tap the MX+ in the paired or discovered list → **Test SPP connect**.
   A success looks like replies to `ATZ`, `ATI`, and `ATRV` (voltage).
7. Tap the MX+ again → **Test GATT connect**. An MX+ is classic SPP, so GATT
   may fail; the result still tells us whether GATT works at all on this unit.
   If you have a BLE device handy (Dragy, phone advertising), test GATT on that too.
8. Tap **Export log**. Confirm the dialog shows a file path, and a USB copy if
   a stick is plugged in. Send that log file back so the exact return values
   can be used to decide whether a head-unit OBD gauges app can talk to the MX+.

## Build

`./build.sh` (JDK 17 + Android build-tools 34, android-34 jar, min/target SDK 19).
Output in `/workspace/nemesis-bt-scanner-out`:

- `nathan.bt-scanner-<ver>.zip` — NEMESIS package
- `BT-Scanner-USB-<ver>.zip` — unzip to the root of a FAT32/exFAT stick
- `BtScanner-<ver>.apk` — the bare app
