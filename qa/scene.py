"""Switch a verified QA emulator's loopback fixture, preserving TLS and pairing."""
import os
from pathlib import Path
import select
import signal
import sys

from device import PORT, ROOT, verify

MODES = {"rpc", "mock", "tree", "approval"}


def fixture_pid():
    if PORT not in {"5586", "5588"}:
        raise RuntimeError(f"Unsupported QA emulator port: {PORT}")
    pid = int(Path(f"/tmp/opencode/pi-run/{PORT}/pid").read_text())
    if pid <= 1:
        raise RuntimeError(f"Invalid fixture PID for {PORT}: {pid}")
    return pid


def verify_fixture(pid, mode):
    if mode not in MODES:
        raise RuntimeError(f"Unsupported fixture mode: {mode}")
    cmd = Path(f"/proc/{pid}/cmdline").read_bytes().split(b"\0")
    if Path(os.fsdecode(cmd[0])).name != "node" or cmd[1:] != [b"qa/server.mjs", PORT.encode(), mode.encode(), b""]:
        raise RuntimeError(f"PID {pid} is not the {PORT} {mode} fixture")


if __name__ == "__main__":
    if Path.cwd() != ROOT:
        raise RuntimeError("Run from the repository root")
    verify()
    old, new = sys.argv[1:]
    if new not in MODES:
        raise RuntimeError(f"Unsupported fixture mode: {new}")
    pid = fixture_pid()
    with os.fdopen(os.pidfd_open(pid), "rb", buffering=0) as handle:
        verify_fixture(pid, old)
        signal.pidfd_send_signal(handle.fileno(), signal.SIGTERM)
        if not select.select([handle], [], [], 15)[0]:
            raise RuntimeError("Previous companion did not exit")
    os.environ["PATH"] = f"{ROOT}/companion/node_modules/.bin:{os.environ['PATH']}"
    os.execvp("node", ["node", "qa/server.mjs", PORT, new])
