#!/usr/bin/env bash
# Linux x86_64, official Google and Maven Central artifacts only.
set -euo pipefail
sdk=${1:?Usage: scripts/fetch-build-sdk.sh SDK_DIR}
mkdir -p "$sdk"
cd "$sdk"
fetch() {
  local name=$1 hash=$2 url=$3
  if [[ ! -f $name ]]; then
    curl --fail --silent --show-error --location --retry 3 --connect-timeout 15 --max-time 180 "$url" -o "$name.part"
    printf '%s  %s\n' "$hash" "$name.part" | sha256sum -c -
    mv "$name.part" "$name"
  fi
  printf '%s  %s\n' "$hash" "$name" | sha256sum -c -
}
fetch platform.zip 37607369a28c5b640b3a7998868d45898ebcb777565a0e85f9acf36f29631d2e \
  https://dl.google.com/android/repository/platform-36_r02.zip
fetch buildtools.zip 5d9ac77fb6ff43d9da518a337b4fcf8f9097113df531d99ccefe80ef7ce8250b \
  https://dl.google.com/android/repository/build-tools_r36_linux.zip
fetch zxing.jar 71de5d89341b5fcf5dd89da7f44e84d825d0e084cdf3ec77c9abe26b0f0ceb13 \
  https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.4/core-3.5.4.jar
fetch r8.jar ba8ec8958c4cf8d80168364f50c06742c7ef9313aae26eac0b9d28c309e04345 \
  https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.10.24/r8-8.10.24.jar
unzip -qo platform.zip
unzip -qo buildtools.zip
test -f android-36/android.jar
test -x android-16/aapt2
