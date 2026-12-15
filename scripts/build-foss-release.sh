#!/usr/bin/env bash
# Builds the FOSS APK for GitHub Releases (Obtainium), signed with the FOSS key (FOSS_* in local.properties).
# No Google code, everything unlocked. Output: app/build/outputs/apk/foss/release/korvy-<version>-foss.apk
set -euo pipefail
cd "$(dirname "$0")/.."
grep -q '^FOSS_STORE_FILE=' local.properties || { echo "No FOSS_* entries in local.properties"; exit 1; }
export JAVA_HOME=${JAVA_HOME:-$(/usr/libexec/java_home -v 20)}
./gradlew -q -PfossRelease testFossDebugUnitTest assembleFossRelease
DIR=app/build/outputs/apk/foss/release
VER=$(grep -o '"versionName": "[^"]*"' $DIR/output-metadata.json | cut -d'"' -f4)
cp $DIR/app-foss-release.apk "$DIR/korvy-$VER.apk"
"$(ls -d ~/Library/Android/sdk/build-tools/* | tail -1)/apksigner" verify --print-certs "$DIR/korvy-$VER.apk" | grep -E "certificate (DN|SHA-256)"
ls -la "$DIR/korvy-$VER.apk"
