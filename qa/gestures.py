"""Guide playback, direct gestures and their menu alternatives on the paired mock AVD."""
from pathlib import Path
from device import APP, PORT, adb, clear_mock_draft, record, run, verify

assert PORT == "5586"
verify()
pid = Path("/tmp/opencode/pi-run/5586/pid").read_text()
assert Path("/proc", pid, "cmdline").read_bytes().endswith(b"5586\0mock\0")


def open_chat():
    adb("shell", "am", "force-stop", APP)
    run("start", "settle:1", "click:Dashboard dark mode", "settle:.6")
    clear_mock_draft()


def demonstrate(y, name, expected):
    open_chat()
    run("tap:33,78", "settle", "tap:378,80", "settle", "click:Gesture guide", "settle",
        f"tap:151,{y}", "settle:.6", f"shot:guide-{name}-motion", "settle:1", f"shot:guide-{name}",
        "expect:" + expected)


demonstrate(227, "hold", "Copy message")
run("click:Copy message", "settle", "shot:live-copy-message", "tap:44,185", "settle",
    "click:Quote in reply", "settle", "shot:live-quote-message", "expect:> Add a dark mode toggle.*")
open_chat()
run("tap:44,185", "settle", "click:Reuse in composer", "settle", "shot:live-reuse-message",
    "expect:Add a dark mode toggle.*")
demonstrate(310, "pull", "Draft")
demonstrate(393, "pin", "Undo")
run("click:Undo", "settle")
demonstrate(473, "archive", "Undo")
run("click:Undo", "settle")
demonstrate(555, "patch", "2 / 3")
run("swipe:1,441,11,440,250", "settle", "shot:gestures-edge-cancelled", "expect:2 / 3",
    "swipe:1,442,222,441,260", "settle", "shot:gestures-edge-back", "expect:Session options")
demonstrate(637, "double", "View patch")
demonstrate(717, "back", "Session options")
run("swipe:204,742,202,710,300", "settle", "absent:Draft", "swipe:205,742,205,508,300",
    "settle", "shot:composer-pulled", "expect:Draft", "click:Collapse", "settle")
open_chat()
with record("live-tools"):
    run("tap:145,377", "settle:.7", "tap:145,377", "settle",
        "tap:117,622", "settle:.09", "tap:117,622", "settle:.8",
        "swipe:32,478,32,297,240", "settle", "click:Running tests",
        "settle", "expect:Run details", "key:BACK", "settle")
open_chat()
with record("gestures"):
    run("swipe:210,188,210,188,685", "settle", "expect:Copy message",
        "swipe:205,460,205,731,310", "settle", "absent:Copy message", "shot:gestures-sheet-dismiss",
        "tap:143,693", "settle", "swipe:1,441,11,440,250", "settle",
        "shot:gestures-edge-list", "expect:Expand all files",
        "swipe:1,442,222,441,650", "settle", "expect:Session options")
with record("review"):
    run("tap:143,693", "settle", "tap:127,194", "settle", "swipe:310,400,95,401,250",
        "settle:.85", "click:Previous file", "settle:.55", "tap:120,360", "settle:.6",
        "click:Comment on useTheme.ts:5", "settle", "expect:@src/hooks/useTheme.ts:5 *")
open_chat()
run("tap:377,79", "settle", "shot:sheet-before-drag", "swipe:205,330,205,363,240",
    "settle", "expect:Skills & commands", "swipe:205,330,205,545,300", "settle",
    "shot:gestures-options-dismiss", "expect:Running tests", "absent:Skills & commands",
    "tap:143,693", "settle", "swipe:134,195,134,195,710", "settle",
    "click:Comment on useTheme.ts", "settle", "shot:review-file-comment", "expect:@src/hooks/useTheme.ts *")
open_chat()
run("tap:143,693", "settle", "click:Expand all files", "settle", "shot:review-all-expanded",
    "click:Next file", "settle", "expect:1 / 3", "click:Next file", "settle", "expect:2 / 3",
    "shot:review-adjacent-file", "click:Next file", "settle", "expect:3 / 3",
    "swipe:274,473,115,475,210", "settle", "expect:3 / 3")
open_chat()
with record("composer"):
    run("tap:170,773", "settle", "text:Use the system theme by default.", "settle",
        "swipe:205,357,205,216,280", "settle:.65", "expect:Draft", "click:File", "settle:.85",
        "click:src/hooks/useTheme.ts", "settle", "click:Collapse", "settle", "click:Queue",
        "click:Send message", "settle:.7", "shot:composer-queued-path", "click:Recall and edit message",
        "settle", "shot:composer-recalled-path", "expect:Use the system theme by default. src/hooks/useTheme.ts *")
print("Seven demonstrations, drag thresholds, menu actions, file comments and review navigation passed.")
