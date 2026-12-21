"""Dark permission and offline references. Leave dark mode selected for the final revoke."""
from device import APP, PORT, adb, run, verify
from scene import fixture_pid, verify_fixture

assert PORT == "5588"
verify()
verify_fixture(fixture_pid(), "mock")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:Search sessions", "click:Workspace options", "settle",
    "click:Remote host", "settle", "click:Display & feedback", "settle", "click:Dark", "settle",
    "key:BACK", "settle", "key:BACK", "settle", "click:Publish the Android beta",
    "settle:.8", "shot:permissions", r"expect:\$ git push origin beta", "key:BACK", "settle",
    "click:Sessions", "settle", "click:Dashboard dark mode", "settle", "click:Message Pi",
    "settle", "text:Run the full test suite.", "key:BACK", "settle", "key:HOME", "settle:.8")
try:
    adb("reverse", "--remove", "tcp:8788")
    run("start", "settle:1.6", "shot:offline", "expect:Connection lost", "expect:Run the full test suite.",
        "click:Dashboard dark mode, .+", "settle", "shot:offline-host-details",
        "expect:Forget host", "absent:Display & feedback")
finally:
    adb("reverse", "tcp:8788", "tcp:8788")
print("Dark approval and offline draft and host details passed.")
