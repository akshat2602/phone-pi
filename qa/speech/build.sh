#!/usr/bin/env bash
set -euo pipefail
source /tmp/opencode/pi-android/env

fixture=$(cd -- "$(dirname -- "$0")" && pwd)
tools="$ANDROID_HOME/build-tools/37.0.0"
platform="$ANDROID_HOME/platforms/android-37.0/android.jar"
out="$LAB/speech-fixture"
mkdir -p "$out"
work=$(mktemp -d "$out/build.XXXXXX")
trap 'rm -rf -- "$work"' EXIT

mkdir "$work/classes"
javac --release 11 -cp "$platform" -d "$work/classes" "$fixture/V2RecognitionService.java"
"$tools/d8" --min-api 31 --lib "$platform" --output "$work" \
    "$work"/classes/dev/piremote/qa/speech/*.class
"$tools/aapt2" compile --dir "$fixture/res" -o "$work/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest "$fixture/AndroidManifest.xml" \
    --min-sdk-version 31 --target-sdk-version 35 -o "$work/unsigned.apk" "$work/resources.zip"
(cd "$work" && zip -q -0 unsigned.apk classes.dex)
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"

key="$out/fixture.jks"
if [[ ! -f $key ]]; then
    keytool -genkeypair -keystore "$key" -storepass android -keypass android \
        -alias fixture -dname 'CN=Pi Remote QA Speech' -keyalg RSA -validity 3650 >&2
fi
"$tools/apksigner" sign --ks "$key" --ks-pass pass:android --ks-key-alias fixture \
    --v4-signing-enabled false --out "$work/speech-fixture.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/speech-fixture.apk"
mv "$work/speech-fixture.apk" "$out/speech-fixture.apk"
printf '%s\n' "$out/speech-fixture.apk"
