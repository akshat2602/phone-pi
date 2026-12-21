"""Start a fresh PI_QA_DROP_ACK=1 node qa/server.mjs 5586 rpc for each run.
Leave PI_QA_EDIT_PENDING unset, use 1 to append, rewrite to replace, or prepend to paste at the start.
"""
import json
import os
import sqlite3
import time
from pathlib import Path

from device import APP, OUT, PORT, adb, nodes, run, verify

assert PORT == "5586"
verify()
state = Path("/tmp/opencode/pi-run/5586")
process = Path("/proc", (state / "pid").read_text())
assert (process / "cmdline").read_bytes().endswith(b"5586\0rpc\0")
assert b"PI_QA_DROP_ACK=1" in (process / "environ").read_bytes().split(b"\0")
marker = state / "dropped-ack"
marker.unlink(missing_ok=True)
text = f"Check recovery {time.time_ns()}"
prefix = text + " "
suffix = "Second draft"
edit = os.environ.get("PI_QA_EDIT_PENDING", "")
remaining = {"": "", "1": suffix, "rewrite": prefix + suffix, "prepend": prefix + prefix}[edit]
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:Search sessions", "tap:205,822", "settle", "click:orbit-web",
    "settle:1.5", "expect:Fixture", "click:Message Pi", "settle", "text:" + prefix,
    "key:BACK", "settle", "shot:recovery-before")
button = next(b for label, b in nodes() if label == "Send message")
try:
    # Preserve the existing connection but prevent any new one until process death.
    adb("reverse", "--remove", "tcp:8787")
    l, t, r, b = button
    adb("shell", "input", "tap", (l+r)//2, (t+b)//2)
    run("settle:1.6", "shot:recovery-dropped", "expect:Connection lost")
    assert marker.exists(), "No dropped acknowledgment"
    if edit:
        run("click:Message Pi", "settle")
        if edit in {"rewrite", "prepend"}:
            def ctrl(key):
                adb("shell", "input", "keycombination", "-t", 120, "KEYCODE_CTRL_LEFT", "KEYCODE_" + key)
                time.sleep(.3)
            ctrl("A")
            if edit == "rewrite":
                run("key:DEL", "expect:Draft a message…", "text:" + prefix + suffix)
            else:
                ctrl("C")
                # Left collapses the selection; Ctrl+Home can leave it selected on AOSP.
                run("key:DPAD_LEFT", "key:MOVE_HOME", "settle:.3")
                ctrl("V")
        else:
            # Compose's End stops before the trailing space on a wrapped line.
            run("key:MOVE_END", "key:DPAD_RIGHT", "text:" + suffix)
        run("key:BACK", "settle", "expect:" + (remaining if edit == "prepend" else prefix + suffix), "shot:recovery-edit")
    pid = adb("shell", "pidof", APP).strip()
    run("key:HOME", "settle:1")
    adb("shell", "am", "kill", APP)
finally:
    adb("reverse", "tcp:8787", "tcp:8787")
run("start", "settle:1.8", "shot:recovery-after")
assert pid != adb("shell", "pidof", APP).strip()
with sqlite3.connect(f"file:{next(state.glob('demo/*/requests.sqlite'))}?mode=ro", uri=True) as db:
    result, = db.execute("SELECT result FROM requests WHERE id=?", (marker.read_text(),)).fetchone()
ack = json.loads(result)
assert ack["status"] == "ok" and ack["result"]["disposition"] == "started", ack
session = ack["result"]["id"]
history = next(state.glob(f"demo/*/sessions/*{session}.jsonl"))
records = [json.loads(line).get("message", {}) for line in history.read_text().splitlines()]
assert sum(m.get("role") == "user" and text in str(m["content"]) for m in records) == 1
labels = [name for name, _ in nodes()]
if "Search sessions" in labels:
    run("click:" + text, "settle")
    labels = [name for name, _ in nodes()]
# The first prompt also supplies the title in the app bar.
expected = remaining or "Message Pi…"
assert labels.count("Message actions") == 1 and text in labels and expected in labels, labels
assert any("streaming through Pi RPC" in line for line in labels)
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:Search sessions", "click:" + text, "settle",
    "shot:recovery-reopened", "expect:" + text, "expect:" + expected)
print(f"One prompt, recovered after process death and force-stop, remaining draft: {remaining!r}. Evidence: {OUT}")
