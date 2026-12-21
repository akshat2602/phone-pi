"""Pair a dedicated, unpaired AVD to a fresh mock with the matching camera image."""
import hashlib
import json
from pathlib import Path
import subprocess

from device import APP, PORT, adb, nodes, record, run, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "mock")
state = Path("/tmp/opencode/pi-run") / PORT
assert not (state / "paired").exists()
raw = subprocess.check_output(["zbarimg", "-q", "--raw", state / "camera.jpg"]).strip()
qr = json.loads(raw)
assert qr["ip"] == "127.0.0.1" and qr["port"] == {"5586": 8787, "5588": 8788}[PORT] and qr["demo"] is True
number = f"{int.from_bytes(hashlib.sha256(raw).digest()[:4], 'big') % 1000000:06}"
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:Scan pairing QR", "tap:205,822", "settle:2")
labels = dict(nodes())
if f"{number[:3]} {number[3:]}" not in labels:
    raise RuntimeError("Scanner did not confirm the expected disposable QR")
l, t, r, b = labels["Pair host"]
adb("shell", "input", "tap", (l+r)//2, (t+b)//2)
# Keep the QR, camera view and confirmation code out of recordings.
run("settle:.65")
assert (state / "paired").is_file()
with record("pair"):
    run("settle:.45", "shot:pair-paired", "expect:Dashboard dark mode", "absent:Connection lost",
        "click:Dashboard dark mode", "settle", "click:Dashboard dark mode, .+", "settle",
        "expect:Connected", "shot:pair-host-details")
print("Matched the QR confirmation, paired, opened Sessions and verified connected host details.")
