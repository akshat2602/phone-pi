"""Capture V2 with qa/server.mjs 5586 mock, matching display size and test recognizer."""
from pathlib import Path
import subprocess
import sys

import device

theme = sys.argv[1]
tones = {"light": "Light", "dark": "Dark", "oled": "OLED"}
assert theme in tones and device.PORT == "5586"
device.verify()
assert device.adb("shell", "wm", "size").strip().endswith(b"824x1768")
state = Path("/tmp/opencode/pi-run/5586")
assert Path("/proc", (state / "pid").read_text(), "cmdline").read_bytes().endswith(b"5586\0mock\0")
device.OUT = device.OUT / theme
device.OUT.mkdir(exist_ok=True)
refs = Path("/tmp/opencode/refs/v2") / theme


def capture(name):
    device.shot(name)
    if (refs / f"{name}.png").exists():
        subprocess.run([sys.executable, Path(__file__).with_name("compare.py"), refs / f"{name}.png",
                        device.OUT / f"{name}.png", device.OUT / "compare" / name],
                       stdout=subprocess.DEVNULL, check=True)


def play(*steps):
    for step in steps:
        if isinstance(step, tuple):
            device.run("tap:%d,%d" % step, "settle")
        elif step == "back":
            device.run("key:BACK", "settle")
        elif ":" in step:
            device.run(step, "settle")
        else:
            capture(step)


device.adb("shell", "am", "force-stop", device.APP)
device.run("start", "settle:1", "expect:Dashboard dark mode")
play((378, 79), "click:Remote host", "click:Display & feedback", "click:" + tones[theme],
     "display", "back", "back", "sessions", (130, 395))
device.clear_mock_draft()
play("live", "expect:Running tests", (145, 377), "live-tool-output", (145, 377),
     (145, 425), "click:View patch", "live-tool-patch", "expect:1 / 3",
     "swipe:310,400,95,401,250", "review-adjacent-file", "expect:2 / 3",
     "swipe:95,400,310,401,250", "review",
     (123, 362), "review-line-selected", "expect:Comment on useTheme.ts:5",
     "swipe:1,422,240,425,280", "expect:Running tests",
     (328, 80), "running-tree", (150, 187), "running-tree-preview", "back", "back",
     (361, 694), "context", (110, 312), "context-part-expanded", (110, 312),
     (345, 485), "context-session-totals", "back", (190, 821), "context-busy",
     "expect:Pi is still working", "back", "back",
     (378, 80), "live-options", "click:Skills & commands", "skills",
     (120, 431), "skills-skill-details", "back", (280, 242), "skills-templates",
     (130, 425), "skills-template-details", "back", (112, 300), "skills-extensions",
     (133, 418), "skills-shell-guard", "back", (116, 504), "skills-test-status", "back",
     (319, 293), "skills-commands", "back", (144, 80), "live-host-details",
     "click:Display & feedback", "display-feedback", "click:Gesture guide", "gestures", "back",
     "swipe:205,193,205,193,625", "live-message-actions", "expect:Message actions", "back",
     (115, 624), "settle:0.4", "live-run-details", "back",
     (309, 817), "settle:0.55", "voice-images", "expect:Listening", (320, 818),
     "settle:0.6", "voice-images-voice-ready", "expect:Transcript ready", (85, 820),
     "expect:Command", "text:Use the system theme by default.", "composer",
     "expect:Use the system theme by default.", "click:Expand composer", "composer-expanded",
     "expect:Draft", "click:Collapse", "composer-collapsed", "click:File", "composer-paths")
print(f"Captured {theme} at {device.OUT}")
