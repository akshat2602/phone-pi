"""Matched tree fixture: node qa/server.mjs <PI_AVD> tree, on-screen IME enabled."""
from pathlib import Path
import subprocess
import sys

from device import APP, OUT, adb, record, run, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "tree")
move = "Move the switch into the account menu instead."
answer = "I’ll group it with the other appearance settings."
current = "The default now follows the system theme. All 24 tests passed."
draft = "My existing draft"


def focused(*actions, shot=None):
    run("settle:1.2")
    if shot:
        run("shot:" + shot)
    assert b"mIsInputViewShown=true" in adb("shell", "dumpsys", "input_method"), "Android IME is not visible"
    run("expect:Command", *actions)


themes = sys.argv[1:] or ("dark", "oled", "light")
for theme in themes:
    adb("shell", "am", "force-stop", APP)
    run("start", "settle:1", "click:Dashboard dark mode", "settle", "click:Dashboard dark mode, .+", "settle",
        "click:Display & feedback", "settle", "click:" + {"dark":"Dark", "oled":"OLED", "light":"Light"}[theme],
        "settle", "key:BACK", "settle", "key:BACK", "settle")
    if theme != themes[-1]:
        (OUT / theme).mkdir(exist_ok=True)
        run("click:Session tree", "settle:.7", f"shot:{theme}/tree", "expect:Current",
            "click:" + move, "settle", f"shot:{theme}/tree-prompt-preview", "expect:" + move)
with record("tree-navigation"):
    run("click:Session tree", "settle:.7", "shot:tree", "expect:Current", "expect:" + move,
        "click:" + current, "settle", "shot:tree-current-reply", "expect:Return to chat",
        "key:BACK", "settle", "click:" + answer, "settle", "shot:tree-reply-preview",
        "expect:" + answer, "key:BACK", "settle", "click:" + move, "settle",
        "shot:tree-prompt-preview", "expect:" + move, "click:Fork into new session")
    focused("expect:Fork · Dashboard dark mode", "expect:" + move, shot="tree-fork-draft")
run("key:BACK", "settle", "click:Sessions", "settle", "click:Dashboard dark mode",
    "settle", "expect:Use the system theme by default.", "click:Message Pi", "settle",
    "text:" + draft, "settle:.6", "expect:" + draft)
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "click:Dashboard dark mode", "settle:.65", "expect:" + draft,
    "shot:tree-draft-after-force-stop", "click:Session tree", "settle",
    "click:" + move, "settle", "shot:tree-draft-guard", "expect:Send or clear your existing draft first.",
    "key:BACK", "settle", "click:" + answer, "settle", "click:Continue from here")
focused("expect:" + draft, "expect:" + answer, shot="tree-continue-reply-draft")
adb("shell", "input", "keycombination", "-t", 120, "KEYCODE_CTRL_LEFT", "KEYCODE_A")
run("settle:.3", "key:DEL", "settle", "expect:Message Pi…", "absent:" + draft, "click:Session tree", "settle",
    "click:" + current, "settle", "click:Continue from here")
focused("expect:" + current, "expect:Message Pi…")
run("click:Session tree", "settle", "click:" + answer, "settle", "click:Continue from here")
focused("expect:" + answer, "expect:Message Pi…", "absent:" + draft, shot="tree-continue-reply")
run("click:Session tree", "settle", "click:" + move, "settle", "click:Continue from here")
focused("expect:" + move, shot="tree-continue-prompt")
run("key:BACK", "settle", "click:Sessions", "settle", "click:New session",
    "settle", "click:orbit-web", "settle:.75", r"expect:What should Pi work on\?", "click:Session tree", "settle",
    "shot:tree-empty", "expect:No messages yet")
for still in OUT.glob("tree*.png"):
    ref = Path("/tmp/opencode/refs/v2", themes[-1], still.name)
    if ref.is_file():
        subprocess.run([sys.executable, Path(__file__).with_name("compare.py"), ref, still,
                        OUT / "compare" / still.stem], stdout=subprocess.DEVNULL, check=True)
print("Matched tree, previews, force-stop draft retention, focused continuations, fork and empty tree passed.")
