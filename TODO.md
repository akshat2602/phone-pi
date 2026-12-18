# Work tracker

## Work in progress

### Android design reset — Pi (R1–R11)

- [ ] Pi (R1): continue generic design comparisons on the local board after the first four votes. No screen approval yet.
- [ ] ChatGPT study beyond welcome (Pi, R1): continuing implies acceptance of terms; ask owner first. Claude deferred.
- [ ] Verify live Remote Pi replies including say separately (Pi, R2).

### M6 release (R1–R11) — open

Base `b15ab9b`. Includes the owner-requested QR pairing and systemd changes, not R12. M6 has not passed.

- [ ] Finish local release checks before requesting approval for the [final physical trial](docs/release-checks.md#physical-trial-gate). No interim demo.
- [ ] Extend the sensitive-data history scan beyond `e9ab129` before any publication.
- [ ] Get separate approval before publishing RC 6, which is local only.
- [ ] Confirm the first release's setup requirements with the owner: can first-release users be asked to install Tailscale and adjust its access rules, or must pairing work without those steps from day one? The [README](README.md#scope-decisions) assumes Tailscale first; earlier notes require setup-free pairing and a restricted-network test before general release. Leave both in place pending confirmation.
- [ ] Get approval for physical device access and any network changes or PC restart needed for the trial.
- [ ] Pair by QR on the phone; verify access, second-pair rejection, revocation and replacement.
- [ ] Verify physical TalkBack navigation and handoff during output.
- [ ] Check live `say` replies and child navigation. The RC 5 spot check did not cover these.
- [ ] Test direct and relayed connections separately across different networks; verify recovery without duplicate prompts or automatic takeover.
- [ ] Check backup and log privacy, and verify saved history after restarting the PC.
- [ ] Complete the M6 review against R1–R11 and deliver the build, instructions, evidence and limitations to the owner.

### After the initial release — not started

- [ ] Implement the [R12 self-hosted relay](README.md#future-requirement).
- [ ] Verify R12 with Tailscale disabled, including end-to-end encryption and metadata-only retention.

### Unscheduled — not started

- [ ] Verify durable session identity and extension ownership before grouping saved history (R3–R5).

## Verification

No implemented items are awaiting verification.

## Decisions and history

- **Android reset (R1–R11):** Previous visual and screen approvals are superseded. Use the [design contract](.agents/skills/remote-pi-design/SKILL.md) and vote on generic samples first.
- **Historical fonts:** Existing bundled font notices still apply until those assets are removed.
- **Sync (R2–R4, R10):** PR #2 (`c502144`) kept protocol v1, Linux control and full snapshots. See [control and recovery](docs/design.md#control-and-recovery) for view IDs and receipts.
- **Managed children (R3–R5):** The owner limited this change to service, protocol and tests. A live child retains its launch parent's Pi ID; a fork or switch removes obsolete links. The service blocks resume and switch for known pi-subagents storage layouts but keeps history rows visible. A path alone is not proof of ownership.
- **PC-only parity exceptions (R6):** See the [owner-approved decisions](docs/parity.md#initial-release-decisions).
- **Idea, not approved scope (R2, R7, R9):** Let the agent propose phone-aware results using a versioned schema and a fixed set of native components. Keep original tool output and plain-text fallback. Treat proposals as untrusted data, not code; preserve ownership checks. Owner references: [OpenAI](https://openai.com/index/gpt-6-for-everyone/) and [OpenUI](https://www.openui.com/blog/how-chatgpt-intelligent-ui-works).

### History

The [plan](PLAN.md) records milestone decisions; the [release checks](docs/release-checks.md) record M6 evidence. For earlier candidate hashes, mockup iterations, test retries and one-time approvals, run `git show a9f87ca:TODO.md`.

## Completed

- [x] M1–M5 passed their [milestone reviews](PLAN.md#m1-review-pass-for-feasibility).
- [x] Ran local M6 builds, Go race tests, Android unit tests, lint and emulator tests. See [release evidence](docs/release-checks.md) for candidate-specific results; the final physical trial remains open.
- [x] Documented [installation, recovery and removal](docs/installation.md).

### Tracker workflow and local skills

- [x] Added granular task, ownership and verification rules to `AGENTS.md`. Checked tracker section order and reviewed the open work and decisions against the previous tracker. All 63 local Markdown links and anchors passed.
- [x] Hid the local Impeccable skill, settings and hooks. `git check-ignore` confirmed all four paths are ignored, the tracked design skill is not, and `skills-lock.json` is unchanged.
- [x] Reviewed the staged diff and ran `git diff --cached --check` with no errors.
- [x] Pi (R1–R11): retired prior visual approvals. Verified all 11 release rows remain, R2 requires partial replies before completion, and parity notes resolve. Git diff check passed.
- [x] Pi (R1, R2): checked all three publisher download pages and Play listings against the Android 15 AVD configuration (Play disabled). Reviewed official stills and served the first generic reading comparison locally (HTTP 200).
- [x] Pi and scouts (R1–R2): checked bridge text_delta, Protocol.kt delta append and say filtering, Screens.kt IME insets and OpenAI’s [illustrated mobile demo](https://learn.chatgpt.com/docs/mobile#remote-demo) (iPhone, not an Android capture).
- [x] Pi (R1–R2): OpenCode 0.9.11 GitHub digest and APK signature verified. On Android 15, observed a partial then final synthetic reply with a simulated punch-hole, gesture and three-button navigation. Both Back actions dismissed the keyboard. Removed tunnel and stopped emulator.
- [x] Pi (R1): Chromium verified local ballot selection, edits, rejection, persistence on reload, summary and 360 px layout on a separate test port. Local board and votes stay outside Git.
- [x] Pi (R1): ChatGPT 1.2026.342 base and three installed splits matched OpenAI’s published signing fingerprint. Verified welcome screen with punch-hole and both navigation modes, stopped emulator and checked the comparison loads in Chromium.
