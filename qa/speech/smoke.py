"""Check Pi Remote's native dictation UI against the fixture on emulator-5586."""
from pathlib import Path
import sys
import time

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import device

PARTIAL = "In dark mode, make the chart labels brighter"
FINAL = PARTIAL + " and soften the grid lines."
MIC = "Dictate a message"


def wait_for(*labels):
    deadline = time.monotonic() + 14
    while True:
        visible = {" ".join(text.split()): bounds for text, bounds in device.nodes()}
        if all(label in visible for label in labels):
            return visible
        if "Couldn't finish dictation" in visible or time.monotonic() >= deadline:
            raise AssertionError((labels, list(visible)))


def tap(visible, label):
    l, t, r, b = visible[label]
    device.adb("shell", "input", "tap", (l + r) // 2, (t + b) // 2)


def main():
    if device.PORT != "5586":
        raise RuntimeError("This fixture smoke is only for emulator-5586")
    device.verify()
    user = device.adb("shell", "am", "get-current-user").decode().strip()
    selected = device.adb("shell", "settings", "--user", user, "get", "secure",
                          "voice_recognition_service").decode().strip()
    if selected != "dev.piremote.qa.speech/.V2RecognitionService":
        raise RuntimeError(f"Expected the QA recognizer, found {selected!r}")

    tap(wait_for(MIC), MIC)
    wait_for("Listening", PARTIAL)
    tap(wait_for("Transcript ready", FINAL, "Retry"), "Retry")
    listening = wait_for("Listening", PARTIAL, "Finish")
    tap(listening, "Finish")
    ready = wait_for("Transcript ready", FINAL, "Cancel")
    device.shot("voice-images-voice-retry")
    tap(ready, "Cancel")
    if FINAL in wait_for(MIC):
        raise AssertionError("Cancel added the fixture transcript to the draft")
    print("PASS: partial, natural final, retry, Finish, cancel without insertion")


if __name__ == "__main__":
    main()
