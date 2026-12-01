#!/bin/bash
# Builds Stinger HU Gauges APK (Android 4.4 / API 19) + NEMESIS package + USB stick zip.
# Signing material is read from the environment. Never commit a keystore.
set -euo pipefail
cd "$(dirname "$0")"

if [ -z "${STINGER_GAUGES_KEYSTORE:-}" ] && [ -f /workspace/secrets/stinger-hu-gauges.env ]; then
  # shellcheck disable=SC1091
  . /workspace/secrets/stinger-hu-gauges.env
fi

: "${STINGER_GAUGES_KEYSTORE:?Set STINGER_GAUGES_KEYSTORE to the release keystore path}"
: "${STINGER_GAUGES_STOREPASS:?Set STINGER_GAUGES_STOREPASS}"
: "${STINGER_GAUGES_KEYPASS:?Set STINGER_GAUGES_KEYPASS}"
STINGER_GAUGES_KEY_ALIAS="${STINGER_GAUGES_KEY_ALIAS:-stingergauges}"
if [ ! -f "$STINGER_GAUGES_KEYSTORE" ]; then
  echo "missing keystore: $STINGER_GAUGES_KEYSTORE" >&2
  exit 1
fi

export JAVA_HOME="${JAVA_HOME:-/workspace/tools-sdk/jdk-17.0.21.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
BT="${ANDROID_BUILD_TOOLS:-/workspace/tools-sdk/android-sdk/build-tools/35.0.1}"
AJ="${ANDROID_JAR:-/workspace/tools-sdk/android-sdk/platforms/android-19/android.jar}"
OUT="${STINGER_GAUGES_OUT:-/workspace/stinger-hu-gauges-out}"
NEM="${NEMESIS_PACKAGER:-/workspace/hmg/hmg_nemesis/NEMESIS Source/tools/make_nemesis_package.py}"
VER=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml | head -1)
PKG_ID=zubie.stinger-hu-gauges

rm -rf build-tmp && mkdir -p build-tmp/classes build-tmp/gen "$OUT"
"$BT/aapt" package -f -M AndroidManifest.xml -S res -A assets -I "$AJ" \
  -F build-tmp/res.apk -J build-tmp/gen --custom-package com.zubie.stingergauges \
  --min-sdk-version 19 --target-sdk-version 19
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$AJ" \
  -d build-tmp/classes build-tmp/gen/R.java $(find src -name '*.java')
"$BT/d8" --min-api 19 --release --lib "$AJ" --output build-tmp \
  $(find build-tmp/classes -name '*.class')
cp build-tmp/res.apk build-tmp/unsigned.apk
python3 -c "import zipfile;z=zipfile.ZipFile('build-tmp/unsigned.apk','a',zipfile.ZIP_DEFLATED);z.write('build-tmp/classes.dex','classes.dex');z.close()"
"$BT/zipalign" -f 4 build-tmp/unsigned.apk build-tmp/aligned.apk
# Gen5W KitKat needs a v1 SHA-1 signature; --min-sdk-version 16 forces SHA-1 v1.
"$BT/apksigner" sign \
  --ks "$STINGER_GAUGES_KEYSTORE" \
  --ks-pass "pass:$STINGER_GAUGES_STOREPASS" \
  --ks-key-alias "$STINGER_GAUGES_KEY_ALIAS" \
  --key-pass "pass:$STINGER_GAUGES_KEYPASS" \
  --min-sdk-version 16 \
  --v1-signing-enabled true \
  --v2-signing-enabled false \
  --out build-tmp/StingerGauges.apk build-tmp/aligned.apk

mkdir -p pkg/app
cp build-tmp/StingerGauges.apk pkg/app/HUGauges.apk
chmod 755 pkg/scripts/*.sh

python3 "$NEM" pkg -o "$OUT/${PKG_ID}-$VER.zip"
cp build-tmp/StingerGauges.apk "$OUT/StingerGauges-$VER.apk"

rm -rf build-tmp/usb && mkdir -p build-tmp/usb/packages
cp "$OUT/${PKG_ID}-$VER.zip" build-tmp/usb/packages/
sed "s/@VER@/$VER/" usb/NEMESIS.data > build-tmp/usb/NEMESIS.data
rm -f "$OUT/Stinger-HU-Gauges-USB-$VER.zip"
python3 -c "import shutil,sys;shutil.make_archive(sys.argv[1],'zip','build-tmp/usb')" \
  "$OUT/Stinger-HU-Gauges-USB-$VER"
rm -f pkg/app/HUGauges.apk
ls -l "$OUT"
