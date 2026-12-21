"""Check a new session and its unsent suggestion in each theme on a fresh mock."""
from device import APP, OUT, adb, nodes, run, verify
from nested import fork
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "mock")
for theme in ("Light", "OLED", "Dark"):
    adb("shell", "am", "force-stop", APP)
    folder = theme.lower()
    (OUT / folder).mkdir(exist_ok=True)
    run("start", "settle:1", "click:Workspace options", "settle", "click:Remote host", "settle",
        "click:Display & feedback", "settle", "click:" + theme, "settle", "key:BACK", "settle",
        "key:BACK", "settle", "tap:200,821", "settle", "click:orbit-web", "settle:1",
        r"expect:What should Pi work on\?", "expect:Command", f"shot:{folder}/sessions-new-empty",
        "click:Suggest a task", "settle", "expect:Summarize the latest changes in this project.",
        "expect:Send message", r"expect:What should Pi work on\?")
    fork(folder)
    assert any(b[3] - b[1] >= 96 for name, b in nodes() if name == "Suggest a task"), "Clipped suggestion"
print("New session, keyboard, unsent suggestion and message fork passed in all themes.")
