"""Fresh visual fixture: verify preview isolation and the two follow-up routes."""
from device import APP, adb, nodes, record, run, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "mock")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:Search sessions")
with record("sessions-search"):
    run("click:Search sessions", "settle", "text:atlas", "settle", "click:Fix token refresh",
        "settle", "expect:.*12 authentication tests passed.*", "click:Sessions", "settle",
        "click:New session", "settle", "click:orbit-web", "settle:.8", r"expect:What should Pi work on\?",
        "click:Sessions", "settle")
run("click:Dashboard dark mode", "settle",
    "click:Session options", "settle", "click:Skills & commands", "settle",
    "click:Extensions", "settle", "click:/shell-guard", "settle",
    "click:Preview permission request", "settle", "expect:Preview only.*", "shot:guard-example",
    "click:Allow once", "settle", "expect:Nothing will run.*", "key:BACK", "settle",
    "key:BACK", "settle", "expect:Running tests", "click:Add context", "settle",
    "click:Suggested prompt", "settle:.8", "expect:Use the system theme by default.")
with record("steer-queue"):
    run("click:Queue", "click:Send message", "settle", "expect:Queued follow-up",
        "click:Recall and edit message", "settle", "click:Steer", "click:Send message",
        "settle", "expect:Steer pending", "settle:4", "shot:steer-delivered")
    # Reuse each hierarchy while the fixture's 15-second turn is still running.
    def tap(bounds):
        l, t, r, b = bounds
        adb("shell", "input", "tap", (l+r)//2, (t+b)//2)
    screen = dict(nodes())
    assert "Got it. I’ll adjust the current changes." in screen and "Steer pending" not in screen
    tap(screen["Message Pi"])
    run("settle", "text:Check the theme again.", "settle")
    screen = dict(nodes())
    tap(screen["Queue"])
    run("settle:.25")
    tap(screen["Send message"])
    run("settle", "expect:Queued follow-up", "settle:10", "shot:queue-delivered")
labels = [name for name, _ in nodes()]
assert "Queued follow-up" not in labels
before = labels.index("All 24 tests passed. The theme preference is saved.")
after = labels.index("I’ll start on that follow-up now.")
assert labels.count("Check the theme again.") == 1 and before < labels.index("Check the theme again.") < after
print("Read-only guard preview, suggested prompt, recall, Steer and Queue delivery order passed.")
