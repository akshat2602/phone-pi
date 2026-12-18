#!/bin/sh
set -eu
umask 077

usage() {
    echo 'Usage: sh previews/oc-native/run.sh compile | render [scene ...]' >&2
    exit 2
}
all_scenes='chat drawer new projects writing models attach commands running steer changes question watch offline'
action=${1:-}
case "$action" in
    compile) [ "$#" -eq 1 ] || usage ;;
    render) ;;
    *) usage ;;
esac
shift
if [ "$action" = render ] && [ "$#" -eq 0 ]; then
    set -- $all_scenes
fi
selected=' '
for scene do
    case "$scene" in ''|*[!a-z]*) usage ;; esac
    case " $all_scenes " in *" $scene "*) ;; *) usage ;; esac
    case "$selected" in *" $scene "*) usage ;; esac
    selected="$selected$scene "
done

root=$(CDPATH= cd -- "$(dirname -- "$0")/../.." && pwd)
cd "$root"
work=$root/build/oc-native
fail() { printf '%s\n' "$*" >&2; exit 1; }
[ ! -L "$root/build" ] && [ ! -L "$work" ] || fail 'Preview output must not be a symlink'
[ -d "$root/previews/oc-native/src" ] || fail 'Missing previews/oc-native/src'
mkdir -p "$work"
if [ "$action" = render ]; then
    [ -f build/emulator.lock ] || fail 'Missing shared build/emulator.lock'
    exec 9<build/emulator.lock
    flock -n 9 || fail 'Emulator check already running'
    [ -c /dev/kvm ] || fail 'Render requires /dev/kvm'
    set -- --sync-fd 9 --dev-bind /dev/kvm /dev/kvm sh -eu -s -- "$action" "$@"
else
    set -- sh -eu -s -- "$action"
fi

# Optional host overrides are individual read-only mounts, even when under host /tmp.
for input in font fira-bold fira-license nerd-license; do
    case "$input" in
        font) path=${OC_FIRA_FONT:-} ;;
        fira-bold) path=${OC_FIRA_BOLD:-} ;;
        fira-license) path=${OC_FIRA_LICENSE:-} ;;
        nerd-license) path=${OC_NERD_LICENSE:-} ;;
    esac
    [ -n "$path" ] || continue
    [ -f "$path" ] && [ -r "$path" ] || fail "Unreadable preview input: $input"
    set -- --ro-bind "$(realpath -- "$path")" "/tmp/preview-input/$input" "$@"
done

# Read-only host and cached tooling, disposable workspace, isolated loopback for Gradle and ADB.
exec bwrap --die-with-parent --unshare-net --unshare-pid --ro-bind / / --proc /proc \
    --bind "$work" "$work" --dev /dev --tmpfs /tmp --clearenv \
    --chdir "$root" --setenv PATH "$PATH" --setenv LANG C.UTF-8 \
    --setenv HOME /tmp/home --setenv FONTCONFIG_HOST_HOME "${HOME:-/}" \
    "$@" <<'OFFLINE'
{
umask 077
action=$1
shift
root=$PWD
preview=$root/previews/oc-native
work=$root/build/oc-native
tools=$root/build/android-tools
export JAVA_HOME=$tools/jdk ANDROID_HOME=$tools/sdk GRADLE_USER_HOME=/tmp/gradle
export ANDROID_USER_HOME=$HOME/.android ANDROID_AVD_HOME=$HOME/.android/avd
fail() { printf '%s\n' "$*" >&2; exit 1; }
verify_input() {
    test -f "$2" && printf '%s  %s\n' "$1" "$2" | sha256sum --check --status - ||
        fail "Missing or unexpected bytes for $3 (see previews/oc-native/README.md)"
}
verify_input b1fe69afe2f6fe0884efc8936dab69bbdf3a319b3828a965ee1304fbd6a60021 \
    "$preview/LICENSE.OpenCode" 'OpenCode MIT notice'
font=/tmp/preview-input/font
fira_bold=/tmp/preview-input/fira-bold
fira_license=/tmp/preview-input/fira-license
nerd_license=/tmp/preview-input/nerd-license
[ -f "$font" ] || font=$(HOME="$FONTCONFIG_HOST_HOME" fc-match -f '%{file}' 'FiraCode Nerd Font:style=Regular')
[ -f "$fira_bold" ] || fira_bold=$(HOME="$FONTCONFIG_HOST_HOME" fc-match -f '%{file}' 'FiraCode Nerd Font:style=Bold')
[ -f "$fira_license" ] || fira_license=/usr/share/licenses/ttf-firacode-nerd/LICENSE
[ -f "$nerd_license" ] || nerd_license=/usr/share/licenses/ttf-nerd-fonts-symbols-common/LICENSE
verify_input f70580120955ef2e898125684c6f730c234371ca68ea9fa7bb57e29a04b3bb64 \
    "$font" 'FiraCode Nerd Font Regular (no fallback)'
verify_input bbdae200b6cb48421d055a4a7e50ea4bbeb395a46008bc74f8307b1e8738de95 \
    "$fira_bold" 'FiraCode Nerd Font Bold (no fallback)'
verify_input 1d41e10031ab125302780a05ec4c91d218e47db0c7e37cf315cce5e608cdc25c \
    "$fira_license" 'Fira Code OFL notice'
verify_input 1f6ad4edae6479aaace3112ede5279a23284ae54b2a34db66357aef5f64df160 \
    "$nerd_license" 'Nerd Fonts licensing notice'

[ -x "$JAVA_HOME/bin/java" ] && [ -x "$tools/gradle-8.11.1/bin/gradle" ] &&
    [ -d "$tools/gradle-home/caches" ] && [ -f "$ANDROID_HOME/platforms/android-35/android.jar" ] &&
    [ -x "$ANDROID_HOME/build-tools/35.0.0/aapt" ] || fail 'Missing cached toolchain under build/android-tools'
if [ "$action" = render ]; then
    [ -x "$ANDROID_HOME/platform-tools/adb" ] && [ -x "$ANDROID_HOME/emulator/emulator" ] &&
        [ -f "$tools/avd/RemotePi35.avd/config.ini" ] &&
        [ -f "$ANDROID_HOME/system-images/android-35/default/x86_64/system.img" ] ||
        fail 'Missing cached Android 15 emulator under build/android-tools'
fi

evidence=$(mktemp -d "$work/$action.XXXXXX")
echo "Private evidence: $evidence"
awk -F: 'NR > 2 {gsub(/ /,"",$1); print "network: " $1; if ($1 != "lo") bad=1; else loopback=1} END {if (bad || !loopback) exit 1}' /proc/net/dev >"$evidence/network.log"

cd /tmp
main=app/src/main
test_sources=app/src/androidTest/java/dev/remotepi
notices=$main/assets/third-party
mkdir -p "$ANDROID_USER_HOME" "$GRADLE_USER_HOME" "$test_sources" "$main/java" "$main/res/font" "$notices" "$main/assets/licenses"
# These are the only product tree inputs. Do not copy Android activities or app source sets.
cp "$root/android/settings.gradle.kts" "$root/android/gradle.properties" .
cp "$root/android/app/src/main/res/font/adwaita_sans.ttf" "$main/res/font/"
cp "$root/android/app/src/main/assets/licenses/AdwaitaSans.txt" "$main/assets/licenses/"
cp "$preview/LICENSE.OpenCode" "$notices/LICENSE.OpenCode"
cp "$fira_license" "$notices/LICENSE.FiraCodeNerdFont"
cp "$nerd_license" "$notices/LICENSE.NerdFonts"
cp "$font" "$main/res/font/oc_fira_regular.ttf"
cp "$fira_bold" "$main/res/font/oc_fira_bold.ttf"
cp "$preview/GalleryTest.kt" "$test_sources/"
(cd "$preview/src" && find . -type f -name '*.kt' -exec cp --parents -t "/tmp/$main/java" -- {} +)
[ -n "$(find "$main/java" -name '*.kt' -print -quit)" ] || fail 'No Kotlin files under previews/oc-native/src'

# Match the cached app plugin/dependency versions without bringing in product libraries.
cat > app/build.gradle.kts <<'GRADLE'
plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
}
android {
    namespace = "dev.remotepi"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.remotepi.ocpreview"
        minSdk = 29
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin { jvmToolchain(17) }
dependencies {
    constraints {
        // Match the JDK shims cached by the product graph (via Okio), without adding Okio.
        implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.9.10")
        implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.10")
    }
    val compose = platform("androidx.compose:compose-bom:2025.04.01")
    implementation(compose)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    androidTestImplementation(compose)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
GRADLE
cat > "$main/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
          xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.INTERNET" tools:node="remove" />
    <uses-permission android:name="android.permission.CAMERA" tools:node="remove" />
    <application android:allowBackup="false" android:label="Remote Pi Preview">
        <activity android:name="androidx.activity.ComponentActivity"
                  android:exported="false"
                  android:theme="@android:style/Theme.Material.Light.NoActionBar"
                  android:windowSoftInputMode="adjustResize" />
    </application>
</manifest>
MANIFEST
cp -R "$tools/gradle-home/caches" "$GRADLE_USER_HOME/"
# Java otherwise derives user.home from the host account, not the sandbox's HOME.
if ! JAVA_TOOL_OPTIONS="-Duser.home=$HOME" "$tools/gradle-8.11.1/bin/gradle" --offline --no-daemon --max-workers=2 \
    -Pandroid.builder.sdkDownload=false :app:assembleDebug :app:assembleDebugAndroidTest >"$evidence/compile.log" 2>&1; then
    cat "$evidence/compile.log" >&2
    exit 1
fi
apk=/tmp/app/build/outputs/apk/debug/app-debug.apk
test_apk=/tmp/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
test -s "$apk" && test -s "$test_apk" || fail 'Preview APKs were not produced'
"$ANDROID_HOME/build-tools/35.0.0/aapt" dump permissions "$apk" >"$evidence/permissions.log"
if grep -Eq "^uses-permission[^:]*:.*'android\.permission\.(INTERNET|CAMERA)'" "$evidence/permissions.log"; then
    fail 'Preview APK unexpectedly requests network or camera access'
fi
for face in oc_fira_regular.ttf oc_fira_bold.ttf; do
    unzip -p "$apk" "res/font/$face" > /tmp/packaged-font &&
        cmp -s "$main/res/font/$face" /tmp/packaged-font || fail "APK missing or changed font: $face"
done
for notice in "$notices"/* "$main/assets/licenses/AdwaitaSans.txt"; do
    unzip -p "$apk" "${notice#"$main/"}" > /tmp/packaged-notice
    cmp -s "$notice" /tmp/packaged-notice || fail "APK notice differs: ${notice##*/}"
done
tail -n 4 "$evidence/compile.log"
[ "$action" = render ] || exit 0

bin=$ANDROID_HOME/platform-tools/adb
adb() { timeout 30 "$bin" -s emulator-5554 "$@"; }
mkdir -p "$ANDROID_AVD_HOME/RemotePi35.avd" "$evidence/frames"
cp "$tools/avd/RemotePi35.avd/config.ini" "$ANDROID_AVD_HOME/RemotePi35.avd/"
printf 'avd.ini.encoding=UTF-8\npath=%s/RemotePi35.avd\ntarget=android-35\n' "$ANDROID_AVD_HOME" >"$ANDROID_AVD_HOME/RemotePi35.ini"
pid=
cleanup() {
    result=$?
    if [ -n "$pid" ]; then
        adb emu kill >/dev/null 2>&1 || kill "$pid" 2>/dev/null || :
        timeout 15 tail --pid="$pid" -f /dev/null || kill -KILL "$pid" 2>/dev/null || :
        wait "$pid" || :
    fi
    timeout 10 "$bin" kill-server >/dev/null 2>&1 || :
    rm -rf "$evidence/frames"
    printf 'Render exit=%s; disposable emulator and ADB stopped.\n' "$result"
}
trap cleanup 0
trap 'exit 1' INT TERM HUP
timeout 30 "$bin" start-server
"$ANDROID_HOME/emulator/emulator" -avd RemotePi35 -port 5554 -no-window -no-audio -no-snapshot \
    -gpu swiftshader_indirect -no-boot-anim >"$evidence/boot.log" 2>&1 &
pid=$!
timeout 150 "$bin" -s emulator-5554 wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'
adb emu avd name | grep -q '^RemotePi35'
adb shell 'input keyevent WAKEUP; wm dismiss-keyguard; input keyevent HOME'
adb install "$apk"
adb install "$test_apk"
adb shell 'until test "$(getprop init.svc.bootanim)" = stopped && dumpsys window | grep -i "mCurrentFocus=.*launcher" >/dev/null; do sleep 1; done; am wait-for-broadcast-idle >/dev/null'
adb shell 'set -e; wm size 1080x2400; wm density 480; settings put system font_scale 1.0; settings put secure show_ime_with_hard_keyboard 1; am wait-for-broadcast-idle >/dev/null'
cutout_overlay=com.android.internal.display.cutout.emulation.hole
adb shell cmd overlay enable-exclusive --category "$cutout_overlay"
adb shell 'am wait-for-broadcast-idle >/dev/null'
cutout_overlays=$(adb shell cmd overlay list --user current android)
printf '%s\n' "$cutout_overlays" | grep -Fxq "[x] $cutout_overlay" || fail 'Simulated punch-hole overlay is not enabled'

pkg=dev.remotepi.ocpreview
navigation() {
    adb shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$1"
    sleep 3
    test "$(adb shell settings get secure navigation_mode)" = "$2"
}
run() {
    theme=$1; mode=$2; shift 2
    if [ "$theme" = dark ]; then night=yes; else night=no; fi
    adb shell "set -e; cmd uimode night $night; sleep 2; am wait-for-broadcast-idle >/dev/null"
    stem=$evidence/$mode-$theme
    adb shell 'getprop ro.build.version.release; cmd uimode night; settings get system font_scale; settings get secure default_input_method; settings get secure navigation_mode; wm size; wm density; cmd overlay list | grep -E "navbar|cutout.emulation"' >"$stem.device.log"
    adb shell run-as "$pkg" rm -f cache/insets.txt
    result=0
    scenes=$(IFS=,; echo "$*")
    timeout 150 "$bin" -s emulator-5554 shell am instrument -w -r -e class dev.remotepi.GalleryTest \
        -e theme "$theme" -e mode "$mode" -e scenes "$scenes" \
        "$pkg.test/androidx.test.runner.AndroidJUnitRunner" >"$stem.instrumentation.log" 2>&1 || result=$?
    cat "$stem.instrumentation.log"
    adb exec-out run-as "$pkg" cat cache/insets.txt >"$stem.insets.log" || :
    cat "$stem.insets.log"
    test "$result" -eq 0 && grep -Fq 'OK (1 test)' "$stem.instrumentation.log" && test -s "$stem.insets.log" || return 1
    out=$evidence/frames
    if [ "$mode" = three-button ]; then out=$out/three-button; mkdir -p "$out"; fi
    for scene do
        file=$scene-$theme.png
        adb exec-out run-as "$pkg" cat "cache/$file" >"$out/$file"
        test "$(identify -ping -format '%m %wx%h' "$out/$file")" = 'PNG 1080x2400'
    done
}
# Refresh SystemUI after applying the simulated cutout; the first capture stays gesture-dark.
navigation threebutton 0
navigation gestural 2
adb shell 'set -e; cmd uimode night no; am wait-for-broadcast-idle >/dev/null'
run dark gesture "$@"
run light gesture "$@"
case " $* " in
    *' writing '*)
        navigation threebutton 0
        run light three-button writing
        ;;
esac
mv "$evidence/frames" "$evidence/renders"
} </dev/null
OFFLINE
