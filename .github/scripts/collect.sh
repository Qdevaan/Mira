#!/bin/bash
# What Gradle built, made ready for the phone. collect.sh FOLDER
# It needs mira.p12 and KEYSTORE_PASSWORD, as build.yml has them
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
mkdir -p "$1"

# <what Gradle called it> <what it is called from now on>
one() {
  local app="$1/$2" before="app/build/outputs/apk/release/$3"
  cp "$before" "$app.new"
  python3 "$here/prepare.py" "$app.new"
  "$tools/zipalign" -f 4 "$app.new" "$app"
  rm "$app.new"
  "$tools/apksigner" sign --ks mira.p12 --ks-type PKCS12 --ks-key-alias mira --ks-pass env:KEYSTORE_PASSWORD --key-pass env:KEYSTORE_PASSWORD \
    --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled false --v4-signing-enabled false "$app"
  "$tools/zipalign" -c 4 "$app"
  # Signed by the same as before, or no phone would take it for a newer version
  if [ "$(signer "$app")" != "$(signer "$before")" ]; then
    echo "::error::$2 is signed by somebody else"
    exit 1
  fi
  python3 "$here/prepare.py" "$app" -l
}

signer() { "$tools/apksigner" verify --print-certs "$1" | grep 'certificate SHA-256'; }

one "$1" Mira.apk app-arm64-v8a-release.apk
one "$1" emulator.apk app-x86_64-release.apk
ls -l "$1"
