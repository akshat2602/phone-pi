"""Run on the paired test AVD: source /tmp/opencode/pi-android/env; PI_AVD=5588 python3 -B qa/rpc-smoke.py."""
import os
from pathlib import Path
import re
import time

if os.environ.get("PI_AVD") != "5588":
    raise SystemExit("Set PI_AVD=5588; this test never runs on another device.")
os.umask(0o077)
tag = str(time.time_ns())[-8:]
os.environ.setdefault("PI_EVIDENCE", f"/tmp/opencode/pi-run/evidence/5588/rpc-{tag}")

from device import adb, nodes, OUT, run, shot, verify


def shell(*args):
    return adb("shell", *args)


def tap(bounds):
    left, top, right, bottom = bounds
    shell("input", "tap", (left + right) // 2, (top + bottom) // 2)


def enter(text):
    run("click:Message Pi", "settle:.65", "expect:Command")
    shell("input", "keycombination", "-t", 120, "KEYCODE_CTRL_LEFT", "KEYCODE_A")
    time.sleep(.3)
    shell("input", "keyevent", "KEYCODE_DEL")
    if text:
        run(f"text:{text}")
    else:
        run("expect:Message Pi…")
    run("key:BACK", "settle:.45")


def send(evidence=None, stop=False):
    # The fixture completes in under two seconds; accessibility dumps would miss Stop.
    button = next(bounds for label, bounds in nodes() if label == "Send message")
    tap(button)
    time.sleep(.45)
    if stop:
        tap(button)
        time.sleep(.4)
    if evidence:
        shot(evidence)
    time.sleep(1.9)


def main():
    fixture_pid = int(Path("/tmp/opencode/pi-run/5588/pid").read_text())
    process = Path(f"/proc/{fixture_pid}/cmdline").read_bytes().split(b"\0")
    if process[1:4] != [b"qa/server.mjs", b"5588", b"rpc"]:
        raise SystemExit("Start the offline RPC demo with node qa/server.mjs 5588 rpc.")
    verify()
    alpha, beta, fork, branch = (f"Rpc {name} {tag}" for name in ("alpha", "beta", "fork", "branch"))
    fork_title = f"Fork · {alpha}"
    draft = f"Keep this draft {tag}"
    start_reply = "The connection is working."
    full_reply = f"{re.escape(start_reply)}.*another session\\. *"
    stopped = r"expect:Run stopped\. Changes are still on the host\."

    run("start", "settle:1")
    if any(label == "Session tree" for label, _ in nodes()):
        run("click:Sessions", "settle:.6")
    run("expect:Search sessions", "absent:Connection lost")
    tap(max((bounds for label, bounds in nodes() if label == "New session"), key=lambda b: b[1]))
    run("settle:.45", "click:orbit-web", "settle:.9")
    if any(label == "Search sessions" for label, _ in nodes()):
        shot("new-session-left-in-workspace")
        raise AssertionError("Creating a new RPC session did not open chat")
    run("expect:Fixture")

    enter(alpha)
    send("streaming")
    run(f"expect:{alpha}", f"expect:{full_reply}", "shot:complete")
    enter(beta)
    send("stopped", stop=True)
    run(f"expect:{beta}", "expect:Send message", stopped)
    replies = [label for label, _ in nodes() if label.startswith(start_reply)]
    assert len(replies) == 2 and re.fullmatch(full_reply, replies[0]), replies
    assert not re.fullmatch(full_reply, replies[1]), replies

    run("click:Session options", "settle:.45", "click:Release session", "settle:.65",
        r"expect:orbit-web · released", "shot:released", f"click:{alpha}", "settle:.85",
        f"expect:{beta}", stopped, "shot:resumed")

    enter(draft)
    rotation = shell("wm", "user-rotation").decode().split()
    try:
        shell("wm", "user-rotation", "lock", 1)
        run("settle:.8", f"expect:{draft}", "shot:draft-landscape")
        shell("wm", "user-rotation", "lock", 0)
        run("settle:.65", f"expect:{draft}", "key:HOME", "settle:.8")
        try:
            adb("reverse", "--remove", "tcp:8788")
            run("start", "settle:2.5", "expect:Connection lost", f"expect:{draft}", "shot:draft-offline")
        finally:
            adb("reverse", "tcp:8788", "tcp:8788")
        deadline = time.monotonic() + 35
        while True:
            labels = {label for label, _ in nodes()}
            if not labels.intersection({"Connection lost", "Reconnecting…"}) and {draft, beta} <= labels:
                break
            if time.monotonic() >= deadline:
                shot("draft-reconnect-timeout")
                raise AssertionError("Chat did not reconnect with its draft before the backoff deadline")
        shot("draft-reconnected")
    finally:
        shell("wm", "user-rotation", *rotation)

    run("click:Session tree", "settle:.6", f"expect:{alpha}", f"expect:{beta}", "expect:Current",
        "shot:tree-initial", f"click:{beta}", "settle:.5", r"expect:Send or clear your existing draft first\.",
        "shot:tree-draft-guard", "click:Fork into new session", "settle:1.1",
        f"expect:{fork_title}", f"expect:{alpha}", f"expect:{beta}", f"absent:{draft}", "shot:fork-draft")
    enter(fork)
    send()
    run(f"expect:{fork}", "shot:fork-run", "click:Sessions", "settle:.65", f"expect:{fork_title}",
        f"click:{alpha}", "settle:.6", f"expect:{draft}", f"expect:{beta}", f"absent:{fork}")
    enter("")
    run("expect:Message Pi…", f"absent:{draft}", "click:Session tree", "settle:.6", f"click:{beta}", "settle:.5",
        r"absent:Send or clear your existing draft first\.", "shot:continue-option",
        "click:Continue from here", "settle:.9", f"expect:{beta}", "expect:Message Pi", "shot:continue-draft")
    enter(branch)
    send()
    run(f"expect:{branch}", f"absent:{beta}", "click:Session tree", "settle:.65",
        f"expect:{alpha}", f"expect:{beta}", f"expect:{branch}", "expect:Current", "shot:tree-branched",
        "click:Back to conversation", "settle:.5", "click:Sessions", "settle:.5", "expect:Search sessions")
    print(f"RPC smoke passed. Screenshots: {OUT}")


if __name__ == "__main__":
    main()
