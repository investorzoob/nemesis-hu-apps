#!/bin/bash
# Builds HU Gauges APK (Android 4.4 / API 19) + NEMESIS package + USB stick zip.
# Signing: create keystore/hugauges.jks locally (not committed) and set
# HUGAUGES_KEYSTORE_PASS in the environment. Never commit passwords or keystores.
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:?Set JAVA_HOME to a JDK 17+ install}"
export JAVA_HOME PATH="$JAVA_HOME/bin:$PATH"
ANDROID_SDK="${ANDROID_SDK:-${ANDROID_HOME:?Set ANDROID_SDK or ANDROID_HOME}}"
BT="${ANDROID_BUILD_TOOLS:-$ANDROID_SDK/build-tools/34.0.0}"
AJ="${ANDROID_JAR:-$ANDROID_SDK/platforms/android-34/android.jar}"
OUT="${OUT_DIR:-./out}"
NEM="${NEMESIS_PACKAGER:?Set NEMESIS_PACKAGER to make_nemesis_package.py}"
VER=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)
KS=keystore/hugauges.jks
if [ ! -f "$KS" ]; then
  echo "Missing $KS. Generate a local release keystore (do not commit it), e.g.:"
  echo "  mkdir -p keystore"
  echo "  keytool -genkeypair -keystore $KS -alias hugauges -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=HU Gauges, O=Nathan Flippo'"
  echo "Then set HUGAUGES_KEYSTORE_PASS and rerun."
  exit 1
fi
: "${HUGAUGES_KEYSTORE_PASS:?Set HUGAUGES_KEYSTORE_PASS (not committed)}"
rm -rf build-tmp && mkdir -p build-tmp/classes build-tmp/gen "$OUT"
"$BT/aapt" package -f -M AndroidManifest.xml -S res -A assets -I "$AJ" -F build-tmp/res.apk -J build-tmp/gen --custom-package com.nathan.hugauges --min-sdk-version 19 --target-sdk-version 19
javac -source 8 -target 8 -Xlint:-options -bootclasspath "$AJ" -d build-tmp/classes build-tmp/gen/R.java $(find src -name '*.java')
"$BT/d8" --min-api 19 --release --lib "$AJ" --output build-tmp $(find build-tmp/classes -name '*.class')
cp build-tmp/res.apk build-tmp/unsigned.apk
python3 -c "import zipfile;z=zipfile.ZipFile('build-tmp/unsigned.apk','a',zipfile.ZIP_DEFLATED);z.write('build-tmp/classes.dex','classes.dex');z.close()"
"$BT/zipalign" -f 4 build-tmp/unsigned.apk build-tmp/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$HUGAUGES_KEYSTORE_PASS" --key-pass "pass:$HUGAUGES_KEYSTORE_PASS" --min-sdk-version 19 --v1-signing-enabled true --v2-signing-enabled true --out build-tmp/HUGauges.apk build-tmp/aligned.apk
mkdir -p pkg/app && cp build-tmp/HUGauges.apk pkg/app/HUGauges.apk
chmod 755 pkg/scripts/*.sh
python3 "$NEM" pkg -o "$OUT/nathan.headunit-gauges-$VER.zip"
cp build-tmp/HUGauges.apk "$OUT/HUGauges-$VER.apk"
rm -rf build-tmp/usb && mkdir -p build-tmp/usb/packages
cp "$OUT/nathan.headunit-gauges-$VER.zip" build-tmp/usb/packages/
sed "s/@VER@/$VER/" usb/NEMESIS.data > build-tmp/usb/NEMESIS.data
rm -f "$OUT/HU-Gauges-USB-$VER.zip"; python3 -c "import shutil,sys;shutil.make_archive(sys.argv[1],'zip','build-tmp/usb')" "$OUT/HU-Gauges-USB-$VER"
ls -l "$OUT"
