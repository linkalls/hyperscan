#!/usr/bin/env bash
set -euo pipefail
sdk=${1:?SDK directory required}
apk=${2:?APK required}
expected=${3:?Expected signing certificate SHA-256 required}
version=${4:?Expected version required}
expected=${expected//:/}
expected=${expected,,}
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo 'Invalid release certificate fingerprint' >&2; exit 1; }
[[ "$version" =~ ^[0-9]+[.][0-9]+[.][0-9]+$ ]] || { echo 'Invalid release version' >&2; exit 1; }
verify="$("$sdk/android-16/apksigner" verify --verbose --print-certs "$apk")"
grep -qx 'Number of signers: 1' <<<"$verify"
actual="$(sed -nE 's/^Signer #1 certificate SHA-256 digest: ([0-9a-f]+)$/\1/p' <<<"$verify")"
[[ "$actual" == "$expected" ]] || { echo 'Wrong signing certificate; release blocked' >&2; exit 1; }
pack="$("$sdk/android-16/aapt2" dump badging "$apk")"
expected_app="jp.poteto.hyperscan $version"
actual_app="$(sed -nE "s/^package: name='([^']+)' versionCode='[0-9]+' versionName='([^']+)'.*/\1 \2/p" <<<"$pack")"
[[ "$actual_app" == "$expected_app" ]] || { echo 'Wrong package or version; release blocked' >&2; exit 1; }
grep -qx "uses-permission: name='android.permission.CAMERA'" <<<"$pack"
if grep -q "android.permission.INTERNET" <<<"$pack"; then echo 'Offline release must not have INTERNET' >&2; exit 1; fi
"$sdk/android-16/zipalign" -c 4 "$apk"
printf 'Verified package jp.poteto.hyperscan v%s, certificate SHA-256 %s\n' "$version" "$actual"
