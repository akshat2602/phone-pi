#!/bin/sh
set -eu
umask 077

fail() { printf '%s\n' "$*" >&2; exit 1; }
usage() { fail 'Usage: sh android/verify-android.sh {compile|test|gallery}'; }
[ "$#" -eq 1 ] || usage
case $1 in
    compile|test|gallery) action=$1 ;;
    *) usage ;;
esac
root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd -P)
tools=$root/build/android-tools
[ -f "$root/android/app/build.gradle.kts" ] || fail 'Source root has no Android app'
[ ! -L "$root/build" ] || fail 'The repository build directory must not be a symlink'
[ -d "$tools" ] || fail 'Source root has no build/android-tools cache'
command -v bwrap >/dev/null || fail 'Bubblewrap is required'

if [ "$action" = compile ]; then
    set -- sh -eu -s -- "$action"
else
    [ -f "$root/build/emulator.lock" ] && [ ! -L "$root/build/emulator.lock" ] || fail 'Missing shared build/emulator.lock'
    [ -c /dev/kvm ] || fail 'Emulator checks require /dev/kvm'
    exec 9<"$root/build/emulator.lock"
    flock -n 9 || fail 'An emulator check already holds build/emulator.lock'
    set -- --sync-fd 9 --dev-bind /dev/kvm /dev/kvm sh -eu -s -- "$action"
fi
out=$(mktemp -d "$root/build/android-verify-$action.XXXXXX")
printf 'Private Android evidence: %s\n' "$out"

# Only the run's evidence directory is writable on the host; no host ADB, USB or network.
exec bwrap --die-with-parent --unshare-net --unshare-pid --ro-bind / / --proc /proc \
    --dev /dev --tmpfs /run --tmpfs /tmp --clearenv \
    --ro-bind "$root/android" /tmp/source --ro-bind "$tools" /tmp/tools \
    --bind "$out" /tmp/evidence --chdir /tmp \
    --setenv PATH /usr/bin:/bin --setenv LANG C.UTF-8 --setenv HOME /tmp/home \
    "$@" <<'OFFLINE'
{
set -eu
umask 077
action=$1
tools=/tmp/tools
out=/tmp/evidence
export JAVA_HOME=$tools/jdk ANDROID_HOME=$tools/sdk GRADLE_USER_HOME=/tmp/gradle
export PATH="$JAVA_HOME/bin:$PATH"
export JAVA_TOOL_OPTIONS="-Duser.home=$HOME"
export ANDROID_USER_HOME=$HOME/.android ANDROID_AVD_HOME=$HOME/.android/avd
fail() { printf '%s\n' "$*" >&2; exit 1; }
awk -F: 'NR > 2 {gsub(/ /,"",$1); print "network: " $1; if ($1 != "lo") bad=1; else lo=1} END {if (bad || !lo) exit 1}' \
    /proc/net/dev >"$out/network.log"
[ -x "$JAVA_HOME/bin/java" ] && [ -x "$tools/gradle-8.11.1/bin/gradle" ] &&
    [ -d "$tools/gradle-home/caches" ] && [ -f "$ANDROID_HOME/platforms/android-35/android.jar" ] &&
    [ -x "$ANDROID_HOME/build-tools/35.0.0/apksigner" ] || fail 'Incomplete cached JDK, Gradle or SDK'

mkdir -p "$GRADLE_USER_HOME" "$ANDROID_USER_HOME" /tmp/project/app
cp -R "$tools/gradle-home/caches" "$GRADLE_USER_HOME/"
cp /tmp/source/settings.gradle.kts /tmp/source/gradle.properties /tmp/project/
cp -R /tmp/source/app/build.gradle.kts /tmp/source/app/src /tmp/project/app/
cd /tmp/project
set -- :app:assembleDebug :app:assembleDebugAndroidTest
if [ "$action" != gallery ]; then
    set -- "$@" :app:testDebugUnitTest :app:lintDebug
fi
if ! "$tools/gradle-8.11.1/bin/gradle" --offline --no-daemon --no-build-cache --max-workers=2 \
    -Pandroid.builder.sdkDownload=false "$@" >"$out/gradle.log" 2>&1; then
    cat "$out/gradle.log" >&2
    for report in app/build/test-results/testDebugUnitTest app/build/reports/lint-results-debug.*; do
        [ -e "$report" ] || continue
        cp -R "$report" "$out/" || printf 'Could not save diagnostic: %s\n' "$report" >&2
    done
    exit 1
fi
apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
[ -s "$apk" ] && [ -s "$test_apk" ] || fail 'Production debug APK or instrumentation APK is missing'
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose "$apk" >"$out/apk-signature.log"
if [ "$action" != gallery ]; then
    cp -R app/build/test-results/testDebugUnitTest "$out/"
    cp app/build/reports/lint-results-debug.* "$out/"
fi
tail -n 4 "$out/gradle.log"
if [ "$action" = compile ]; then
    verify_packaging() {
        main=/tmp/source/app/src/main
        checkdir=$(mktemp -d /tmp/packaging.XXXXXX) || fail 'Could not create APK check workspace'
        unzip -Z1 "$apk" >"$checkdir/entries" || fail 'Could not list APK entries'
        awk '
            { entry = tolower($0) }
            entry ~ /^(res|assets)\// && entry ~ /jetbrains/ { print "Unexpected JetBrains resource or asset: " $0; bad = 1 }
            entry ~ /\.(ttf|ttc|otf|otc|woff2?)$/ { print "Font: " $0; count++ }
            END { if (count != 3) print "Expected 3 font files, found " count + 0; exit (bad || count != 3) }
        ' "$checkdir/entries" || fail 'APK font inventory does not match'

        compare_entry() {
            unzip -p "$apk" "$1" >"$checkdir/member" || fail "Could not extract APK entry: $1"
            cmp -s "$main/$1" "$checkdir/member" || fail "APK entry differs from Android source: $1"
        }
        # Adwaita from the canonical source; FiraCode Regular and Bold from the canonical preview pins.
        while read -r pin entry; do
            compare_entry "$entry"
            digest=$(sha256sum "$checkdir/member") || fail "Could not hash APK entry: $entry"
            [ "${digest%% *}" = "$pin" ] || fail "APK font does not match its canonical pin: $entry ($digest)"
        done <<'FONT_PINS'
8381c33b9a44f066f2b99dba3d416a2342891e28c956a35dfd8d16ee2987e6d4 res/font/adwaita_sans.ttf
f70580120955ef2e898125684c6f730c234371ca68ea9fa7bb57e29a04b3bb64 res/font/oc_fira_regular.ttf
bbdae200b6cb48421d055a4a7e50ea4bbeb395a46008bc74f8307b1e8738de95 res/font/oc_fira_bold.ttf
FONT_PINS

        while IFS= read -r notice; do
            [ -f "$main/assets/licenses/$notice" ] || fail "Required Android notice missing: $notice"
        done <<'REQUIRED_NOTICES'
AdwaitaSans.txt
FiraCodeNerdFont.txt
NerdFonts.txt
OpenCode.txt
notices/Apache-2.0.txt
notices/Codicons-CC-BY-4.0.txt
notices/Devicon-MIT.txt
notices/Font-Awesome-Extension-MIT.txt
notices/Glyph-Attribution.txt
notices/Hack-extraglyphs-MIT.txt
notices/IEC-Power-Symbols-MIT.txt
notices/Material-Design-Icons-credits.txt
notices/Material-Design-Icons-upstream-notice.txt
notices/Octicons-MIT.txt
notices/Pomicons-OFL-1.1.txt
notices/Powerline-Extra-Symbols-MIT.txt
notices/Powerline-Symbols-MIT.txt
notices/Seti-UI-MIT.txt
notices/Vorillaz-Devicons-MIT.txt
REQUIRED_NOTICES
        (cd "$main" && sha256sum -c) <<'CREDIT_PINS' || fail 'Android glyph credits do not match their approved hashes'
9569986ba1d427a5de4d5eab7d99acea4cb94fe98202002288791d0f9f68cb94  assets/licenses/notices/Glyph-Attribution.txt
a8144c9346fabab1b0d14056e7bd0b31c780fb2004a60312afc1bc72ec540312  assets/licenses/notices/Material-Design-Icons-credits.txt
CREDIT_PINS
        (cd "$main" && find assets/licenses -type f ! -path 'assets/licenses/.gitattributes' -print) \
            >"$checkdir/source-licenses" || fail 'Could not enumerate Android licenses'
        awk '/^assets\/licenses\// && !/\/$/' "$checkdir/entries" >"$checkdir/apk-licenses" || fail 'Could not enumerate APK licenses'
        sort -o "$checkdir/source-licenses" "$checkdir/source-licenses" || fail 'Could not sort Android licenses'
        sort -o "$checkdir/apk-licenses" "$checkdir/apk-licenses" || fail 'Could not sort APK licenses'
        if ! cmp -s "$checkdir/source-licenses" "$checkdir/apk-licenses"; then
            diff -u "$checkdir/source-licenses" "$checkdir/apk-licenses" || :
            fail 'APK license inventory differs from Android source'
        fi
        license_count=0
        while IFS= read -r entry; do
            [ -s "$main/$entry" ] || fail "Empty Android notice: $entry"
            compare_entry "$entry"
            printf 'License: %s\n' "$entry" || fail 'Could not log verified license'
            license_count=$((license_count + 1))
        done <"$checkdir/source-licenses"
        printf 'APK packaging: 3 pinned font faces, %s byte-identical license assets.\n' "$license_count"
    }
    if ! (verify_packaging) >"$out/packaging.log" 2>&1; then
        cat "$out/packaging.log" >&2
        exit 1
    fi
    tail -n 1 "$out/packaging.log"
    exit 0
fi

bin=$ANDROID_HOME/platform-tools/adb
emu=$ANDROID_HOME/emulator/emulator
[ -x "$bin" ] && [ -x "$emu" ] && [ -f "$tools/avd/RemotePi35.avd/config.ini" ] &&
    [ -f "$ANDROID_HOME/system-images/android-35/default/x86_64/system.img" ] || fail 'Incomplete cached Android 15 emulator'
if [ "$action" = gallery ]; then
    command -v identify >/dev/null || fail 'ImageMagick identify is required for gallery'
fi
mkdir -p "$ANDROID_AVD_HOME/RemotePi35.avd"
cp "$tools/avd/RemotePi35.avd/config.ini" "$ANDROID_AVD_HOME/RemotePi35.avd/"
printf 'avd.ini.encoding=UTF-8\npath=%s/RemotePi35.avd\ntarget=android-35\n' "$ANDROID_AVD_HOME" >"$ANDROID_AVD_HOME/RemotePi35.ini"
adb() { timeout 60 "$bin" -s emulator-5554 "$@"; }
pid=
cleanup() {
    result=$?
    trap - EXIT
    trap '' INT TERM HUP
    if [ -n "$pid" ]; then
        timeout 10 "$bin" -s emulator-5554 emu kill >/dev/null 2>&1 || kill "$pid" 2>/dev/null || :
        timeout 15 tail --pid="$pid" -f /dev/null || kill -KILL "$pid" 2>/dev/null || :
        wait "$pid" || :
    fi
    timeout 10 "$bin" kill-server >/dev/null 2>&1 || :
    rm -rf "$out/.frames"
    printf '%s exit=%s; disposable emulator and ADB namespace torn down.\n' "$action" "$result"
    exit "$result"
}
trap cleanup EXIT
trap 'exit 1' INT TERM HUP
timeout 30 "$bin" start-server
"$emu" -avd RemotePi35 -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim \
    -camera-back none -camera-front none -gpu swiftshader_indirect >"$out/boot.log" 2>&1 &
pid=$!
timeout 180 "$bin" -s emulator-5554 wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'
avd=$(adb emu avd name)
printf '%s\n' "$avd" | tr -d '\r' | grep -Fxq RemotePi35 || fail 'ADB did not reach the disposable RemotePi35 AVD'
adb shell 'set -e; input keyevent WAKEUP; wm dismiss-keyguard; input keyevent HOME'
adb install "$apk"
adb install "$test_apk"
adb shell 'until test "$(getprop init.svc.bootanim)" = stopped && dumpsys window | grep -i "mCurrentFocus=.*launcher" >/dev/null; do sleep 1; done; am wait-for-broadcast-idle >/dev/null'

pkg=dev.remotepi
instrument() {
    logfile=$1; shift
    result=0
    timeout 420 "$bin" -s emulator-5554 shell am instrument -w -r "$@" \
        "$pkg.test/androidx.test.runner.AndroidJUnitRunner" >"$logfile" 2>&1 || result=$?
    cat "$logfile"
    if [ "$result" -ne 0 ] || ! grep -Eq '^OK \([1-9][0-9]* tests?\)' "$logfile" ||
        ! grep -q '^INSTRUMENTATION_STATUS_CODE: 0' "$logfile" ||
        ! grep -q '^INSTRUMENTATION_CODE: -1' "$logfile"; then
        printf 'Instrumentation failed or ran no successful tests: %s\n' "$logfile" >&2
        return 1
    fi
}
navigation() {
    adb shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$1"
    sleep 3
    [ "$(adb shell settings get secure navigation_mode)" = "$2" ] || fail "Navigation mode did not switch to $1"
}
viewport() {
    adb shell "set -e; wm size $1; wm density 480; settings put system font_scale $2; settings put secure show_ime_with_hard_keyboard 1; am wait-for-broadcast-idle >/dev/null"
}
viewport 1080x2400 1.0
if [ "$action" = test ]; then
    navigation gestural 2
    instrument "$out/default.instrumentation.log"
    exit 0
fi

cutout=com.android.internal.display.cutout.emulation.hole
adb shell cmd overlay enable-exclusive --category "$cutout"
adb shell 'am wait-for-broadcast-idle >/dev/null'
overlays=$(adb shell cmd overlay list --user current android)
printf '%s\n' "$overlays" | grep -Fxq "[x] $cutout" || fail 'Simulated punch-hole cutout not enabled'

capture() {
    method=$1; profile=$2; theme=$3; size=$4; shift 4
    night=no; [ "$theme" != dark ] || night=yes
    adb shell "set -e; cmd uimode night $night; sleep 2; am wait-for-broadcast-idle >/dev/null"
    stem=$out/$profile-$theme
    adb shell 'set -e; getprop ro.build.version.release; cmd uimode night; settings get system font_scale; settings get secure default_input_method; settings get secure navigation_mode; wm size; wm density; cmd overlay list | grep -E "navbar|cutout.emulation"' >"$stem.device.log"
    adb shell run-as "$pkg" rm -rf cache/product-gallery
    if ! instrument "$stem.instrumentation.log" -e class "dev.remotepi.GalleryTest#$method" -e productGallery true -e theme "$theme"; then
        adb exec-out run-as "$pkg" cat cache/product-gallery/insets.txt >"$stem.insets.log" || :
        fail "Gallery failed: $profile/$theme"
    fi
    grep -Fq 'OK (1 test)' "$stem.instrumentation.log" || fail "Wrong test count for $method"
    adb exec-out run-as "$pkg" cat cache/product-gallery/insets.txt >"$stem.insets.log"
    [ -s "$stem.insets.log" ] || fail "Missing inset evidence for $profile/$theme"
    frames=$out/.frames/$profile/$theme
    mkdir -p "$frames"
    for scene do
        file=$frames/$scene.png
        adb exec-out run-as "$pkg" cat "cache/product-gallery/$scene.png" >"$file"
        [ "$(identify -ping -format '%m %wx%h' "$file")" = "PNG $size" ] || fail "Missing or invalid frame: $scene $profile/$theme"
    done
}
# Refresh SystemUI after applying the cutout; keep the first capture gesture-dark.
navigation threebutton 0
navigation gestural 2
adb shell 'set -e; cmd uimode night no; am wait-for-broadcast-idle >/dev/null'
for theme in dark light; do
    capture renderScreens gallery-gesture "$theme" 1080x2400 \
        chat drawer new projects writing models attach commands running steer changes question watch offline
done
# renderScreens has no scene filter; keep the Writing spot check without changing the fixture.
navigation threebutton 0
capture renderScreens gallery-three-button light 1080x2400 writing

viewport 960x1920 2.0
for mode in gesture three-button; do
    case "$mode" in
        gesture) navigation gestural 2 ;;
        three-button) navigation threebutton 0 ;;
    esac
    for theme in dark light; do
        capture busyActionsWithRealImeAtLargeText "pressure-$mode" "$theme" 960x1920 busy-ime busy-choices busy-after-back
    done
done
mv "$out/.frames" "$out/renders"
} </dev/null
OFFLINE
