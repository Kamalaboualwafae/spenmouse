#!/bin/bash
set -e
SDK=/workspace/sdk
BT=$SDK/bt/android-14
JAVAC=$(ls -d $SDK/jdk-11*/bin/javac | head -1)
AJAR=$(ls $SDK/plat/*/android.jar | head -1)
ROOT=/workspace/spenmouse
cd $ROOT
rm -rf build
mkdir -p build/gen build/classes build/dex
echo "[1/6] aapt2 compile"
$BT/aapt2 compile --dir res -o build/res.zip
echo "[2/6] aapt2 link"
$BT/aapt2 link -o build/base.apk -I "$AJAR" --manifest AndroidManifest.xml \
  --java build/gen --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VC" --version-name "$VN" build/res.zip
echo "[3/6] javac"
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:none -bootclasspath "$AJAR" -d build/classes \
  $(find src build/gen -name '*.java')
echo "[4/6] d8"
$BT/d8 --lib "$AJAR" --min-api 26 --output build/dex $(find build/classes -name '*.class')
echo "[5/6] package"
cp build/base.apk build/unsigned.apk
(cd build && zip -q -j unsigned.apk dex/classes.dex)
$BT/zipalign -f -p 4 build/unsigned.apk build/aligned.apk
echo "[6/6] sign"
$BT/apksigner sign --ks keystore.jks --ks-pass pass:spenmouse --key-pass pass:spenmouse \
  --ks-key-alias mouse --out "build/SpenMouse-$VN.apk" build/aligned.apk
$BT/apksigner verify --print-certs "build/SpenMouse-$VN.apk"
ls -l "build/SpenMouse-$VN.apk"
sha256sum "build/SpenMouse-$VN.apk"
