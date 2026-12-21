"""Additional V2 captures on a dedicated AVD, using a fresh mock."""
import re
import sys

import device
from scene import fixture_pid, verify_fixture


SESSION = "Dashboard dark mode"
SAMPLE = "Use the system theme by default."
FIRST_PROMPT = "Add a dark mode toggle to the dashboard and remember my preference."
THEME_PATH = "src/hooks/useTheme.ts"


def open_chat():
    device.adb("shell", "am", "force-stop", device.APP)
    device.run("start", "settle:1.2", f"click:{SESSION}", "settle")
    device.clear_mock_draft()


def library():
    device.run("click:Session options", "settle", "click:Skills & commands", "settle")


def sample_draft():
    device.run("click:Message Pi", "settle", f"text:{SAMPLE}", "settle")


def draft_still(text, name):
    device.run(f"expect:{re.escape(text)} *", f"shot:{name}")


def insert_path():
    open_chat()
    sample_draft()
    device.run("click:File", "settle", "expect:Insert path",
               f"click:{re.escape(THEME_PATH)}", "settle", "absent:Insert path")
    draft_still(f"{SAMPLE} {THEME_PATH}", "composer-path-inserted")


def steer_and_recall():
    sample_draft()
    with device.record("composer-steer-recall"):
        device.run("click:Steer", "expect:Send after the current tools finish",
                   "click:Send message", "settle:.55")
        # The mock consumes Steer after 4.2 s. Use one dump for both proof and tap bounds.
        visible = device.nodes()
        labels = dict(visible)
        if not {"Steer pending", SAMPLE, "Recall and edit message"} <= labels.keys():
            raise AssertionError(("Expected a pending Steer", visible))
        device.shot("composer-steer-pending")
        left, top, right, bottom = labels["Recall and edit message"]
        device.adb("shell", "input", "tap", (left + right) // 2, (top + bottom) // 2)
        device.run("settle", "absent:Steer pending", "expect:Send after the current tools finish")
        # The browser recalls a queued follow-up; Android recalls the Steer just captured.
        draft_still(SAMPLE, "composer-steer-recalled")


def fork(theme=""):
    open_chat()
    name = "live-fork-message"
    with device.record(f"{theme}-{name}" if theme else name):
        device.run(f"expect:{re.escape(FIRST_PROMPT)}", "click:Message actions", "settle",
                   "click:Fork & revise", "settle:1", f"shot:{theme + '/' if theme else ''}{name}", f"expect:Fork · {SESSION}",
                   r"expect:What should Pi work on\?", f"expect:{re.escape(FIRST_PROMPT)} *")


def main():
    device.verify()
    verify_fixture(fixture_pid(), "mock")
    theme = {"light":"Light", "dark":"Dark", "oled":"OLED"}[sys.argv[1] if sys.argv[1:] else "light"]

    open_chat()
    device.run("click:Session options", "settle", "click:Remote host", "settle",
               "click:Display & feedback", "settle", "click:" + theme, "settle",
               "key:BACK", "settle", "key:BACK", "settle")
    library()
    device.run("click:/skill:accessibility", "settle",
               r"expect:\.pi/skills/accessibility/SKILL\.md", "click:Add to prompt", "settle")
    draft_still("/skill:accessibility", "skills-skill-inserted")

    open_chat()
    library()
    with device.record("skills"):
        device.run("click:Templates", "settle", "click:/review", "settle",
                   r"expect:\.pi/prompts/review\.md", "click:Insert template", "settle")
        draft_still("Review the working changes. Flag regressions and missing tests.",
                    "skills-template-inserted")

    open_chat()
    library()
    device.run("click:Commands", "settle", "click:/model", "settle",
               "expect:Model", r"expect:Claude Sonnet 4\.6", "expect:Thinking level",
               "shot:skills-model-command")

    open_chat()
    device.run("click:(?:Review changes|3 files changed)", "settle", r"click:Header\.tsx",
               "settle", "click:Comment on deleted line 7", "settle",
               r"click:Comment on Header\.tsx:7", "settle")
    draft_still("@src/components/Header.tsx:7 (removed)", "review-removed-line-comment")

    insert_path()

    open_chat()
    sample_draft()
    device.run("click:Add context", "settle", "expect:Add to prompt",
               "expect:Files & folders", "expect:Screenshots", "expect:Skills & commands",
               "expect:Suggested prompt", "shot:composer-add-menu")

    # Only the final two tests change host state.
    open_chat()
    steer_and_recall()

    fork()

    print("Nested library, review, composer, Steer recall and message fork captures passed.")


if __name__ == "__main__":
    main()
