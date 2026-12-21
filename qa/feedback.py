"""Focused workspace and context feedback captures on a fresh API 37 mock."""
import sys
from device import APP, PORT, adb, clear_mock_draft, run, verify
from scene import fixture_pid, verify_fixture

assert PORT == "5588"
verify()
verify_fixture(fixture_pid(), "mock")
theme = {"dark": "Dark", "oled": "OLED", "light": "Light"}[sys.argv[1]]
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "click:Workspace options", "settle", "click:Remote host", "settle",
    "click:Display & feedback", "settle", "click:" + theme, "settle",
    "key:BACK", "settle", "key:BACK", "settle", "swipe:301,520,153,521,240", "settle",
    "click:Undo", "settle", "shot:sessions-archive-undo", "absent:Archived", "click:Dashboard dark mode", "settle")
clear_mock_draft()
run("click:Stop run", "settle", "shot:live-stopped", "expect:Run stopped. Changes are still on the host.",
    "tap:366,694", "settle", "tap:197,821", "settle", "shot:context-compact-confirm",
    "tap:304,814", "settle", "shot:context-compact-progress", "tap:199,815", "settle:2",
    "shot:context-compact-cancel", "expect:64%", "click:Compact context", "settle",
    "click:Compact now", "settle:2.5", "shot:context-compacted", "expect:Context compacted.*")
print(theme, "Undo, Stop, compaction cancellation and completion passed.")
