#!/bin/bash
set -e
SDK=/workspace/sdk
BT=$SDK/bt/android-14
JAVAC=$(ls -d $SDK/jdk-11*/bin/javac | head -1)
AJAR=$(ls $SDK/plat/*/android.jar | head -1)
# Samsung's S Pen Remote SDK is not redistributed in this repo. Fetch the official jars from
# a public project that vendors them if they are missing (v1.0.1, Samsung Developer, 2019).
if [ ! -f libs/spenremote-v1.0.1.jar ]; then
  echo "[0/6] fetching S Pen Remote SDK"
  mkdir -p libs
  curl -sSL -o /tmp/pms.tgz https://codeload.github.com/jojczak/PenMouseS/tar.gz/refs/heads/main
  tar xzf /tmp/pms.tgz -C /tmp PenMouseS-main/libs/spenremote-v1.0.1.jar PenMouseS-main/libs/sdk-v1.0.0.jar
  cp /tmp/PenMouseS-main/libs/spenremote-v1.0.1.jar /tmp/PenMouseS-main/libs/sdk-v1.0.0.jar libs/
fi
LIB1=libs/spenremote-v1.0.1.jar
LIB2=libs/sdk-v1.0.0.jar
CP="$LIB1:$LIB2"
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
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:none -bootclasspath "$AJAR" -classpath "$CP" -d build/classes \
  $(find src build/gen -name '*.java')
echo "[4/6] d8"
$BT/d8 --lib "$AJAR" --min-api 26 --output build/dex "$LIB1" "$LIB2" $(find build/classes -name '*.class')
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
