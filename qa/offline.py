"""Drop the AVD mapping, edit offline, retry, and reconnect to the same WSS host."""
import os
import signal
from device import APP, PORT, adb, nodes, record, run, verify
from scene import fixture_pid, verify_fixture

assert PORT == "5586"
verify()
pid = fixture_pid()
verify_fixture(pid, "mock")
adb("shell", "am", "force-stop", APP)
draft = "Run the full test suite."
run("start", "settle:1", "click:Dashboard dark mode", "settle", "click:Message Pi",
    "settle", "text:" + draft, "key:BACK", "settle", "key:HOME", "settle:.8")
with record("offline-retry"):
    try:
        adb("reverse", "--remove", "tcp:8787")
        run("start", "settle:1.6", "expect:Connection lost", "shot:offline", "tap:148,76",
            "settle", "shot:offline-host-details", "expect:Forget host", "absent:Display & feedback",
            "click:Reconnect", "settle:.6",
            "expect:Connection lost", "click:Message Pi", "settle")
        adb("shell", "input", "keyevent", "MOVE_END")
        draft += " Keep this draft."
        run("text: Keep this draft.", "settle", "shot:offline-draft", "expect:" + draft, "key:BACK",
            "settle", "click:Session options", "settle", "click:Context & usage", "settle",
            "expect:64%", "click:Compact context", "settle", "shot:context-offline-guard",
            "key:BACK", "settle", "expect:3 files changed", "expect:64%")
        with os.fdopen(os.pidfd_open(pid), "rb", buffering=0) as handle:
            verify_fixture(pid, "mock")
            signal.pidfd_send_signal(handle.fileno(), signal.SIGUSR2)
            # Hold only the disposable server so the real TLS handshake stays in progress.
            signal.pidfd_send_signal(handle.fileno(), signal.SIGSTOP)
            try:
                adb("reverse", "tcp:8787", "tcp:8787")
                if any(label == "Reconnect" for label, _ in nodes()):
                    run("click:Reconnect")
                run("settle:.35", "shot:offline-reconnecting", "expect:Checking…")
            finally:
                signal.pidfd_send_signal(handle.fileno(), signal.SIGCONT)
    finally:
        adb("reverse", "tcp:8787", "tcp:8787")
    run("settle:.65", "shot:offline-reconnected", "expect:" + draft, "expect:All 24 tests passed while you were away.*",
        "absent:Connection lost", "click:Sessions", "settle", "click:Dashboard dark mode",
        "settle", "expect:" + draft)
print("Offline edit, failed and successful retry, return to chat with draft intact passed.")
