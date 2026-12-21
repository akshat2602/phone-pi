"""Path wrapping and queued recall. Pass light, dark or oled on a fresh paired mock."""
import re
import sys
from device import run, verify
from nested import SAMPLE, THEME_PATH, draft_still, insert_path, open_chat
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "mock")
theme = {"dark": "Dark", "oled": "OLED", "light": "Light"}[sys.argv[1]]
open_chat()
run("click:Dashboard dark mode, .+", "settle", "click:Display & feedback", "settle",
    "click:" + theme, "settle", "key:BACK", "settle", "key:BACK", "settle")
insert_path()
draft = f"{SAMPLE} {THEME_PATH}"
run("click:Expand composer", "settle", f"expect:{re.escape(draft)} *", "click:Collapse", "settle",
    "click:Queue", "settle", "click:Send message", "settle", "click:Recall and edit message", "settle")
draft_still(draft, "composer-path-recalled")
print(theme, "path insertion, expansion, collapse and queued recall passed.")
