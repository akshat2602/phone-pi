"""State-changing tests on the disposable 5586 mock workspace, after visual capture."""
from pathlib import Path
from device import APP, PORT, adb, clear_mock_draft, record, run, verify

assert PORT == "5586"
verify()
pid = Path("/tmp/opencode/pi-run/5586/pid").read_text()
assert Path("/proc", pid, "cmdline").read_bytes().endswith(b"5586\0mock\0")


def start():
    adb("shell", "am", "force-stop", APP)
    run("start", "settle:1.2", "expect:Dashboard dark mode")


def chat():
    start()
    run("click:Dashboard dark mode", "settle")
    clear_mock_draft()


start()
with record("sessions"):
    run("tap:368,396", "settle", "shot:sessions-row-menu", "key:BACK", "settle",
        "swipe:115,398,250,398,255", "settle", "shot:sessions-pinned", "click:Undo",
        "settle:2.3", "tap:142,523", "settle", "shot:sessions-resumed", "expect:.*12 authentication tests passed.*")
start()
run("swipe:301,520,266,521,240", "settle", "absent:Undo",
    "swipe:301,520,153,521,240", "settle", "shot:sessions-archived", "click:Undo",
    "settle", "shot:sessions-archive-undo", "absent:Archived",
    "tap:97,164", "settle", "text:atlas", "settle", "shot:sessions-search",
    "expect:Fix token refresh", "absent:Dashboard dark mode")
adb("shell", "input", "keycombination", "-t", 120, "KEYCODE_CTRL_LEFT", "KEYCODE_A")
run("settle:.3", "text:not-a-project", "settle", "shot:sessions-search-empty",
    "expect:not-a-project", "expect:No matching sessions")
start()
run("click:Publish the Android beta", "settle", "expect:Allow this command\\?",
    "shot:permissions", "expect:This sends local commits to the shared remote.*", "key:BACK", "settle", "shot:permission-dismiss",
    "click:Review permission", "settle", "click:Allow once", "settle", "shot:permission-allow",
    "expect:Allowed once")
chat()
run("tap:117,622", "settle:0.09", "tap:117,622", "settle", "shot:live-all-tools", "expect:View patch",
    "tap:378,79", "settle", "click:Skills & commands", "settle", "tap:93,290", "settle", "tap:109,510",
    "settle", "click:Show test widget", "settle", "shot:skills-test-widget", "expect:Test status · 18 passed, 6 running")
chat()
run("tap:143,693", "settle", "shot:review-file-list", "tap:127,194", "settle",
    "tap:120,360", "settle", "click:Comment on useTheme.ts:5", "settle:1",
    "shot:review-line-comment", "expect:@src/hooks/useTheme.ts:5 *")
chat()
run("tap:182,775", "settle", "text:/", "settle", "shot:composer-slash", "text:rev", "settle",
    "click:/review", "settle", "shot:composer-template", "expect:Review the working changes.*")
chat()
run("tap:182,775", "settle", "text:/xyz-no-match", "settle", "shot:composer-slash-empty", "expect:No matches.*",
    "expect:Running tests")
chat()
with record("live-model"):
    run("click:Model and thinking", "settle", "click:High", "settle", "shot:live-model-picker",
        "click:Claude Opus 4.6", "settle", "shot:live-model-selected", "expect:Opus 4.6",
        "expect:Running tests", "click:Model and thinking", "settle", "click:Medium", "settle",
        "click:Claude Sonnet 4.6", "settle", "expect:Sonnet 4.6")
chat()
run("tap:111,774", "settle", "text:Use the system theme by default.", "settle", "click:Image",
    "settle:1", "click:Photo taken.*", "settle", "click:Add .1.", "settle", "click:Attach 1 image",
    "settle", "click:Queue", "click:Send message", "settle", "shot:composer-image-pending",
    "click:Recall and edit message", "settle", "shot:composer-image-recall", "click:Remove image 1",
    "settle", "shot:image-removed", "click:Send message", "settle", "shot:composer-queued",
    "expect:Queued follow-up", "click:Recall and edit message", "settle:.7", "shot:composer-recalled",
    "expect:Use the system theme by default.", "click:Send message", "settle", "click:Discard message",
    "settle", "shot:composer-discarded", "click:Stop run", "settle", "shot:live-stopped",
    "absent:Use the system theme by default.", "expect:Run stopped. Changes are still on the host.")
with record("context-compaction"):
    run("tap:366,694", "settle", "tap:197,821", "settle", "shot:context-compact-confirm",
        "tap:304,814", "settle", "shot:context-compact-progress", "tap:199,815", "settle:2",
        "shot:context-compact-cancel", "expect:64%", "click:Compact context", "settle",
        "click:Compact now", "settle:2.5", "shot:context-compacted", "expect:Context compacted.*")
start()
run("tap:200,821", "settle", "shot:sessions-projects-picker", "expect:studio-mac · ~/Projects/orbit-web", "click:orbit-web", "settle:.9",
    "shot:sessions-new-empty", r"expect:What should Pi work on\?")
print("Workspace, approvals, tool evidence, review feedback, completion, image recall, model and compaction passed.")
