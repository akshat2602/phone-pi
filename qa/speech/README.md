# Android dictation fixture (emulator-5586)

This test-only APK lets Pi Remote use Android's real `SpeechRecognizer` IPC
on the `PiRemoteTest` AOSP AVD without a recognition engine. It supplies the
V2 sample from `media.js`: a partial after 650 ms, then end-of-speech after
seven seconds (or when you tap **Finish**), and the final transcript 750 ms
later. It does not open the microphone, read audio, or use the network.
Pi Remote still requests its normal microphone permission.

### Build, install, and select

Run from the repo root in Bash. Keep this shell for restore.

```bash
source /tmp/opencode/pi-android/env
apk=$(qa/speech/build.sh)
dev() { adb -P 5043 -s emulator-5586 "$@"; }

# Do not proceed unless this is the dedicated AVD.
dev emu avd name                       # first line must be PiRemoteTest
dev shell getprop ro.kernel.qemu        # must be 1

user_id=$(dev shell am get-current-user)
key=voice_recognition_service
pkg=dev.piremote.qa.speech
component="$pkg/.V2RecognitionService"
previous=$(dev shell settings --user "$user_id" get secure "$key")
printf 'Save for restore: user=%s previous=%q\n' "$user_id" "$previous"
# If previous is already the fixture component, recover the original value first.

dev install --user "$user_id" -r -t -g "$apk"
dev shell settings --user "$user_id" put secure "$key" "$component"
dev shell settings --user "$user_id" get secure "$key"   # must echo $component
```

This changes the **default** recognizer for that emulator user, not the
manufacturer's on-device recognizer. Use an AOSP image without an available
on-device engine: Pi Remote correctly prefers one if configured.

### Test

Open a scratch chat in Pi Remote, leave the draft empty, and grant its
microphone permission through the app. Close the dictation sheet if open.
Run `PI_AVD=5586 python3 qa/speech/smoke.py` (uses `qa/device.py`, including
its Pillow dependency). It checks Listening with the exact partial,
automatic Transcript ready with the exact final, Retry, Finish, and Cancel
without insertion. The test never sends a message.

For the edit path: start dictation and tap **Finish** while Listening. Check
**Transcribing…** then **Transcript ready**, with `In dark mode, make the chart
labels brighter and soften the grid lines.` Edit the transcript, tap
**Finish** again, and verify that only the edited text appears in the draft.
Clear the scratch draft without sending. Also try tapping **Cancel** during
Listening; after eight seconds, neither the sheet nor text should reappear.

### Restore

Close the dictation sheet before restoring. In the same shell, use the
saved value (including `null` for absent, or an empty string):

```bash
if [[ $previous == null ]]; then
    dev shell settings --user "$user_id" delete secure "$key"
elif [[ -z $previous ]]; then
    dev shell "settings --user $user_id put secure $key ''"
else
    dev shell settings --user "$user_id" put secure "$key" "$previous"
fi
dev shell pm uninstall --user "$user_id" "$pkg"
dev shell settings --user "$user_id" get secure "$key"  # must match saved value
```

Uninstall removes the fixture's permission/AppOps state. If the framework
rewrote the setting during uninstall, repeat just the settings restore above.
The app and emulator are not touched by `build.sh`.
