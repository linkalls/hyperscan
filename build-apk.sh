#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
SDK=${SDK:-../sdk}
: "${KEYSTORE:?Set KEYSTORE to your own .p12}"
: "${KEY_PASS_FILE:?Set KEY_PASS_FILE to the password file}"
ALIAS=${ALIAS:-hyperscan}
APP_ID=${APP_ID:-jp.poteto.hyperscan.designpreview}
version=$(sed -nE 's/^[[:space:]]*versionName "([0-9]+[.][0-9]+[.][0-9]+)"[[:space:]]*$/\1/p' app/build.gradle)
code=$(sed -nE 's/^[[:space:]]*versionCode ([0-9]+)[[:space:]]*$/\1/p' app/build.gradle)
[[ "$version" =~ ^[0-9]+[.][0-9]+[.][0-9]+$ && "$code" =~ ^[1-9][0-9]*$ ]] || {
  echo "Expected one versionName and versionCode in app/build.gradle" >&2; exit 2;
}
case "$APP_ID" in
  jp.poteto.hyperscan) build_version="$version"; apk="HyperScan-$version.apk" ;;
  jp.poteto.hyperscan.designpreview) build_version="$version-design"; apk="HyperScan-$version-Design.apk" ;;
  *) echo "Unknown app ID: $APP_ID" >&2; exit 2 ;;
esac
BT="$SDK/android-16"
ANDROID="$SDK/android-36/android.jar"
ZX="$SDK/zxing.jar"
M=app/src/main
O=${OUT_DIR:-../out}
mkdir -p "$O"/{classes,classes-test,gen,dex}
O="$(cd "$O" && pwd)"
sed "s/<manifest /<manifest package=\"$APP_ID\" /" "$M/AndroidManifest.xml" > "$O/AndroidManifest.xml"
"$BT/aapt2" compile --dir "$M/res" -o "$O/res.zip"
"$BT/aapt2" link --manifest "$O/AndroidManifest.xml" -I "$ANDROID" --min-sdk-version 30 --target-sdk-version 36 --version-code "$code" --version-name "$build_version" --custom-package jp.poteto.hyperscan --java "$O/gen" -A "$M/assets" -o "$O/base.apk" "$O/res.zip"
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -proc:none -cp "$ANDROID:$ZX" -d "$O/classes" $(find "$M/java" "app/src/offline/java" "$O/gen" -name '*.java')
java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17 -cp "$O/classes:$ZX" -d "$O/classes-test" tests/{Smoke,FrameSmoke,FastSmoke,StartupSmoke,ClipboardSmoke,LinkCleanerSmoke}.java
for name in Smoke FrameSmoke FastSmoke StartupSmoke ClipboardSmoke LinkCleanerSmoke; do java -cp "$O/classes:$O/classes-test:$ZX" jp.poteto.hyperscan.$name; done
(cd "$O/classes" && zip -qr ../app.jar .)
R8=${R8_JAR:-"$SDK/r8.jar"}
test -f "$R8" || { echo "Set R8_JAR to the official R8 jar" >&2; exit 2; }
java -cp "$R8" com.android.tools.r8.R8 --release --min-api 30 --lib "$ANDROID" \
  --pg-conf app/proguard-rules.pro --pg-map-output "$O/mapping.txt" --output "$O/dex" "$O/app.jar" "$ZX"
zip -jq "$O/base.apk" "$O/dex/classes.dex"
"$BT/zipalign" -f 4 "$O/base.apk" "$O/align.apk"
"$BT/apksigner" sign --v4-signing-enabled false --ks "$KEYSTORE" --ks-key-alias "$ALIAS" --ks-pass "file:$KEY_PASS_FILE" --out "$O/$apk" "$O/align.apk"
"$BT/apksigner" verify --verbose --print-certs "$O/$apk"
"$BT/zipalign" -c 4 "$O/$apk"
badging=$("$BT/aapt2" dump badging "$O/$apk")
printf '%s\n' "$badging"
# Check the installed label, not the filename used to distinguish APK variants.
if ! grep -qxF "application-label:'HyperScan'" <<< "$badging"; then
  echo "Expected the installed app label to be HyperScan" >&2; exit 1
fi
unzip -tq "$O/$apk"
sha256sum "$O/$apk"
