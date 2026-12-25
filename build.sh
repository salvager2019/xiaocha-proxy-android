#!/bin/bash
set -e
cd "$(dirname "$0")"
export PATH=$PWD/tools/jdk/bin:$PATH
BT=$PWD/tools/bt35/android-15
AJ=tools/android-34/android.jar
rm -rf build && mkdir -p build/classes build/res
$BT/aapt2 compile --dir app/src/main/res -o build/res.zip
$BT/aapt2 link -o build/base.apk -I $AJ --manifest app/src/main/AndroidManifest.xml build/res.zip \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 4 --version-name 0.1.3
javac -source 11 -target 11 -cp $AJ:tools/hev/classes.jar \
  -d build/classes $(find app/src/main/java -name "*.java") 2>&1 | grep -v warning || true
cd build/classes && jar cf ../app.jar . && cd ../..
$BT/d8 --lib $AJ --min-api 26 --output build build/app.jar tools/hev/classes.jar
cd build && zip -q base.apk classes.dex && cd ..
mkdir -p build/lib/arm64-v8a
cp app/src/main/jniLibs/arm64-v8a/*.so build/lib/arm64-v8a/
cd build && zip -q -0 base.apk lib/arm64-v8a/libmihomo.so lib/arm64-v8a/libhev-socks5-tunnel.so && cd ..
$BT/zipalign -f -p 4 build/base.apk build/aligned.apk
if [ ! -f xiaocha-release.keystore ]; then
  keytool -genkeypair -keystore xiaocha-release.keystore -alias xiaocha -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass xiaocha2026 -keypass xiaocha2026 \
    -dname "CN=XiaoCha, O=XiaoChaSoftware, C=CN" >/dev/null 2>&1
fi
OUT="$HOME/workspace/your_files/xiaocha-proxy-android-v0.1.3-20261225.apk"
$BT/apksigner sign --ks xiaocha-release.keystore --ks-pass pass:xiaocha2026 \
  --key-pass pass:xiaocha2026 --out "$OUT" build/aligned.apk
$BT/apksigner verify --verbose "$OUT" | head -5
ls -lh "$OUT"
