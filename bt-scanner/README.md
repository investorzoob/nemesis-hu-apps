# BT Scanner 0.2

A one-screen Bluetooth probe for Nathan's 2022 Genesis G70 Nemesis head unit
(Gen5W, Android 4.4 / API 19, 1920x720 landscape). It reports exactly what
Bluetooth the head unit lets apps use: classic discovery, BLE, pairing, SPP,
and GATT.

HU Gauges' probe on 2026-11-24 found `startLeScan` refused and no GATT service,
while classic pairing with the phone still worked. The 0.1 logs from 2026-11-29
showed that classic discovery can see the OBDLink MX+, but SPP failed because
the car Bluetooth menu only starts pairing from the other device, and the MX+
has no screen. 0.2 adds head-unit-initiated pairing (`createBond` + PIN 1234)
and hardens discovery/connect so a bonded MX+ can be tested over SPP.

The app does not write to the car. Pairing only talks to the Bluetooth adapter.

## What it shows

- **Adapter** — enabled state, name, address (if readable), feature flags
  (`bluetooth`, `bluetooth_le`, multiple advertisement), GATT-service status,
  API level, and model/build props.
- **Paired devices** — name, MAC, type (classic / LE / dual), device class,
  and bond state (`bonded` / `bonding` / `unbonded`). Every bonded device is
  also written to the log at startup.
- **Pairing PIN** — editable field, default `1234` (the usual OBDLink MX+ PIN).
- **Pair / Re-pair** — on each device row (and in the device menu). Calls
  `createBond()` after cancelling discovery. A `PAIRING_REQUEST` receiver
  answers with `setPin`, `setPasskey`, and `setPairingConfirmation` (API 19
  methods plus reflection fallbacks) and logs every pairing broadcast. After a
  successful bond, you can start **Test SPP** immediately.
- **Classic scan** — `startDiscovery` + `ACTION_FOUND`, with RSSI, class, and
  bond state. Cancels any previous discovery first, retries if
  `ACTION_DISCOVERY_STARTED` never arrives, and keeps the receiver registered
  until `ACTION_DISCOVERY_FINISHED`.
- **BLE startLeScan** — the API 18 scanner, retried up to 3 times (same approach
  as HU Gauges v0.5).
- **BLE Scanner 21+** — `BluetoothLeScanner` if that class exists at runtime.
  On Android 4.4 it should report that the class is not present.
- **Test SPP connect** — tap a device. Warns if the device is unbonded or
  LE-only. Waits 1.5s after `cancelDiscovery` before `connect()`, and 2s
  between fallbacks. Tries, in order: secure
  `createRfcommSocketToServiceRecord`, insecure
  `createInsecureRfcommSocketToServiceRecord`, then reflection
  `createRfcommSocket(1)`. If it connects, it sends `ATZ`, `ATI`, and `ATRV`
  and shows the replies (works with OBDLink MX+ / ELM327).
- **Test GATT connect** — tap a device, then list services and characteristics.
- **Log** — every step is timestamped, including pairing broadcasts and results.
  **Export log** writes a file and, if a USB stick is plugged into the head
  unit, copies it to `<stick>/BtScanner/`.

## Install (Nemesis USB Option 2)

NEMESIS must already be installed on the head unit.

1. Format a USB stick as **FAT32 or exFAT**. Leave it empty.
2. Unzip `BT-Scanner-USB-0.2.zip` to the **root** of the stick so that
   `NEMESIS.data` and `packages/` sit at the top level, not inside a folder.
3. With the car on and parked, plug the stick into the head unit and confirm
   the NEMESIS install prompt. The app is `BT Scanner`.
4. If the prompt does not appear, open **NEMESIS Manager** and install
   `nathan.bt-scanner` from the stick (this replaces 0.1).
5. Uninstall later from NEMESIS Manager → My Packages.

The same folder also has the bare APK (`BtScanner-0.2.apk`) and the NEMESIS
package zip (`nathan.bt-scanner-0.2.zip`) if you already have another way to
sideload.

## Test steps (in the car)

Fully close any other app that might be using Bluetooth (OBD Gauges, DTC
Auto-Clear, JB4 Mobile, a phone app already connected to the MX+). Leave the
OBDLink MX+ plugged in and powered, and turn the ignition on.

1. Open **BT Scanner**. Check the Adapter panel and the log: enabled state,
   feature flags, and the list of already-bonded devices (name, address, type,
   bond state). The two phone addresses can stay paired.
2. Confirm the pairing PIN field is `1234` (change it only if your MX+ uses a
   different PIN).
3. Tap **Classic scan**. Wait until the log says the scan is done, including
   `ACTION_DISCOVERY_FINISHED` if it arrives. The MX+ should appear under
   Discovered, marked `unbonded` if it is not yet paired.
4. On the MX+ row, tap **Pair**. Watch the log for `createBond`,
   `PAIRING_REQUEST` (PIN / confirmation), and `BOND_STATE_CHANGED`. If a
   system PIN prompt also appears, enter `1234`.
5. When the app says it is bonded, choose **Test SPP**. A success looks like
   replies to `ATZ`, `ATI`, and `ATRV` (voltage).
6. Optionally: **BLE startLeScan** and **BLE Scanner 21+** still record whether
   BLE is disabled on this unit. GATT on the MX+ may fail; that is expected.
7. Tap **Export log**. Confirm the dialog shows a file path, and a USB copy if
   a stick is plugged in. Send that log back.

If pairing or SPP still fails, the exported log is what we need — it now
includes bond state, every pairing broadcast, and the delays around connect.

## Build

`./build.sh` (JDK 17 + Android build-tools 34, android-34 jar, min/target SDK 19).
Create a local `keystore/btscanner.jks` (gitignored) and set `JAVA_HOME`,
`ANDROID_HOME` or `ANDROID_SDK`, `NEMESIS_PACKAGER`, and
`BTSCANNER_KEYSTORE_PASS`. Output:

- `nathan.bt-scanner-<ver>.zip` — NEMESIS package
- `BT-Scanner-USB-<ver>.zip` — unzip to the root of a FAT32/exFAT stick
- `BtScanner-<ver>.apk` — the bare app
