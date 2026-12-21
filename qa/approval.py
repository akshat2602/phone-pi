"""Use real Pi confirmations on a disposable offline project: node qa/server.mjs <PI_AVD> approval."""
from device import APP, PORT, adb, nodes, run, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "approval")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:No sessions yet", "click:New session", "settle",
    "click:orbit-web", "settle:1.5", "expect:Fixture")


def prompt(text):
    run("click:Message Pi", "settle", "text:" + text, "key:BACK", "settle",
        "click:Send message", "settle:1", "expect:Allow this command\\?")


prompt("/inspect")
run("expect:Inspect\\?", "expect:Check project status", "shot:approval-command", "key:HOME", "settle:.8")
route = {"5586": "tcp:8787", "5588": "tcp:8788"}[PORT]
try:
    adb("reverse", "--remove", route)
    run("start", "settle:1.6", "expect:Reconnect to respond.*", "shot:approval-offline",
        "click:Allow once", "settle", "expect:Check project status", "key:HOME", "settle:.8")
finally:
    adb("reverse", route, route)
run("start", "settle:1.2", "expect:Check project status", "absent:Reconnect to respond.*",
    "shot:approval-reconnected", "click:Deny", "settle:.9", "expect:Message Pi…", "absent:Review permission")
for decision, evidence, result in [("Deny", "Failed:", "Denied on the phone"), ("Allow once", "Ran", "approved")]:
    prompt("test permission")
    run(r"expect:printf 'approved\\n'", "expect:Allow bash once\\?", "shot:approval-tool",
         "key:BACK", "settle", "click:Review permission", "settle", "click:" + decision,
         "settle:1", "expect:Finished", "absent:Review permission")
    name = "approval-" + decision.split()[0].lower()
    run(f"shot:{name}-order")
    visible = nodes()
    tool = max((bounds for label, bounds in visible if label.startswith(evidence + " ")), key=lambda b: b[1])
    finished = max((bounds for label, bounds in visible if label == "Finished"), key=lambda b: b[1])
    assert tool[3] <= finished[1], f"{decision}: tool evidence was not above Finished: {visible}"
    run(f"click:{evidence} .*", "settle", f"shot:{name}", "expect:.*\\n" + result + ".*")
print("Extension confirmed before ack, exact bash approval, deny and single-use allow passed.")
