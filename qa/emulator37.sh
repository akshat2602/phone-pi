#!/usr/bin/env bash
# Provision or verify the dedicated API 37 emulator; leave it running for QA.
# Set PI_CAMERA_QR to an absolute image path when starting for pairing QA.
set -euo pipefail

env_file=/tmp/opencode/pi-android/env
fail() { printf '%s\n' "$*" >&2; exit 1; }
[[ -r $env_file ]] || fail "Missing isolated Android environment: $env_file"
source "$env_file"

name=PiRemote37
port=5588
serial=emulator-$port
image='system-images;android-37.0;default;x86_64'
state="$HOME/.cache/pi-remote-qa"
export ANDROID_AVD_HOME="$state/avd"
export TMPDIR="$state/tmp"
mkdir -p "$ANDROID_AVD_HOME" "$TMPDIR"
exec 9>"$state/$name.lock"
flock -n 9 || fail "$name is already being provisioned"

log="$state/$name.log"
config="$ANDROID_AVD_HOME/$name.avd/config.ini"
image_dir=${image//;/\/}
if [[ ! -f "$ANDROID_HOME/$image_dir/package.xml" ]]; then
    [[ -s "$ANDROID_HOME/licenses/android-sdk-license" ]] ||
        fail "No accepted Android SDK license in $ANDROID_HOME"
    # Do not accept any new license or install into a host SDK.
    JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$TMPDIR" \
        sdkmanager --sdk_root="$ANDROID_HOME" --install "$image" </dev/null
fi
if [[ ! -f "$ANDROID_AVD_HOME/$name.ini" ]]; then
    # The isolated CLI lives outside the SDK, so its inferred SDK root is wrong.
    printf 'no\n' |
        JAVA_OPTS="${JAVA_OPTS:-} -Dcom.android.sdkmanager.toolsdir=$ANDROID_HOME/cmdline-tools/latest" \
        avdmanager create avd --name "$name" --package "$image" --device pixel_6
    # 824 × 1768 physical pixels at 320 dpi is the 412 × 884 dp reference viewport.
    sed -i -E 's/^hw\.lcd\.width *=.*/hw.lcd.width=824/;
               s/^hw\.lcd\.height *=.*/hw.lcd.height=1768/;
               s/^hw\.lcd\.density *=.*/hw.lcd.density=320/' "$config"
fi
[[ $(sed -n 's/^image\.sysdir\.1 *= *//p' "$config") == "$image_dir/" ]] ||
    fail "$name does not use the expected image: $image"
# Older avdmanager writes android-0 for dotted API levels, disabling camera protocol 1.
if grep -Fxq 'target=android-0' "$ANDROID_AVD_HOME/$name.ini"; then
    sed -i 's/^target=android-0$/target=android-37.0/' "$ANDROID_AVD_HOME/$name.ini"
fi

device() { timeout 5s adb -P 5043 -s "$serial" "$@"; }
is_ours() { [[ $(device shell getprop ro.boot.qemu.avd_name 2>/dev/null) == "$name" ]]; }

adb -P 5043 start-server
if ! is_ours; then
    listeners=$(ss -Hltn "sport = :$port or sport = :$((port + 1))")
    [[ -z $listeners ]] || fail "Ports $port/$((port + 1)) are in use; cannot verify $name"
    camera=()
    if [[ ${PI_CAMERA_QR:-} ]]; then
        [[ -r $PI_CAMERA_QR ]] || fail "Missing camera image: $PI_CAMERA_QR"
        camera=(-camera-back "imagefile:$PI_CAMERA_QR")
    fi
    # Avoid the ranchu mapper's ColorBufferDma assertion when reading pixels.
    setsid emulator -avd "$name" -port "$port" -no-window -no-audio -no-snapshot \
        -gpu lavapipe -feature GLDirectMem,HasSharedSlotsHostMemoryAllocator "${camera[@]}" \
        </dev/null >"$log" 2>&1 9>&- &
    emulator_pid=$!
fi

deadline=$((SECONDS + 240))
until is_ours && [[ $(device shell getprop sys.boot_completed 2>/dev/null) == 1 ]] &&
    [[ $(device shell service check window 2>/dev/null) == 'Service window: found' ]]; do
    if [[ -n ${emulator_pid:-} ]] && ! kill -0 "$emulator_pid" 2>/dev/null; then
        fail "$name exited before boot; see $log"
    fi
    ((SECONDS < deadline)) || fail "$name did not boot within 240 seconds; see $log"
    sleep 2
done
sdk=$(device shell getprop ro.build.version.sdk)
[[ $sdk == 37 ]] || fail "$serial reports API $sdk, expected 37"

size=$(device shell wm size | tail -n 1)
density=$(device shell wm density | tail -n 1)
[[ ${size##*: } == 824x1768 && ${density##*: } == 320 ]] ||
    fail "$serial returned unexpected display metrics: $size; $density"
# Use Android's own gesture bar and centered punch-hole insets for visual QA.
device shell cmd overlay enable-exclusive --user current --category \
    com.android.internal.systemui.navbar.gestural
device shell cmd overlay enable-exclusive --user current --category \
    com.android.internal.display.cutout.emulation.hole
printf '%s (%s) is booted: API %s, 412x884 dp. Use adb -P 5043 -s %s.\n' \
    "$name" "$serial" "$sdk" "$serial"
