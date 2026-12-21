"""Matched Dashboard photo picker, using only the two API 37 Orbit fixtures from images.py."""
from images import OUT, adb, picker, run, tap, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "mock")
adb("shell", "am", "force-stop", "dev.piremote")
run("start", "settle:1", "click:Dashboard dark mode", "settle", "expect:Running tests")
for theme in ("Dark", "OLED", "Light"):
    folder = theme.lower()
    (OUT / folder).mkdir(exist_ok=True)
    run("click:Dashboard dark mode, .+", "settle", "click:Display & feedback", "settle",
        "click:" + theme, "settle", "key:BACK", "settle", "key:BACK", "settle")
    photos = picker()
    run(f"shot:{folder}/voice-images-picker")
    for tile in photos:
        tap(tile)
    run("settle", r"click:Add \(2\)", "settle:.9", "expect:Attach 2 images",
        f"shot:{folder}/voice-images-picker-selected", "click:Remove selected image 2", "settle",
        "expect:Attach 1 image", "click:Remove selected image 1", "settle",
        "absent:Attach images", "absent:Remove image 1", "expect:Running tests")
print("Photo selection, removal and dismissal without upload passed in all themes.")
