#!/usr/bin/env bash
# Linux build host only (the Mac runs ./gradlew directly, see README).
# Builds from a local copy: the Nextcloud mount (rclone FUSE) refuses symlinks and exec bits,
# and is slow for Gradle.
# Usage: bash tools/build-linux.sh [gradle tasks...]   default: testDebugUnitTest assembleRelease
set -euo pipefail
SRC="$(cd "$(dirname "$0")/.." && pwd)"
T="$HOME/build/android-toolchain"
# JDK 17 or 21: $JAVA_HOME when set, else the first one found.
for jdk in "${JAVA_HOME:-}" "$T"/jdk-17* /usr/lib/jvm/java-17-openjdk /usr/lib/jvm/java-21-openjdk; do
  [ -n "$jdk" ] && [ -x "$jdk/bin/javac" ] && { export JAVA_HOME="$jdk"; break; }
done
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
