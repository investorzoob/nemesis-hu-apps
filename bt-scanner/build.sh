#!/bin/bash
# Builds BT Scanner APK (Android 4.4 / API 19) + NEMESIS package + USB stick zip.
# Signing: create keystore/btscanner.jks locally (not committed) and set
# BTSCANNER_KEYSTORE_PASS in the environment. Never commit passwords or keystores.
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
KS=keystore/btscanner.jks
if [ ! -f "$KS" ]; then
  echo "Missing $KS. Generate a local release keystore (do not commit it), e.g.:"
  echo "  mkdir -p keystore"
  echo "  keytool -genkeypair -keystore $KS -alias btscanner -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=BT Scanner, O=Nathan Flippo'"
  echo "Then set BTSCANNER_KEYSTORE_PASS and rerun."
  exit 1
fi
: "${BTSCANNER_KEYSTORE_PASS:?Set BTSCANNER_KEYSTORE_PASS (not committed)}"
rm -rf build-tmp && mkdir -p build-tmp/classes build-tmp/gen "$OUT"
"$BT/aapt" package -f -M AndroidManifest.xml -S res -I "$AJ" -F build-tmp/res.apk -J build-tmp/gen --custom-package com.nathan.btscanner --min-sdk-version 19 --target-sdk-version 19
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -bootclasspath "$AJ" -d build-tmp/classes build-tmp/gen/R.java $(find src -name '*.java')
"$BT/d8" --min-api 19 --release --lib "$AJ" --output build-tmp $(find build-tmp/classes -name '*.class')
cp build-tmp/res.apk build-tmp/unsigned.apk
python3 -c "import zipfile;z=zipfile.ZipFile('build-tmp/unsigned.apk','a',zipfile.ZIP_DEFLATED);z.write('build-tmp/classes.dex','classes.dex');z.close()"
"$BT/zipalign" -f 4 build-tmp/unsigned.apk build-tmp/aligned.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$BTSCANNER_KEYSTORE_PASS" --key-pass "pass:$BTSCANNER_KEYSTORE_PASS" --min-sdk-version 19 --v1-signing-enabled true --v2-signing-enabled true --out build-tmp/BtScanner.apk build-tmp/aligned.apk
"$BT/apksigner" verify build-tmp/BtScanner.apk
mkdir -p pkg/app && cp build-tmp/BtScanner.apk pkg/app/BtScanner.apk
chmod 755 pkg/scripts/*.sh
rm -rf build-tmp/pkg && cp -r pkg build-tmp/pkg
python3 "$NEM" build-tmp/pkg -o "$OUT/nathan.bt-scanner-$VER.zip"
cp build-tmp/BtScanner.apk "$OUT/BtScanner-$VER.apk"
rm -rf build-tmp/usb && mkdir -p build-tmp/usb/packages
cp "$OUT/nathan.bt-scanner-$VER.zip" build-tmp/usb/packages/
sed "s/@VER@/$VER/" usb/NEMESIS.data > build-tmp/usb/NEMESIS.data
rm -f "$OUT/BT-Scanner-USB-$VER.zip"; python3 -c "import shutil,sys;shutil.make_archive(sys.argv[1],'zip','build-tmp/usb')" "$OUT/BT-Scanner-USB-$VER"
ls -l "$OUT"
