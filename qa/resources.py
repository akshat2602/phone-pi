"""Inspect a disposable Git worktree and Pi's real resource list. Start a fresh approval fixture."""
from device import APP, adb, run, verify
from scene import fixture_pid, verify_fixture

verify()
verify_fixture(fixture_pid(), "approval")
adb("shell", "am", "force-stop", APP)
run("start", "settle:1", "expect:No sessions yet", "click:New session", "settle", "expect:studio-mac · ~/orbit-web",
    "click:orbit-web", "settle:1.5", "expect:Fixture", "key:BACK", "settle",
    "click:1 file changed", "settle:.8", "expect:review-fixture", r"click:theme\.ts", "settle",
    "shot:rpc-review", "click:Comment on line 1", "settle", r"click:Comment on theme\.ts:1",
    "settle:.8", r"expect:@src/theme\.ts:1 *", "key:BACK", "settle",
    "click:Session options", "settle", "click:Skills & commands", "settle:.8",
    "click:/skill:verify", "settle", "expect:skills/verify/SKILL.md", "shot:rpc-skill",
    "click:Add to prompt", "settle:.8", r"expect:/skill:verify @src/theme\.ts:1 *",
    "key:BACK", "settle", "click:Session options", "settle", "click:Skills & commands",
    "settle:.8", "click:Templates", "settle", "click:/check", "settle",
    "expect:prompts/check.md", "click:Insert template", "settle:.8", "shot:rpc-template",
    r"expect:/skill:verify @src/theme\.ts:1 Check contrast before shipping\. *",
    "click:File", "settle:.8", "expect:src/theme.ts", "shot:rpc-path",
    "click:src/theme.ts", "settle", "key:BACK", "settle", "click:Session options", "settle",
    "click:New session", "settle", "expect:studio-mac · ~/orbit-web", "click:orbit-web", "settle:1.5",
    "expect:Fixture", "expect:Message Pi…", "absent:.*Check contrast.*")
print("Real Git branch and line comment, Pi skill and template insertion and project paths passed.")
