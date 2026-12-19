#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SDK=${SDK:-../sdk}
: "${KEYSTORE:?Set KEYSTORE to your own .p12}"
: "${KEY_PASS_FILE:?Set KEY_PASS_FILE to the password file}"
ALIAS=${ALIAS:-hyperscan}
APP_ID=${APP_ID:-jp.poteto.hyperscan.designpreview}
[[ "$APP_ID" == jp.poteto.hyperscan || "$APP_ID" == jp.poteto.hyperscan.designpreview ]] || exit 2
BT="$SDK/android-16"
ANDROID="$SDK/android-36/android.jar"
ZX="$SDK/zxing.jar"
M=app/src/main
O=${OUT_DIR:-../out}
mkdir -p "$O"/{classes,classes-test,gen,dex}
O="$(cd "$O" && pwd)"
sed "s/<manifest /<manifest package=\"$APP_ID\" /" "$M/AndroidManifest.xml" > "$O/AndroidManifest.xml"
sed -i 's/${scanLabel}/HyperScan/g' "$O/AndroidManifest.xml"
if [[ "$APP_ID" == *.designpreview ]]; then
  sed -i 's/android:label="HyperScan"/android:label="HyperScan Design"/g' "$O/AndroidManifest.xml"
fi
"$BT/aapt2" compile --dir "$M/res" -o "$O/res.zip"
"$BT/aapt2" link --manifest "$O/AndroidManifest.xml" -I "$ANDROID" --min-sdk-version 30 --target-sdk-version 36 --version-code 12 --version-name 0.1.11-design --custom-package jp.poteto.hyperscan --java "$O/gen" -A "$M/assets" -o "$O/base.apk" "$O/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -proc:none -cp "$ANDROID:$ZX" -d "$O/classes" $(find "$M/java" "app/src/offline/java" "$O/gen" -name '*.java')
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -cp "$O/classes:$ZX" -d "$O/classes-test" tests/{Smoke,FrameSmoke,FastSmoke,StartupSmoke}.java
for name in Smoke FrameSmoke FastSmoke StartupSmoke; do java -cp "$O/classes:$O/classes-test:$ZX" jp.poteto.hyperscan.$name; done
(cd "$O/classes" && zip -qr ../app.jar .)
R8=${R8_JAR:-"$SDK/r8.jar"}
test -f "$R8" || { echo "Set R8_JAR to the official R8 jar" >&2; exit 2; }
java -cp "$R8" com.android.tools.r8.R8 --release --min-api 30 --lib "$ANDROID" \
  --pg-conf app/proguard-rules.pro --pg-map-output "$O/mapping.txt" --output "$O/dex" "$O/app.jar" "$ZX"
zip -jq "$O/base.apk" "$O/dex/classes.dex"
"$BT/zipalign" -f 4 "$O/base.apk" "$O/align.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-key-alias "$ALIAS" --ks-pass "file:$KEY_PASS_FILE" --out "$O/HyperScan-0.1.11-Design.apk" "$O/align.apk"
"$BT/apksigner" verify --verbose --print-certs "$O/HyperScan-0.1.11-Design.apk"
"$BT/zipalign" -c 4 "$O/HyperScan-0.1.11-Design.apk"
"$BT/aapt2" dump badging "$O/HyperScan-0.1.11-Design.apk"
unzip -tq "$O/HyperScan-0.1.11-Design.apk"
sha256sum "$O/HyperScan-0.1.11-Design.apk"
