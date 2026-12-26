#!/bin/bash
set -e
cd "$(dirname "$0")"
KS_PASS="${KS_PASS:-$(cat .ks-pass 2>/dev/null || true)}"
[ -n "$KS_PASS" ] || { echo "missing KS_PASS env or .ks-pass file" >&2; exit 1; }
export PATH=$PWD/tools/jdk/bin:$PATH
BT=$PWD/tools/bt35/android-15
AJ=tools/android-34/android.jar
rm -rf build && mkdir -p build/classes build/res
$BT/aapt2 compile --dir app/src/main/res -o build/res.zip
$BT/aapt2 link -o build/base.apk -I $AJ --manifest app/src/main/AndroidManifest.xml build/res.zip \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 5 --version-name 0.1.4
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
    -validity 10000 -storepass $KS_PASS -keypass $KS_PASS \
    -dname "CN=XiaoCha, O=XiaoChaSoftware, C=CN" >/dev/null 2>&1
fi
OUT="$HOME/workspace/your_files/xiaocha-proxy-android-v0.1.4-20261226.apk"
$BT/apksigner sign --ks xiaocha-release.keystore --ks-pass pass:$KS_PASS \
  --key-pass pass:$KS_PASS --out "$OUT" build/aligned.apk
$BT/apksigner verify --verbose "$OUT" | head -5
ls -lh "$OUT"
