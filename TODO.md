# Work tracker

## Work in progress

### Single Android implementation (R1–R11)

The owner directed a fresh integration from `94d262f`: the approved native screens should replace the previous Android design, not coexist with it. Preserve Android and Pi behavior, app features, unrelated code and test evidence. Do not rewrite history or change private review data or feedback. The integration tasks below remain in scope under this direction.

- [ ] Android cleanup owner (R1–R11): remove superseded UI code and assets after their replacements are wired to production behavior; do not leave a parallel implementation.
- [ ] Documentation cleanup owner (R1–R11): remove superseded Android design references from current docs without losing test evidence.
- [ ] Design skill cleanup owner (R1): remove superseded design references from the [Remote Pi design skill](.agents/skills/remote-pi-design/SKILL.md) while preserving workflow and review rules.
- [ ] Preview cleanup owner (R1): retire the duplicate static preview only after the approved screens are ported to the actual app.
- [ ] Regression verifier (R1–R11): demonstrate that the single Android implementation preserves app features and existing Android–Pi workflows using the checklist and local checks below.
- [ ] Font redistribution reviewer (R1, R11): verify redistribution terms and required notices for every font proposed for the APK before bundling it.

### Approved native screen integration (R1–R11)

Integration baseline: `005a4c9`. The owner approved all 14 native preview screens in chat and separately authorized integrating them into the actual Android app while preserving existing functionality. Reuse the pinned first-party Kotlin/Compose slices in [previews/oc-native/](previews/oc-native/README.md), not screenshot reconstructions. The isolated preview remains render-only, and generated outputs stay out of Git. Apply the [Remote Pi design skill](.agents/skills/remote-pi-design/SKILL.md) to each UI assignment. This work stays within open M6 and existing requirements; it does not authorize physical access, software publication or exceptions to the [standing permissions](GOAL.md#permissions). Private review data and website decisions remain untouched.

#### Production seams and parallel work

- [ ] Android integration lead (R1–R11): define typed state and callback interfaces between the approved Compose slices and the production app.
- [ ] Workflow reviewer (R1–R11): map the production seams to the [workflow preservation checklist](docs/android-workflow-audit.md) before parallel UI edits.
- [ ] Worktree coordinator (R1–R11): prepare isolated worktrees from the agreed production seams for non-overlapping lanes.

#### Theme, typography and assets

- [ ] Theme integrator (R1): apply the approved theme to the production app.
- [ ] Icon integrator (R1): apply the approved icons to production controls.
- [ ] Typography integrator (R1): apply the approved font families and weight mappings from the [Android design language](docs/android-design-language.md#current-typography-override-r1).
- [ ] Asset reviewer (R1, R11): inspect production attribution and licenses for reused code, icons and fonts before bundling.
- [ ] Packaging reviewer (R1, R11): inspect the Android APK for the intended faces and required notices; retain notices for any assets still bundled.
- [ ] Theme regression owner (R1, R8): verify the Forget PC action reaches at least 4.5:1 in the light theme.

#### Conversation shell, sessions and navigation

- [ ] Header integrator (R1, R3–R5, R10): wire the approved conversation header to real session identity, status and actions.
- [ ] Shell integrator (R1–R3): place the production transcript and composer in the approved conversation shell.
- [ ] Session integrator (R1, R3–R5, R10): wire the drawer to real live and saved sessions, including search and resume.
- [ ] Launch integrator (R2, R4): wire new sessions to real project selection and launch.
- [ ] Navigation integrator (R1, R4–R5, R10): preserve production Back and IME behavior across the conversation, panels and session navigation.
- [ ] Ownership regression owner (R3, R5): keep retained control visible and releasable after failed navigation.
- [ ] Context regression owner (R4, R10): identify a changed Pi session or branch on reconnect.

#### Composer and panels

- [ ] Model integrator (R6): wire the model panel to real model and thinking controls.
- [ ] Attachment integrator (R2): wire the attachment panel to the real picker and draft state.
- [ ] Command integrator (R6–R7): wire the commands panel to real project actions without bypassing validation.
- [ ] Composer integrator (R2–R3, R6): connect idle and busy composer actions to production state and callbacks.
- [ ] Draft regression owner (R2, R10): preserve pending same-view attachments after Back on uncertain delivery without resending.
- [ ] Layout regression owner (R1–R2): keep Stop, Steer, Queue and the transcript visible under narrow IME pressure at 200% text.

#### Transcript and conversation states

- [ ] Transcript integrator (R2): render real transcript results and streamed reply states from production events.
- [ ] Question integrator (R2–R3, R7): render real questions and preserve control, dismissal and deadline behavior.
- [ ] Read-only integrator (R3, R10): render real watch and offline states without granting input or taking control.
- [ ] Reply regression owner (R2, R10): distinguish cached and ended output from active generation.

#### Merge and verification

- [ ] Android unit test owner (R1–R11): add focused tests for the changed production state and actions.
- [ ] Compose test owner (R1–R7, R10): add regression coverage for the integrated screens and preserved workflows.
- [ ] Capture harness owner (R1–R7, R10): prepare a local harness that captures the actual Android app with synthetic content.
- [ ] Worktree coordinator (R1–R11): merge the isolated lanes in dependency order and resolve overlap against the production seams.
- [ ] Build verifier (R1, R11): run the offline Android build.
- [ ] Lint verifier (R1, R11): run Android lint offline.
- [ ] Unit test verifier (R1–R11): run Android unit tests offline.
- [ ] Emulator verifier (R1–R7, R10): run Compose instrumentation locally on the emulator.
- [ ] Live reply verifier (R2): observe partial and final replies in the actual app against a local synthetic provider.
- [ ] Reconnect verifier (R2, R10): verify live synthetic output survives reconnect without duplicate sends or automatic takeover.
- [ ] Handoff verifier (R2–R3): verify Linux–Android control handoff during a live synthetic reply.
- [ ] Visual reviewer (R1): compare actual app captures with the approved 14 preview scenes in both themes.
- [ ] Independent scope reviewer (R1–R11): compare the integration diff with `005a4c9` and check that it preserves the approved workflows without scope drift.
- [ ] Independent accessibility reviewer (R1): check labels, focus, contrast, 48 dp targets, non-color cues, clipping and system insets at narrow widths and 200% text in both navigation modes, with IME and Back.
- [ ] Git coordinator (R1–R11): verify and record atomic integration commits and a clean tracked tree without generated or private data.

### A07 feedback confirmation — remaining checks (R1–R2, R9–R10)

The local gallery fix is deployed. Keep owner data out of Git; do not infer the owner’s browser, feedback status or decision from synthetic results. Do not reload, resubmit or change the owner’s tab.

- [ ] Local diagnostics agent (R9–R10): check review server health with read-only local GETs only, without accessing raw feedback.
- [ ] Durability reviewer (R9–R10): check persistence using GET-only metadata, never raw feedback; report unknown if inconclusive.
- [ ] API investigator (R9–R10): trace save, persistence and confirmation independently on an isolated API with synthetic data only.
- [ ] Version reviewer (R1, R10): check cache and review-version handling for a single open tab using synthetic data.
- [ ] Recovery reviewer (R1, R10): test recovery from an unconfirmed save in an isolated open tab without losing or duplicating the draft.

Handoff: choose the cheaper model by assignment for all next work — Luna for routine checks/edits, Sol for code and minor interpretation, Astra only for orchestration or complex decisions.

### Android conversation — remaining check (R2)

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

No implemented items are awaiting verification.

## Decisions and history

- **Android reset (R1–R11):** Pre-reset approvals are superseded. The owner first approved the [design language](docs/android-design-language.md) only. Conversation review stayed on hold until the requested map revisions were incorporated and verified, fulfilling the owner's conditional chat go-ahead for the [revised map](docs/agent-interaction-map.md). The website response remains pending and the original votes are preserved; no additional map vote is required. The owner rejected the earlier C01–C06 proposal in chat after private loopback checks; that proposal remains rejected and no website decision changed.
- **Native screen and integration approvals (R1–R11):** The owner's chat approval of all 14 native preview screens at `005a4c9` satisfies the separate [screen gate](.agents/skills/remote-pi-design/SKILL.md#review-gate) for those screens only. The owner also authorized integrating them into the production Android app with existing functionality preserved. This lifts the production integration hold for that baseline, not for other proposals. Physical trial, publication and M6 limits still apply.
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
- [x] Specimen and QA agents (R1–R2): desktop and mobile review of both themes, real synthetic stream chunks, fixture diffs, success/failure, dismissal, validation and compact controls. Isolated Chromium retests confirmed immediate touch fill and cancellation, no highlight replay after interruption, one active announcement channel, reduced motion and no preview writes.
- [x] Review QA (R1): disposable launcher and browser checks covered 220 ballot choices, opening review without losing unsaved notes, separate decisions and edits, restart, stale tabs, failed saves and invalidation on actual changes only during voting.
- [x] Pi and live QA (R1): read-only Chromium passed at 360 and 1440 px with both themes, real synthetic partials and Stop/Replay. All 46 votes and five notes retained their checksums. The separate local language decision was approved. This does not approve any screen.
- [x] Language editor (R1): recorded approval of the visual system only, retaining proposal labels for native adaptations. Verified 37 links and 13 anchors.
- [x] Tracker editor (R1–R11): recorded the separate map approval gate. Checked active and held assignments, prior language edits and evidence by section and hash. Git diff check passed.
- [x] Baseline agent (R1–R3, R10): capture cleanup exited 0. Confirmed emulator shutdown and ADB cleanup only; screenshot coverage and accuracy remain unverified.
- [x] Event mapper (R2): checked [22 reply states](docs/agent-interaction-map.md#a--replies) against bridge events and Android filtering. Thinking and retry settings are not live events; real-provider replies and live `say` remain unverified.
- [x] Tools mapper (R2, R9): checked [10 tool interactions](docs/agent-interaction-map.md#t--tools) against target filtering, preview limits and result roles. Untrusted output is not a permission request or a verified patch.
- [x] Authority mapper (R2–R3, R6–R7): checked [12 interventions](docs/agent-interaction-map.md#i--intervention) against session control, question deadlines, command registration and PC-only exceptions.
- [x] Family mapper (R3–R5, R8–R10): checked [17 session interactions](docs/agent-interaction-map.md#s--sessions) against launch, parent identity, reserved history, pairing and reconnect behavior.
- [x] Visual director (R1–R7): checked proposed reading, activity, result and action patterns against the approved language and available signals. This is not gallery or screen approval.
- [x] Mapping editor and independent reviewer (R1–R11): reconciled 61 interaction IDs with the workflow checklist, including compaction, session controls, pairing and recovery. The [six workflow risks](docs/android-workflow-audit.md#ranked-risks-and-required-checks) remain open.
- [x] Docs and Git coordinator (R1–R11): checked all 61 IDs, 135 local links (45 heading and 47 source anchors), evidence and gaps across five documents. Both tests passed under `go test -count=1 -v ./internal/wire`. Documentation scope, privacy and whitespace checks passed.

### Interaction map — isolated checks only

- [x] Shell and targeting reviewer (R1–R10): confirmed distinct routes, titles, action hints and feedback identities for all 61 IDs, including A19 and S06.
- [x] Reply fixes and independent review (R2, R6, R10): editable examples rejected shell input and unsupported slash commands. Reconnect described a changed view without inferring a branch change.
- [x] Session fixes and independent review (R2–R5, R10): checked confirmed takeover, question alternatives and dismissal, uncertain Stop outcomes, distinct launch receipts, failures, orphan handling and direct reconnect versus Back.
- [x] Tool fixes and independent review (R2, R5, R9–R10): checked active call removal, failed edit output, launch text versus live child links and interruption without a stale tool after reconnect.
- [x] Mapping server and independent gate QA (R1–R11): synthetic recheck with the fixed server and initial HTML passed. All 61 feedback saves left approval pending. Unknown IDs were rejected; the reviewed version included stream content and timing.
- [x] Release operator (R1–R11): the release helper passed synthetic startup validation and automatic rollback tests.

### Initial merged interaction candidate — synthetic Chromium checks

- [x] Interaction QA worker (R1–R10): opened all 61 IDs. S11 hint reached failed watch and retained Release after a late update. S07 launch routes, I06–I08 handoff and T10 inert output, unknown Stop and read-only reconnect passed. S09/S10 corrections were rechecked on the frozen build below.
- [x] Interaction QA worker (R2, R10): A06 rendered eight HTTP chunks over 6.01 s including a 2.41 s gap. Stop kept partial text; switching showed no stale or duplicated words. No autoplay or preview POST. The detached request finished in the background.

### Independent gallery checks

- [x] Browser persistence QA (R1–R11): edited and restored 61/61 example notes. All 74 preview actions caused zero saves. Stale tabs, dropped replies, approval and revocation passed in the isolated review, not as owner decisions.
- [x] Visual QA (R1–R3, R5, R10): independent visual checks passed for T10, S11 and jumps between examples.

### Interaction map — frozen gallery and local rollout

- [x] Gallery team and independent QA (R1–R11): verified the merged reply, tool, intervention and session examples: 61 unique review subjects in 37 groups with 24 related transitions.
- [x] Interaction QA (R2–R3, R5): S09/S10 passed on desktop and mobile in both themes. Handoff preserved the open question; Idle kept Send disabled until resolution. Session end retained completed text. Dispatch alone added no You turn before the user message arrived.
- [x] Layout QA (R1): all 76 related IDs were legible at 200% text at 320, 340, 360 and 1440 px. Empty rows stayed hidden. All 32 jump-and-return checks passed.
- [x] Release team (R1–R11): local mapping-only rollout passed preflight and verification. All 46 votes, five notes and the prior design language decision were preserved.
- [x] Live read-only QA (R1–R11): both themes passed at 360 × 800 and 1440 × 960 with 18 guarded GETs, 16 jumps, no client errors and no writes. The first map decision was pending.
- [x] Tracker coordinator (R1–R11): checked the rollout summary against the 61 mapped IDs and confirmed the approval gate and held work remain intact.

### A07 feedback confirmation — synthetic checks and local rollout (R1–R2, R9–R10)

- [x] Browser investigator: on the exact synthetic single-tab repro, WebKitGTK 2.54.4 sent `Origin: null` under `no-referrer` and received 403. With `strict-origin`, the valid Origin passed the unchanged server guard (200).
- [x] Independent acceptance QA: replaced the hung harness check with a bounded true reload and a fresh browser process. Synthetic feedback was confirmed saved, with one POST total and map approval still pending in the fixture. Also passed 18 Chromium cases and 14 independent in-memory scenarios.
- [x] Guarded rollout operator: deployed exact release HTML `1508a08e…`; only the local gallery HTML changed. Guarded deployment and GET verification passed: live HTML used `strict-origin` and no longer showed the misleading other-tab error. The fix retains full-snapshot GET recovery without automatic resend. No owner feedback or decision was verified.
- [x] Tracker editor: recorded sanitized rollout evidence and checked the A07-only staged diff for scope, privacy and whitespace.

### Revised interaction map — verified rollout and owner go-ahead

- [x] Mapping and independent QA (R1–R11): all seven requested examples (A03, A05, A07, A10/T03, A13, A14, T08) passed after 14 corrections. Verified the deployed gallery SHA-256 `6a9112db2fdb8b40c5505e4d9bec5db93292e9c438d31541a0fa53a80344d066`, 37 groups and 61 routes.
- [x] Browser QA (R1–R2): A07 passed 12 Chromium cases including both themes and 320 × 640 at 200% text. Eight streamed bursts included a 2.41 s gap; Start held reading position with no jump, and Jump to latest stayed inside the transcript viewport. This was gallery streaming, not a real-provider Android test.
- [x] Browser and preservation QA (R1–R11): all 61 synthetic feedback saves survived reload, and the seven live links rendered in the corrected browser check. The raw anchor parser and two-line verifier failures were test errors. The fixed comparison passed five negative and positive synthetic cases; read-only GET verified all 61 original responses and seven notes exactly unchanged. No feedback contents are recorded here.
- [x] Owner gate (R1–R11): incorporation, independent verification and deployment fulfilled the conditional chat go-ahead for the revised map only. The website response is still pending; no further map vote is required. Conversation review may proceed, but no screens or native UI implementation are approved.
- [x] Tracker/Git coordinator (R1–R11): verified all 61 IDs, 85 local map links and anchors, and the two-file staged docs diff. Scope, privacy and `git diff --cached --check` passed.

### Conversation comparison — isolated and private loopback checks (R1–R3, R9–R10)

Completed for exact candidate `6e46e74d9afad3a2acc0e35bc956759f173f4a45314037219b92639229e94ba8` only. From `0815cfce`, only the C03 button's disabled state changed. This is private loopback review, not public release or owner approval of C01–C06.

- [x] Comparison assembly and visual QA (R1–R3, R10): verified the integrated C01–C06 shell, interactive proposal, synthetic stream and results, and matched current/proposed views. The pack has 12 Android 15 emulator gesture captures in both themes; the standard light view clips icons, current C06 shows neither transcript nor intervention, and simulated cutout insets have no hardware silhouette. The shell passed 96 stub configurations before integration.
- [x] Isolated C06 QA (R1–R3): all eight narrow cases passed, covering 288 and 328 px at 200% with the keyboard open. Subject review covered both themes and navigation modes, compact identity and reply status, and the empty **Steer** warning with two lines still visible.
- [x] Isolated C03 QA (R1–R2): stepped through preparation, named tool reading, waiting for the result, then separate final results. Verified mutual exclusion of the synthetic stream and tool preview: **Try live reply** disables when entering the preview and re-enables on return to results.
- [x] Isolated C02/C06 QA (R1–R2): the unchanged behavior covered by the earlier 13/13 pass includes preserving draft and stream through theme changes, holding scroll after hiding and showing the proposal, and retaining **More** focus and Escape dismissal when streaming completes.
- [x] Isolated feedback and rollout QA (R1, R9–R10): synthetic Chromium and WebKit persistence and the integrated rollout guard reran on the exact final bytes and passed. The separate screen decision had also passed 92 synthetic HTTP cases.
- [x] Loopback rollout and preservation QA (R1, R9–R10): guarded local preflight passed. After the service start, both GET-only checks passed: the helper verified the upgrade and the full canonical feedback comparison matched. The approved language and original interaction responses are unchanged; the separate conversation review decision is pending.
- [x] Live read-only browser QA (R1–R3, R9–R10): both themes passed at 360 and 1440 px across all C01–C06 views, including the C03 cue and return to results and the C06 busy controls. Browser smoke made only two allowed GETs.

### Native Compose preview — isolated review (R1–R6, R11)

- [x] Reference and fixture checks: inspected eight synthetic full-app stills at 411 dp separately from OpenCode Mobile Android 0.9.11 source tracing of the transcript, dock, drawer, model sheets and toolbar. The standalone Notebook fixture passed 2/2 after the patch and 2/2 after clean patch application; this was not a product test.
- [x] Source and Git scope: verified all 20 preview files and the [design-language update](docs/android-design-language.md), including the exact MIT notice, pinned provenance links and typography mappings. The repository changes are limited to preview source, harness and notices, the design-language update and this tracker. They contain no generated outputs, upstream assets, providers, production code or unrelated files.
- [x] Final emulator render: fresh offline `sh previews/oc-native/run.sh render` passed (62 tasks). Captured 14 scenes in both themes at 360 × 800 dp and normal text scale with gesture navigation, plus a three-button Writing spot check. The fresh-boot inset check showed clipping (72/128); after warm-up, hard failures remained enforced and status-bar/cutout insets passed 128/128. The final checks passed 29/29, including Writing with the real emulator IME and Back.
- [x] Final visual QA: verified the non-color marker for highlighted `/check` at 7.80:1 light and 5.59:1 dark. Remaining Writing frame differences were native keyboard navigation icons. All canonical captures were accepted for isolated visual review only.
- [x] Private viewer: guarded disposable install and restore passed. Browser checks passed in 30 isolated contexts at 360 and 1440 px. Separate checks verified the hashes of all 28 unedited embedded PNGs, the MIT notice and CSP. The existing private site now links from its root to `/mobile`, and its board routing was updated. Live GET-only verification matched the validated viewer bytes and confirmed all five historical responses and their pages were unchanged.

At isolated review close, no votes changed and no owner approval had yet been recorded. There was no public release or production integration, and no real-provider or physical-device verification.

### Native Compose preview — owner approvals (R1–R11)

- [x] Owner screen gate (R1): the owner explicitly approved all 14 native preview screens from `005a4c9` in chat, separate from isolated visual acceptance.
- [x] Owner integration gate (R1–R11): the owner explicitly authorized starting production Android integration of those screens in chat, with existing functionality preserved.
- [x] Tracker/Git coordinator (R1–R11): verified 14 scenes at the baseline, 28 local links including 15 anchors, 41 assigned integration items and six regressions listed once each. Only `TODO.md` changes; private review history and M6 limits remain intact.
