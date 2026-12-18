# Work tracker

## Work in progress

### Android design reset — Pi (R1–R11)

- [ ] Review rollout (R1): deliver verified language samples locally; confirm existing votes and notes are intact.
- [ ] Interaction QA (R1–R2): verify combined light/dark interactions, type and narrow reflow.
- [ ] Decision QA (R1): verify approval scope, stale decision rejection and original ballot compatibility.
- [ ] Ownership regression (R3, R5): keep retained control visible and releasable after failed navigation.
- [ ] Context regression (R4, R10): identify a changed Pi session or branch on reconnect.
- [ ] Draft regression (R2, R10): preserve pending same-view attachments after Back without resending.
- [ ] Reply regression (R2, R10): distinguish cached and ended output from active generation.
- [ ] Contrast regression (R1, R8): verify the light Forget PC action at 4.5:1 or higher.
- [ ] Redesign regression (R1–R2): keep Stop, Steer, Queue and transcript visible under IME pressure; verify after approved UI changes.
- [ ] Pi (R1): obtain language approval before proposing product screens.
- [ ] Verify real-provider replies and live say separately (Pi, R2).

### M6 release (R1–R11) — open

Base `b15ab9b`. Includes the owner-requested QR pairing and systemd changes, not R12. M6 has not passed.

- [ ] Finish local release checks before requesting approval for the [final physical trial](docs/release-checks.md#physical-trial-gate). No interim demo.
- [ ] Extend the sensitive-data history scan beyond `e9ab129` before any publication.
- [ ] Get separate approval before publishing RC 6, which is local only.
- [ ] Confirm the first release's setup requirements with the owner: can first-release users be asked to install Tailscale and adjust its access rules, or must pairing work without those steps from day one? The [README](README.md#scope-decisions) assumes Tailscale first; earlier notes require setup-free pairing and a restricted-network test before general release. Leave both in place pending confirmation.
- [ ] Get approval for physical device access and any network changes or PC restart needed for the trial.
- [ ] Pair by QR on the phone; verify access, second-pair rejection, revocation and replacement.
- [ ] Verify handoff during output.
- [ ] Check live `say` replies and child navigation. The RC 5 spot check did not cover these.
- [ ] Test direct and relayed connections separately across different networks; verify recovery without duplicate prompts or automatic takeover.
- [ ] Check backup and log privacy, and verify saved history after restarting the PC.
- [ ] Complete the M6 review against R1–R11 and deliver the build, instructions, evidence and limitations to the owner.

### After the initial release — not started

- [ ] Implement the [R12 self-hosted relay](README.md#future-requirement).
- [ ] Verify R12 with Tailscale disabled, including end-to-end encryption and metadata-only retention.

### Unscheduled — not started

- [ ] Future work (R1, owner deferred): verify physical-device accessibility and TalkBack navigation, including handoff during output. Keep automated accessibility checks active.

- [ ] Verify durable session identity and extension ownership before grouping saved history (R3–R5).

## Verification

- [ ] Pi (R1–R2): check the assembled paper and slate samples, dismissal, type, streaming and diff outcomes.
- [ ] Review QA (R1): verify the local review route, versioned decisions, conflict handling and unchanged ballot data.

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
- [x] Pi and scouts (R1–R2): reviewed OpenCode follow-scroll behavior, documented provider settings and delayed-output harness gaps. ChatGPT guest mode showed partial then complete text. Nine sanitized captures passed standalone gallery checks. Both navigation modes used a simulated inset and Back key, not physical gestures.
- [x] Pi and ballot QA (R1): Chromium verified corrected heading sizes, retention and editing at 360 and 1440 px. First eight choices: compact sans, cool slate, crisp corners, 16 px text, warm paper, 20 px headings; no first-set accent. Replacement pairs pass AA. Keep adding independent comparisons without waiting on votes.
- [x] Pi and fixture QA (R2): reviewed synthetic stream pause capture; Chromium tests confirmed nine shared updates, equal finals, reduced-motion underline and no vote from Start. This is not a Remote Pi runtime result.
- [x] Ballot agents (R1): live 39-comparison review at 360 and 1440 px verified editable notes, three options through #28 and five from #29, plus None. All 28 earlier picks matched. Isolated Chromium verified 178 choices, note changes and compatibility. Major design decisions only; infer secondary details. No fixed vote count or screen approval.
- [x] Stream agents (R2): TestServiceHandoff passed. One-off TestAndroidStream passed in 4.04 s with a synthetic provider, loopback-only test build and mTLS. Compose showed a partial reply before and after reconnect, then final output without duplicate send. ProtocolRenderTest passed 2/2 per navigation mode with a simulated cutout; active say input hidden, completed result visible.
- [x] Reference agents (R1–R2): 26 sanitized ChatGPT guest stills captured waiting, partial text, scroll-away, return to latest, interruption and Back swipe. This establishes visible behavior only.
- [x] Reference agents (R1–R6, R9–R10): reviewed OpenCode scroll, interruption and follow-up captures. Checked [research](docs/agent-interface-research.md) against both Android studies, synthetic harnesses and primary sources. Qualified nested approvals, scroll thresholds, temporary chats and stale navigation. Design contract links and Markdown checks passed.
- [x] Board agents (R1–R2): eight isolated Chromium suites passed on the 46-comparison checkpoint. Checked 220 choices, previous mappings, stale saves, dropped responses, keyboard focus at 200% text and reduced motion. Previews did not cast votes.
- [x] Pi and live QA (R1): read-only rollout checks at 360 and 1440 px restored all 38 votes and five notes with unchanged checksums. Verified sheet replay, five conversation layouts in both themes and eight guest frames. Refresh older tabs before voting.
- [x] Pi and release editor (R1): deferred physical accessibility and TalkBack verification to future work. Checked all 11 release rows and retained unrelated physical trial checks.
- [x] Language and interaction audits (R1–R2): mapped 46 responses and five notes. Five of six rejected sets have replacements; infer compact menu spacing without shrinking touch targets. Local Chromium verified both chosen typefaces and 246 text samples at ≥4.5:1. Avoid muted text on fills; Android font packaging is separate.
- [x] Language editor and reviewer (R1–R2): independently checked [design-language draft](docs/android-design-language.md) against all comparisons, five replacements, selected icon behavior, font inventory and contrast. Marked inferred adaptations. No screen approval.
- [x] Workflow auditors (R1–R11): [preservation checklist and ranked findings](docs/android-workflow-audit.md) checked against source, 20 race-enabled service repetitions per ownership case, isolated Kotlin state assertions and Android 15 instrumentation with synthetic content. The keyboard-open test reproduced zero visible bounds for the transcript and busy actions with model and extension rows at 320 × 640 dp and 200% text. Findings remain open above.
- [x] Structure agents (R1–R7, R10): checked the [proposed task hierarchy](docs/android-workflow-audit.md#proposed-task-hierarchy) against the workflow inventory and ownership rules. Search return behavior is a proposal; no screen approval or implementation.
