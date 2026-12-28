# Building Stinger HU Gauges

Target: Android 4.4 / API 19, 1920×720 landscape, signed with **v1 SHA-1** only (required by Gen5W KitKat). This differs from the upstream script, which also enabled v2.

## Signing

```sh
export STINGER_GAUGES_KEYSTORE=/path/to/stinger-hu-gauges.jks
export STINGER_GAUGES_KEY_ALIAS=stingergauges
export STINGER_GAUGES_STOREPASS='...'
export STINGER_GAUGES_KEYPASS='...'
```

Distinguished name: `CN=Stinger HU Gauges`. This is a new local key, not the upstream HU Gauges key and not the Stinger Cockpit Launcher key.

```sh
keytool -genkeypair -keystore "$STINGER_GAUGES_KEYSTORE" -alias "$STINGER_GAUGES_KEY_ALIAS" \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$STINGER_GAUGES_STOREPASS" -keypass "$STINGER_GAUGES_KEYPASS" \
  -dname "CN=Stinger HU Gauges"
```

## Build

```sh
./build.sh
```

Host checks for the outside-temp and 12V rules (no Android SDK needed):

```sh
javac -d /tmp/sg-test tests/SignalRulesTest.java && java -cp /tmp/sg-test SignalRulesTest
```

Outputs (under `STINGER_GAUGES_OUT`):

- `StingerGauges-0.12.apk`
- `zubie.stinger-hu-gauges-0.12.zip` (NEMESIS store package)
- `Stinger-HU-Gauges-USB-0.12.zip` (`NEMESIS.data` at the stick root, package under `packages/`)
