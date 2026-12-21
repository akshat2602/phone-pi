"""Exercise Android dictation and failed/retried upload with the AOSP test recognizer."""
from pathlib import Path
from device import APP, PORT, adb, clear_mock_draft, record, run, verify
from speech.smoke import FINAL, main as speech

assert PORT == "5586"
verify()
pid = Path("/tmp/opencode/pi-run/5586/pid").read_text()
assert Path("/proc", pid, "cmdline").read_bytes().endswith(b"5586\0mock\0")
photo = "/sdcard/Pictures/orbit-0.png"
adb("push", "/tmp/opencode/refs/orbit-0.png", photo)
adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + photo)
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "click:Dashboard dark mode", "settle")
clear_mock_draft()


def select_photo():
    run("click:Image", "settle:1", "click:Photo taken.*", "settle", "click:Add .1.", "settle:1")


def select_all():
    adb("shell", "input", "keycombination", "-t", 120, "KEYCODE_CTRL_LEFT", "KEYCODE_A")
    run("settle:.3")


with record("voice"):
    speech()
    run("settle", "expect:Command", "expect:EditText", "shot:voice-images-voice-cancel",
        "click:Dictate a message", "settle:1.4",
        "tap:320,819", "settle:1.3", "expect:Transcript ready", "tap:325,817", "settle:.9",
        "shot:voice-images-voice-inserted", "expect:" + FINAL)
    select_photo()
    run("shot:voice-images-picker-selected")
    try:
        # WSS stays open, but the separate HTTPS upload cannot connect.
        adb("reverse", "--remove", "tcp:8787")
        run("click:Attach 1 image", "settle:1", "shot:upload-error", "expect:Couldn't attach 1 image.*")
    finally:
        adb("reverse", "tcp:8787", "tcp:8787")
    run("click:Attach 1 image", "settle:1", "shot:upload-retried", "expect:" + FINAL, "expect:Command",
        "click:Remove image 1", "settle", "expect:" + FINAL, "absent:Remove image 1")
    select_all()
    edited = "Make the chart labels brighter."
    run("text:" + edited, "settle", "shot:voice-images-voice-edit", "expect:" + edited)
    select_all()
    run("key:DEL", "settle", "shot:voice-images-removed", "expect:Stop run")
    select_photo()
    run("click:Attach 1 image", "settle:1", "shot:voice-images-attached", "expect:Command",
        "click:Image 1", "settle:.8", "shot:voice-images-preview", "expect:Close",
        "absent:Preview unavailable.*", "click:Close", "settle", "click:Session options",
        "settle", "click:Stop run", "settle", "click:Send message", "settle:.3", "shot:voice-images-image-sent",
        "expect:Working", "expect:Image 1", "absent:Remove image 1")
print("Dictation, failed upload retry, removal, edit, preview and image-only delivery passed.")
