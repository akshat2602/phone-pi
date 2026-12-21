"""Fresh approval fixture, local picker image. Exercise real Pi queue recovery after child exit."""
import os
from pathlib import Path
import signal
import time

from device import APP, adb, run, verify
from scene import fixture_pid, verify_fixture

verify()
parent = fixture_pid()
verify_fixture(parent, "approval")
title = f"Hold for queue test {time.time_ns()}"
draft = "Please check this image"
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:No sessions yet", "click:New session", "settle",
    "click:orbit-web", "settle:1.5", "expect:Fixture", "click:Message Pi", "settle",
    "text:" + title, "key:BACK", "settle", "click:Send message", "settle:1",
    "expect:Waiting for a follow-up", "click:Message Pi", "settle", "text:" + draft,
    "click:Image", "settle:1", "click:Photo taken.*", "settle", "click:Add .1.", "settle",
    "click:Attach 1 image", "settle:1", "click:Queue", "click:Send message", "settle",
    "expect:Queued follow-up · Image attached", "shot:queue-before-exit")

children = Path(f"/proc/{parent}/task/{parent}/children")
pid, = children.read_text().split()
with os.fdopen(os.pidfd_open(int(pid)), "rb", buffering=0) as handle:
    verify_fixture(parent, "approval")
    cwd = Path(f"/proc/{pid}/cwd").resolve()
    # Pi sets process.title, overwriting its original command line.
    env = Path(f"/proc/{pid}/environ").read_bytes().split(b"\0")
    if (children.read_text().split() != [pid] or cwd != Path(f"/proc/{parent}/cwd").resolve()
            or not cwd.match("/tmp/opencode/pi-approval-*/orbit-web")
            or b"PI_REMOTE_OWNER=phone" not in env or f"PI_REMOTE_EXPECT_CWD={cwd}".encode() not in env
            or f"PI_CODING_AGENT_DIR={cwd.parent}/agent".encode() not in env):
        raise RuntimeError("Expected the disposable approval RPC child")
    signal.pidfd_send_signal(handle.fileno(), signal.SIGKILL)
run("settle:1", "expect:Search sessions", "click:" + title, "settle:1.5",
    "expect:Delivery uncertain .*Image attached", "expect:" + draft, "shot:queue-interrupted",
    "click:Recall and edit message", "settle:.8", "expect:" + draft, "expect:Remove image 1",
    "absent:Delivery uncertain.*", "shot:queue-recalled")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "click:" + title, "settle:.8", "expect:" + draft,
    "expect:Remove image 1", "absent:Delivery uncertain.*", "shot:queue-reopened")
print("RPC child exit, uncertain delivery, manual recall and encrypted image draft restoration passed.")
