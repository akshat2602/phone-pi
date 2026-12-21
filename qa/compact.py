"""On paired 5588: source /tmp/opencode/pi-android/env; PI_AVD=5588 python3 -B qa/compact.py."""
import os
from pathlib import Path

if os.environ.get("PI_AVD") != "5588":
    raise SystemExit("Set PI_AVD=5588; this test never runs on another device.")
os.umask(0o077)
os.environ.setdefault("PI_EVIDENCE", "/tmp/opencode/pi-run/evidence/5588/compact")

from device import OUT, adb, nodes, run, verify


def shell(*args):
    return adb("shell", *args).decode().strip()


def setting(namespace, key, value):
    if value == "null":
        shell("settings", "delete", namespace, key)
    else:
        shell("settings", "put", namespace, key, value)


def touch_draft():
    # Positions of h, i, Enter, y, o on the AOSP LatinIME at this viewport.
    run("tap:216,533", "tap:270,477", "settle:.4", "expect:hi",
        "tap:332,641", "tap:198,477", "tap:306,477", "settle:.5", r"expect:hi\nyo")


def main():
    pid = int(Path("/tmp/opencode/pi-run/5588/pid").read_text())
    process = Path(f"/proc/{pid}/cmdline").read_bytes().split(b"\0")
    if process[1:4] != [b"qa/server.mjs", b"5588", b"rpc"]:
        raise SystemExit("Start the offline RPC demo with node qa/server.mjs 5588 rpc.")
    verify()
    size = shell("wm", "size").splitlines()[-1]
    density = shell("wm", "density").splitlines()[-1]
    assert density.endswith(": 320"), density
    profile = [("system", "font_scale", "1.6"), ("secure", "show_ime_with_hard_keyboard", "1")]
    original = [(n, k, shell("settings", "get", n, k)) for n, k, _ in profile]

    try:
        shell("wm", "size", "720x1440")
        for entry in profile:
            setting(*entry)
        run("start", "settle:.8")
        if any(label == "Session tree" for label, _ in nodes()):
            run("click:Sessions", "settle:.5")
        run("expect:Search sessions", "absent:Connection lost")
        left, top, right, bottom = max((b for label, b in nodes() if label == "New session"), key=lambda b: b[1])
        shell("input", "tap", (left + right) // 2, (top + bottom) // 2)
        run("settle:.45", "click:orbit-web", "settle:1.5", "expect:Fixture", "expect:Command",
            "shot:inline-command")
        assert any(b[3] - b[1] >= 96 for name, b in nodes() if name == "Suggest a task"), "Clipped suggestion"

        touch_draft()
        run("click:Expand composer", "settle:.8", "expect:Draft", r"expect:hi\nyo",
            "expect:Command", "shot:expanded-composing", "click:Send message", "settle:2.4",
            "shot:expanded-sent", r"expect:hi\nyo", "expect:Message Pi…",
            r"expect:The connection is working\..*another session\. *")

        run("click:Message Pi", "settle:1.1")
        touch_draft()
        run("shot:inline-composing", "click:Send message", "settle:2.4", "shot:inline-sent",
            "expect:Message Pi…", r"expect:The connection is working\..*another session\. *",
            "click:Sessions", "settle:.6", "expect:Search sessions")
    finally:
        shell("wm", "size", size.split(": ", 1)[1] if size.startswith("Override ") else "reset")
        for entry in original:
            setting(*entry)
    print(f"Compact touch regression passed. Review Command label in screenshots: {OUT}")


if __name__ == "__main__":
    main()
