#!/usr/bin/env bash
# Linux build host only (the Mac runs ./gradlew directly, see README).
# Builds from a local copy: the Nextcloud mount (rclone FUSE) refuses symlinks and exec bits,
# and is slow for Gradle.
# Usage: bash tools/build-linux.sh [gradle tasks...]   default: testDebugUnitTest assembleRelease
set -euo pipefail
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="$HOME/build/android-toolchain"
export JAVA_HOME="${JAVA_HOME:-$T/jdk-17.0.21.1+2}" # JDK 17 or 21
export ANDROID_HOME="$T/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
DST="$HOME/build/tele/verif"
mkdir -p "$DST"
rsync -a --delete --exclude build/ --exclude .gradle/ --exclude .kotlin/ --exclude .git/ \
  --exclude local.properties "$SRC/" "$DST/"
echo "sdk.dir=$ANDROID_HOME" > "$DST/local.properties"
chmod +x "$DST/gradlew"
cd "$DST"
if [ $# -eq 0 ]; then set -- testDebugUnitTest assembleRelease; fi
./gradlew --no-daemon "$@"
