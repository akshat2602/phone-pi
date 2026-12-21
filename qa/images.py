"""On paired 5588: source /tmp/opencode/pi-android/env; PI_AVD=5588 python3 -B qa/images.py."""
import base64
import hashlib
import io
import json
import os
from pathlib import Path
import re
import sqlite3
import time

from PIL import Image, ImageChops, ImageStat

if os.environ.get("PI_AVD") != "5588":
    raise SystemExit("Set PI_AVD=5588; this test never runs on another device.")
os.umask(0o077)
tag = str(time.time_ns())[-8:]
os.environ.setdefault("PI_EVIDENCE", f"/tmp/opencode/pi-run/evidence/5588/images-{tag}")

from device import OUT, adb, nodes, run, verify

FIXTURE = Path("/tmp/opencode/pi-run/5588")
SOURCES = [Path(f"/tmp/opencode/refs/orbit-{i}.png") for i in (0, 1)]


def tap(bounds):
    left, top, right, bottom = bounds
    adb("shell", "input", "tap", (left + right) // 2, (top + bottom) // 2)


def picker():
    run("click:Add context", "settle:.45", "click:Screenshots", "settle:.75")
    photos = sorted((b for label, b in nodes() if label.startswith("Photo taken on ")), key=lambda b: b[0])
    assert len(photos) == 2, "Expected just the two Orbit photos in this AVD's picker"
    return photos


def sent_file(prompt):
    found = []
    for path in (FIXTURE / "demo").glob("*/sessions/*.jsonl"):
        for line in path.read_text().splitlines():
            message = json.loads(line).get("message", {})
            parts = message.get("content")
            if message.get("role") == "user" and isinstance(parts, list) and any(p.get("text") == prompt for p in parts):
                found.append((path.parent.parent, parts))
    (project, parts), = found
    photo, = (part["data"] for part in parts if part.get("type") == "image")
    with sqlite3.connect(f"file:{project / 'workspace.sqlite'}?mode=ro", uri=True) as db:
        (image_id,) = db.execute("SELECT id FROM uploads WHERE digest=?",
                                 (hashlib.sha256(photo.encode()).hexdigest(),)).fetchone()
    assert re.fullmatch(r"[a-f0-9-]{36}", image_id), image_id
    path = f"no_backup/media/{hashlib.sha256(image_id.encode()).hexdigest()}.jpg"
    cache = adb("exec-out", "run-as", "dev.piremote", "cat", path)
    assert cache == (project / "images" / image_id).read_bytes() == base64.b64decode(photo)
    actual = Image.open(io.BytesIO(cache)).convert("RGB")
    sources = [Image.open(source).convert("RGB") for source in SOURCES]
    assert all(all(abs(a - b) <= 1 for a, b in zip(source.size, actual.size)) for source in sources)
    matches = [sum(ImageStat.Stat(ImageChops.difference(
        source, actual.resize(source.size, Image.Resampling.LANCZOS))).mean) / 3 < 5 for source in sources]
    assert sum(matches) == 1, "The journal image must match one Orbit source after JPEG encoding"
    return path


def historical(prompt, path):
    def media(*args):
        return adb("shell", "run-as", "dev.piremote", *args)

    held = f"{path}.images-qa-hold"
    run("click:Close", "settle:.4", "click:Session options", "settle:.45",
        "click:Release session", "settle:.8", "expect:Search sessions")
    adb("shell", "am", "force-stop", "dev.piremote")
    media("test", "!", "-e", held)
    media("mv", path, held)
    try:
        media("test", "!", "-e", path)
        run("start", "settle:1.4", f"click:{prompt}", "settle:1.3",
            "expect:Image 1", "click:Image 1", "settle:1.2",
            r"absent:Preview unavailable on this device\.", "shot:preview-historical")
        media("test", "!", "-e", path)
        # Compare just the image interior, excluding animation, UI and the status bar.
        images = [Image.open(OUT / f"preview-{kind}.png").convert("RGB").crop((25, 432, 387, 777))
                  for kind in ("cached", "historical")]
        assert ImageChops.difference(*images).getbbox() is None, "Historical preview differs from the cached preview"
    finally:
        media("mv", "-n", held, path)
        media("test", "!", "-e", held)
    run("click:Close", "settle:.45", "click:Sessions", "settle:.6", "expect:Search sessions", "absent:Connection lost")


def main():
    pid = int((FIXTURE / "pid").read_text())
    if Path(f"/proc/{pid}/cmdline").read_bytes().split(b"\0") != [b"node", b"qa/server.mjs", b"5588", b"rpc", b""]:
        raise SystemExit("Run the paired 5588 RPC fixture first: node qa/server.mjs 5588 rpc")
    verify()
    assert adb("shell", "wm", "size").decode().splitlines()[-1].endswith(": 824x1768")
    assert adb("shell", "wm", "density").decode().splitlines()[-1].endswith(": 320")
    assert adb("shell", "settings", "get", "system", "font_scale").strip() == b"1.0"
    photos = "/sdcard/Pictures/PiRemoteQA"
    adb("shell", "mkdir", "-p", photos)
    for source in SOURCES:
        target = f"{photos}/{source.name}"
        adb("push", source, target)
        adb("shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file://{target}")

    run("start", "settle:.8", "expect:Search sessions", "absent:Connection lost")
    tap(max((bounds for label, bounds in nodes() if label == "New session"), key=lambda b: b[1]))
    run("settle:.5", "click:orbit-web", "settle:.8", "expect:Fixture")

    tap(picker()[0])
    run("settle:.35", "shot:picker-cancel-selection", "click:Cancel", "settle:.65",
        "absent:Attach images", "absent:Remove image 1", "shot:picker-canceled")
    for tile in picker():
        tap(tile)
    run("settle:.5", "shot:picker-multi", r"click:Add \(2\)", "settle:.7",
        "expect:Attach 2 images", "shot:two-selected", "click:Remove selected image 2", "settle:.45",
        "expect:Attach 1 image", "absent:Remove selected image 2", "shot:selection-removed",
        "click:Attach 1 image", "settle:1", "expect:Remove image 1", "absent:Remove image 2")

    tap(picker()[1])
    run("settle:.45", r"click:Add \(1\)", "settle:.65", "expect:Attach 1 image", "shot:selection-reselected",
        "click:Attach 1 image", "settle:1", "expect:Remove image 2", "shot:two-attached",
        "click:Remove image 1", "settle:.45", "expect:Remove image 1", "absent:Remove image 2")
    prompt = f"Media check {tag}"
    run("click:Message Pi", "settle:.4", f"text:{prompt}", "key:BACK", "settle:.45",
        "click:Send message", "settle:2.3", f"expect:{prompt}", "absent:Remove image 1",
        r"expect:The connection is working\..*another session\. *", "shot:sent-image",
        "click:Image 1", "settle:.75", r"absent:Preview unavailable on this device\.", "shot:preview-cached")
    historical(prompt, sent_file(prompt))
    print(f"Sent one image and recovered a matching historical preview without its local cache. Screenshots: {OUT}")


if __name__ == "__main__":
    main()
