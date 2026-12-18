# Project rules

Read [TODO.md](TODO.md), [GOAL.md](GOAL.md), [README.md](README.md), and [PLAN.md](PLAN.md) before each change. Use the [design notes](docs/design.md) for technical decisions.

- For every design, UI or UX task, read and apply the [Remote Pi design skill](.agents/skills/remote-pi-design/SKILL.md). Include this rule in delegated work. Get owner approval for screens before UI implementation.
- Work on one approved milestone at a time. Map each product change to a requirement ID.
- Complete the [milestone review](PLAN.md#milestone-review) before the next milestone. Stop on unexplained scope changes or failed checks.
- Follow the [owner's standing approvals and exceptions](GOAL.md#permissions). Ask before other installations, license acceptance, network changes, physical device access or publication.
- Use Git for code, tests, decisions, and reviews. Keep each commit atomic. Include tests for the behavior in the same commit.
- Use short [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/), such as `fix: reject stale session input`.
- Stage specific files or hunks. Check the staged diff and run `git diff --cached --check` before each commit.
- Never commit secrets, personal session data, pairing material, local machine paths, or private logs.
- Preserve unrelated user changes. Do not rewrite shared history.

## Work tracker

Every agent, including delegated agents, follows this workflow in [TODO.md](TODO.md):

1. **Before starting each piece of work**, add or claim granular checkboxes at the top of **Work in progress**. Put one concrete action or check per checkbox. Mark who's working on it and the requirement ID if applicable. Keep unstarted, blocked and other agents' active work in this section.
2. **As you implement**, move only your implemented items to **Verification**, directly below **Work in progress**. Move the entries rather than copying them. Name the checks that must pass and keep unfinished items at the top.
3. **After verification passes**, move your verified entries to **Completed** at the very bottom. Record what you ran and the result or link to evidence. Keep failed, skipped and blocked checks out of **Completed**; record the blocker and next action.

Re-read the tracker before updating it so you don't overwrite other agents' entries. Keep decisions, evidence and next actions current across handoffs and context resets. If a delegate cannot write, the assigning agent records its granular tasks before launch and moves them as evidence arrives.

## Project skills

The [Remote Pi design skill](.agents/skills/remote-pi-design/SKILL.md) is maintained in this repo. The 45 upstream skills are pinned in [`skills-lock.json`](skills-lock.json) and their installed folders are ignored. Restore the approved project-only set with `npx skills install --frozen-lockfile --agent pi`, then use `/reload` in an active Pi session. Impeccable is optional and local: its installed skill, settings and Codex hooks are ignored, not pinned.
