"""Drive only the Pi Remote test AVDs. Requires the isolated Android SDK on PATH."""
import io
from contextlib import contextmanager
import os
from pathlib import Path
import re
import subprocess as sp
import sys
import time
from xml.etree import ElementTree

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
PORT = os.environ.get("PI_AVD", "5586")
AVD = {"5586": "PiRemoteTest", "5588": "PiRemote37"}[PORT]
OUT = Path(os.environ.get("PI_EVIDENCE", f"/tmp/opencode/pi-run/evidence/{PORT}"))
OUT.mkdir(parents=True, exist_ok=True)
APP = "dev.piremote"


def adb(*args):
    return sp.check_output(["adb", "-P", "5043", "-s", f"emulator-{PORT}", *map(str, args)], timeout=45)


def verify():
    actual = adb("emu", "avd", "name").decode().splitlines()[0].strip()
    if actual != AVD or adb("shell", "getprop", "ro.kernel.qemu").strip() != b"1":
        raise RuntimeError(f"Expected {AVD}, got {actual}")
    if adb("shell", "getprop", "sys.boot_completed").strip() != b"1":
        raise RuntimeError("AVD not booted")


def nodes():
    raw = adb("exec-out", "uiautomator", "dump", "/dev/tty")
    if b"</hierarchy>" not in raw:
        raise RuntimeError(raw.decode())
    root = ElementTree.fromstring(raw[raw.index(b"<?xml"):raw.index(b"</hierarchy>")+12])
    result = []
    for node in root.iter("node"):
        label = node.get("text") or node.get("content-desc")
        if label or node.get("class") == "android.widget.EditText":
            result.append((label or "EditText", list(map(int, re.findall(r"-?\d+", node.get("bounds"))))))
    return result


def shot(name):
    screen = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p")))
    screen.save(OUT / f"{name}-raw.png")
    screen.resize((screen.width//2, screen.height//2), Image.Resampling.LANCZOS).save(OUT / f"{name}.png")


def clear_mock_draft():
    """Reset the disposable Dashboard composer between independent interactions."""
    from scene import fixture_pid, verify_fixture
    verify()
    verify_fixture(fixture_pid(), "mock")
    labels = dict(nodes())
    if "Dashboard dark mode" not in labels or "Message Pi" not in labels:
        raise AssertionError("Expected the sample Dashboard chat")
    if "EditText" not in labels:
        run("click:Message Pi", "settle")
        adb("shell", "input", "keycombination", "-t", 120, "KEYCODE_CTRL_LEFT", "KEYCODE_A")
        run("settle:.3", "key:DEL", "settle", "key:BACK", "settle", "expect:EditText")


@contextmanager
def record(name):
    verify()
    assert re.fullmatch("[a-z0-9-]+", name)
    path = f"/sdcard/{name}.mp4"
    # exec preserves the PID; never signal a recording started elsewhere.
    with sp.Popen(["adb", "-P", "5043", "-s", f"emulator-{PORT}", "shell",
                   f"echo $$; exec screenrecord --bit-rate 4000000 {path}"], stdout=sp.PIPE) as proc:
        pid = int(proc.stdout.readline())
        try:
            yield
        finally:
            if proc.poll() is None and str(pid).encode() in adb("shell", "pidof", "screenrecord").split():
                adb("shell", "kill", "-2", pid)
            proc.wait(timeout=15)
            adb("pull", path, OUT / f"{name}.mp4")
            adb("shell", "rm", path)


def run(*actions):
    verify()
    for action in actions:
        op, _, arg = action.partition(":")
        if op == "install":
            adb("install", "-r", ROOT / "android/app/build/outputs/apk/debug/app-debug.apk")
        elif op == "start":
            adb("shell", "am", "start", "-W", APP+"/.MainActivity")
        elif op == "setup":
            adb("shell", "wm", "density", 320)
            adb("shell", "wm", "size", "824x1768")
            adb("shell", "settings", "put", "system", "screen_off_timeout", 1800000)
            adb("shell", "input", "keyevent", "WAKEUP")
            adb("shell", "wm", "dismiss-keyguard")
            port = "8787" if PORT == "5586" else "8788"
            adb("reverse", "tcp:" + port, "tcp:" + (arg or port))
        elif op == "ls":
            print(nodes())
        elif op == "shot":
            shot(arg)
        elif op == "key":
            adb("shell", "input", "keyevent", arg)
        elif op == "text":
            if not re.fullmatch(r"[\w @/.,-]+", arg):
                raise ValueError("Unsupported shell input")
            adb("shell", "input", "text", arg.replace(" ", "%s"))
        elif op in ("tap", "swipe"):
            coords = [int(v) for v in arg.split(",")]
            adb("shell", "input", op, *[2*v for v in coords[:4]], *coords[4:])
        elif op == "settle":
            time.sleep(float(arg or ".45"))
        elif op in ("click", "expect", "absent"):
            visible = nodes()
            matches = [bounds for label, bounds in visible if re.fullmatch(arg, label, re.DOTALL)]
            if bool(matches) == (op == "absent"):
                raise AssertionError((action, visible))
            if op == "click":
                l, t, r, b = matches[0]
                adb("shell", "input", "tap", (l+r)//2, (t+b)//2)
        else:
            raise ValueError(action)


if __name__ == "__main__":
    run(*sys.argv[1:])
