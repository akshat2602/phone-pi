"""A selected Orbit image disappears before Attach; don't drop the draft or upload it."""
from pathlib import Path
from uuid import uuid4
from device import APP, PORT, adb, clear_mock_draft, run, verify
from images import SOURCES, picker, tap
from scene import fixture_pid, verify_fixture

assert PORT == "5588"
verify()
verify_fixture(fixture_pid(), "mock")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "click:Dashboard dark mode", "settle")
clear_mock_draft()
draft = "Keep this message"
run("click:Message Pi", "settle", "text:" + draft, "key:BACK", "settle")
tap(picker()[0])
run("settle", r"click:Add \(1\)", "settle:1", "expect:Attach 1 image")
saved = []
try:
    for source in SOURCES:
        path = Path("/sdcard/Pictures/PiRemoteQA") / source.name
        assert adb("exec-out", "cat", path) == source.read_bytes()
        temp = path.with_suffix("." + uuid4().hex)
        adb("shell", "mv", path, temp)
        saved.append((path, temp))
    run("click:Attach 1 image", "settle", "expect:Couldn't attach 1 image.*", "shot:photo-unavailable",
        "click:Remove selected image 1", "settle", "expect:" + draft, "absent:Remove image 1")
finally:
    for path, temp in saved:
        adb("shell", "mv", temp, path)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file://" + str(path))
clear_mock_draft()
print("Unavailable image was removable and the draft survived.")
