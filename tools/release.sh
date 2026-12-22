#!/usr/bin/env bash
# Builds, tests and publishes the signed APK as GitHub Release v<versionName>.
# With --pre it is a pre-release, which the app does not offer. The tag goes on the current commit.
# Refuses to run without the signing key, when the tag already exists, or when the commit is not on GitHub.
# Usage: bash tools/release.sh [--pre]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
REPO="SphyserX/zapette"
case "${1:-}" in
  "") KIND="" ;;
  --pre) KIND="--prerelease" ;;
  *) echo "Option inconnue : $1" >&2; exit 1 ;;
esac
[ -s "$ROOT/keystore.properties" ] && [ -s "$ROOT/keystore/tele-release.jks" ] || {
  echo "Clé de signature absente : release refusée." >&2; exit 1; }
VERSION="$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' "$ROOT/app/build.gradle.kts")"
[ -n "$VERSION" ] || { echo "versionName introuvable" >&2; exit 1; }
TAG="v$VERSION"
if gh release view "$TAG" --repo "$REPO" >/dev/null 2>&1; then
  echo "La release $TAG existe déjà : augmenter versionCode et versionName." >&2; exit 1
fi
[ -z "$(git -C "$ROOT" status --porcelain)" ] || { echo "Des changements ne sont pas enregistrés dans git." >&2; exit 1; }
COMMIT="$(git -C "$ROOT" rev-parse HEAD)"
gh api "repos/$REPO/commits/$COMMIT" --silent 2>/dev/null || { echo "Le commit $COMMIT n'est pas sur GitHub." >&2; exit 1; }

bash "$ROOT/tools/build-linux.sh" clean testDebugUnitTest assembleRelease
APK_SRC="$HOME/build/tele/verif/app/build/outputs/apk/release/app-release.apk"
OUT="$HOME/build/tele/release"
mkdir -p "$OUT"
APK="$OUT/zapette-$VERSION.apk"
cp "$APK_SRC" "$APK"
# apksigner comes from the newest installed build-tools.
BUILD_TOOLS="$(ls -d "$HOME"/build/android-toolchain/sdk/build-tools/*/ | sort -V | tail -n 1)"
"${BUILD_TOOLS}apksigner" verify "$APK"

gh release create "$TAG" "$APK" --repo "$REPO" --target "$COMMIT" $KIND --title "Zapette $VERSION" \
  --notes "Installer ou mettre à jour : télécharger zapette-$VERSION.apk sur l'appareil et l'ouvrir. Zapette propose ensuite elle-même les nouvelles versions. Si « Télé » (1.0.1 ou avant) est installée : la désinstaller d'abord, puis se reconnecter à chaque site dans Zapette."
gh release view "$TAG" --repo "$REPO" --json tagName,assets --jq '.tagName, (.assets[] | .name + " " + (.size|tostring))'
