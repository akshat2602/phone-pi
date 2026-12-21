"""Final check for the disposable mock fixture. Removes only its pairing."""
import hashlib
import io
import json
import os
from pathlib import Path
import signal
import subprocess
from PIL import Image, ImageDraw
from device import APP, OUT, PORT, ROOT, adb, nodes, run, verify
from scene import fixture_pid, verify_fixture

rescan = os.environ.get("PI_QA_RESCAN")
if rescan and rescan != "current":
    assert PORT == "5586" and rescan == "1"
verify()
state = Path("/tmp/opencode/pi-run") / PORT
assert state.resolve() == state and (state / "paired").is_file()
pid = fixture_pid()
verify_fixture(pid, "mock")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1.2", "expect:Search sessions", "absent:Connection lost", "absent:Pairing revoked")
if os.environ.get("PI_QA_REVOKE_PICKER"):
    run("click:New session", "settle", "expect:Choose a project")
else:
    run("click:Dashboard dark mode", "settle", "expect:Running tests", "click:Session tree", "settle",
        "expect:Current")
subprocess.run(["node", ROOT / "companion/server.mjs", "--unpair"], check=True,
               env={**os.environ, "PI_REMOTE_HOME": str(state)})
run("settle:1", "shot:revoked", "expect:Pairing revoked", "absent:Reconnect",
    "expect:Search sessions", "absent:Dashboard dark mode", "absent:Connecting to your workspace.*",
    "absent:Choose a project")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:Pairing revoked", "click:Host details", "settle",
    "shot:revoked-host", "expect:Revoked", "click:Forget host", "settle", "shot:forget-confirm",
    "click:Cancel", "settle", "click:Forget host", "settle", "click:Forget host", "settle:1",
    "shot:pair-entry", "expect:Scan pairing QR")
private = adb("shell", "run-as", APP, "ls", "no_backup")
assert b"pairing-v1" not in private and b"media" not in private
print("WSS revoked, persisted across app restart, host forgotten and local pairing removed.")

if rescan:
    camera = (state if rescan == "current" else state.parent) / "camera.jpg"
    raw = subprocess.check_output(["zbarimg", "-q", "--raw", camera]).strip()
    qr = json.loads(raw)
    if qr["ip"] != "127.0.0.1" or qr["port"] != {"5586":8787, "5588":8788}[PORT] or qr["demo"] is not True:
        raise RuntimeError("Expected the dedicated AVD's expired loopback QR")
    number = f"{int.from_bytes(hashlib.sha256(raw).digest()[:4], 'big') % 1000000:06}"
    for action in ("Cancel", "Pair host"):
        run("tap:205,822", "settle:2")
        labels = dict(nodes())
        code = f"{number[:3]} {number[3:]}"
        if code not in labels:
            raise RuntimeError("Scanner did not confirm the expected disposable QR")
        if action == "Cancel":
            # Capture only the settled confirmation sheet with the comparison code redacted.
            screen = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p")))
            x, y, right, bottom = labels[code]
            ImageDraw.Draw(screen).rectangle((x, y, right, bottom), fill="black")
            screen.resize((screen.width//2, screen.height//2), Image.Resampling.LANCZOS).save(OUT / "pair-confirm.png")
        l, t, r, b = labels[action]
        if action == "Cancel":
            adb("shell", "input", "tap", (l+r)//2, (t+b)//2)
        else:
            # Delay the loopback TLS handshake to exercise Back during the credential exchange.
            with os.fdopen(os.pidfd_open(pid), "rb", buffering=0) as handle:
                verify_fixture(pid, "mock")
                signal.pidfd_send_signal(handle.fileno(), signal.SIGSTOP)
                try:
                    adb("shell", "input", "tap", (l+r)//2, (t+b)//2)
                    run("settle:.6", "tap:34,78", "key:BACK", "settle", "expect:Pairing…")
                finally:
                    signal.pidfd_send_signal(handle.fileno(), signal.SIGCONT)
        run("settle:1", "expect:Scan pairing QR")
        if action == "Cancel":
            run("shot:pair-cancel")
    run("expect:This QR has expired.*", "shot:pair-rejected")
    assert not (state / "paired").exists()
    print("Rescanned the expired demo QR, canceled, retried and verified rejection.")

if rescan and PORT == "5586":
    # Successful scans above establish that this AVD originally granted camera access.
    permission = "android.permission.CAMERA"
    adb("shell", "pm", "revoke", APP, permission)
    try:
        adb("shell", "am", "force-stop", APP)
        run("start", "settle:1", "click:Scan pairing QR", "settle:.7", "click:(?i)don.t allow",
            "settle", "expect:Camera permission was denied.*", "shot:pair-camera-denied",
            "expect:Scan pairing QR")
    finally:
        adb("shell", "pm", "grant", APP, permission)
    print("Denied camera access, showed recovery guidance and restored the AVD grant.")
