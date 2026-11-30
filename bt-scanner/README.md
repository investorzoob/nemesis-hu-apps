# BT Scanner 0.3

A one-screen Bluetooth (and Wi-Fi AP) probe for Nathan's 2022 Genesis G70
Nemesis head unit (Gen5W, Android 4.4 / API 19, 1920x720 landscape).

0.2 could start `createBond()` to the OBDLink MX+, but every pairing request
was `PASSKEY_CONFIRMATION` with a random 6-digit key, and
`setPairingConfirmation(true)` returned false, so the bond dropped with
`AUTH_FAILED` (reason 1). 0.3 shows that 6-digit key on screen, keeps calling
`setPairingConfirmation(true)`, and if that returns false tries privileged
paths (IBluetooth / `bluetooth_manager`, `su` `service call`, and an
`app_process` helper). NEMESIS installs this package as `uid=root`; the log
records the real process uid and whether `BLUETOOTH_PRIVILEGED` is granted.

0.3 also reports whether the Wi-Fi chip and driver look like they support AP
mode, and can start or stop a hotspot with a configurable SSID and password.

The app does not write to the car. Pairing only talks to the Bluetooth
adapter. The hotspot toggle only talks to Wi-Fi / `ndc`.

## What it shows

- **Adapter** — enabled state, name, address, feature flags, GATT status,
  API level, and model/build props.
- **Process / privileges** — `Process.myUid`, `/proc/self/status` Uid,
  `applicationInfo.uid`, `id` / `su -c id`, and grants for
  `BLUETOOTH`, `BLUETOOTH_ADMIN`, `BLUETOOTH_PRIVILEGED`, and Wi-Fi
  permissions (logged at startup).
- **Paired devices** — name, MAC, type, class, and bond state. Every bonded
  device is written to the log at startup.
- **Pairing PIN** — default `1234`, used only if the request is a PIN entry.
- **Pair / Re-pair** — `createBond()` after cancelling discovery. On
  `PASSKEY_CONFIRMATION` the 6-digit key is shown in a large dialog, and the
  app confirms it automatically (API, reflection, IBluetooth, then root /
  `service call` / `app_process`). Unbond reasons are logged by name
  (`AUTH_FAILED`, `REMOVED`, …). After a successful bond you can start
  **Test SPP**.
- **Classic scan / BLE / SPP / GATT** — same as 0.2, including the discovery
  and RFCOMM hardening.
- **Hotspot** — SSID and password fields (default `G70-Hotspot` /
  `genesisg70`). **Start AP** / **Stop AP** use `WifiManager.setWifiApEnabled`
  (reflection) and, if that fails, `ndc softap` via root. **Wi-Fi report**
  logs chip/driver/interface, `iw` AP-mode hints, `/proc` and sysfs, and
  whether the hidden AP APIs are present.
- **Log / Export log** — timestamped, including pairing broadcasts and every
  privileged or hotspot attempt. A USB copy goes to `<stick>/BtScanner/` if
  a stick is plugged in.

## Install (Nemesis USB Option 2)

NEMESIS must already be installed on the head unit.

1. Format a USB stick as **FAT32 or exFAT**. Leave it empty.
2. Unzip `BT-Scanner-USB-0.3.zip` to the **root** of the stick so that
   `NEMESIS.data` and `packages/` sit at the top level, not inside a folder.
3. With the car on and parked, plug the stick into the head unit and confirm
   the NEMESIS install prompt. The app is `BT Scanner`.
4. If the prompt does not appear, open **NEMESIS Manager** and install
   `nathan.bt-scanner` from the stick (this replaces 0.2).
5. Uninstall later from NEMESIS Manager → My Packages.

The same folder also has the bare APK (`BtScanner-0.3.apk`) and the NEMESIS
package zip (`nathan.bt-scanner-0.3.zip`).

## Test steps (in the car)

Fully close any other app that might already be on the MX+. Leave the OBDLink
MX+ plugged in and powered, and turn the ignition on.

### Pairing the MX+

1. Open **BT Scanner**. In the log, note `Process.myUid` (is it 0?),
   `BLUETOOTH_PRIVILEGED`, and the bonded-device list. The two phone
   addresses can stay paired.
2. Tap **Classic scan**, wait until it finishes, and confirm the MX+ appears
   as `unbonded`.
3. Tap **Pair** on the MX+ row. A large dialog should show the 6-digit
   confirm code. If a car Bluetooth prompt also appears with the same number,
   tap Confirm there too.
4. Watch the log for `setPairingConfirmation`, in-process IBluetooth, and any
   root / `service call` / `app_process` lines, then `BOND_STATE_CHANGED`
   with a named reason. Success is `bonded`. Then choose **Test SPP**
   (`ATZ` / `ATI` / `ATRV`).
5. If it still fails, **Export log** (and the USB copy) and send it back.
   Do not use a phone SPP test as a stand-in for the MX+.

### Wi-Fi hotspot

1. Tap **Wi-Fi report** and check the log for the interface, driver name,
   whether `iw` lists AP mode, and whether `setWifiApEnabled` is present.
2. Leave or change the SSID and password (8+ characters for WPA2, or empty
   for an open AP).
3. Tap **Start AP**. The status line and log should show ENABLED, or the
   error from the API / `ndc` fallback. Connect a phone to that SSID to
   confirm it.
4. Tap **Stop AP** when you are done and confirm the status returns to
   DISABLED. Export the log.

## Build

`./build.sh` (JDK 17 + Android build-tools 34, android-34 jar, min/target SDK 19).
Create a local `keystore/btscanner.jks` (gitignored) and set `JAVA_HOME`,
`ANDROID_HOME` or `ANDROID_SDK`, `NEMESIS_PACKAGER`, and
`BTSCANNER_KEYSTORE_PASS`. Output:

- `nathan.bt-scanner-<ver>.zip` — NEMESIS package
- `BT-Scanner-USB-<ver>.zip` — unzip to the root of a FAT32/exFAT stick
- `BtScanner-<ver>.apk` — the bare app
