"""Fresh visual fixture: permission preview, dismiss, reopen and deny the simulated push."""
from device import APP, adb, record, run, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "mock")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "click:Publish the Android beta", "settle:.8",
    r"expect:\$ git push origin beta", "expect:Allow once", "expect:Deny")
with record("permission"):
    run("key:BACK", "settle", "expect:Review permission", "click:Review permission",
        "settle", "click:Deny", "settle:.7", "shot:permission-deny", "expect:Denied",
        "expect:I skipped the push. The commits are still local.", "absent:Review permission")
print("Permission dismissal, exact simulated push and denial passed.")
