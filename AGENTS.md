# Project rules

Read [TODO.md](TODO.md), [GOAL.md](GOAL.md), [README.md](README.md), and [PLAN.md](PLAN.md) before each change. Use the [design notes](docs/design.md) for technical decisions.

- For every design, UI or UX task, read and apply the [Remote Pi design skill](.agents/skills/remote-pi-design/SKILL.md). Include this rule in delegated work. Get owner approval for screens before UI implementation.
- Update the tracker with decisions, evidence, blockers, and the next action. Keep it current across context resets.
- Work on one approved milestone at a time. Map each product change to a requirement ID.
- Complete the [milestone review](PLAN.md#milestone-review) before the next milestone. Stop on unexplained scope changes or failed checks.
- Follow the [owner's standing approvals and exceptions](GOAL.md#permissions). Ask before other installations, license acceptance, network changes, physical device access or publication.
- Use Git for code, tests, decisions, and reviews. Keep each commit atomic. Include tests for the behavior in the same commit.
- Use short [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), such as `fix: reject stale session input`.
- Stage specific files or hunks. Check the staged diff and run `git diff --cached --check` before each commit.
- Never commit secrets, personal session data, pairing material, local machine paths, or private logs.
- Preserve unrelated user changes. Do not rewrite shared history.

## Project skills

The [Remote Pi design skill](.agents/skills/remote-pi-design/SKILL.md) is maintained in this repo. The 45 upstream skills are pinned in [`skills-lock.json`](skills-lock.json) and their installed folders are ignored. Restore the approved project-only set with `npx skills install --frozen-lockfile --agent pi`, then use `/reload` in an active Pi session. Impeccable is optional and is not part of the locked set.
