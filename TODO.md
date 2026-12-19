# Work tracker

## Work in progress

### Android review follow-ups (R1, R8)

- [ ] Dark-start gesture-pill contrast (R1): an earlier synthetic sample measured 1.17:1. The secure production launch requested dark system bars at first draw, frame commit and after settling; both light-appearance flags were false, but window flags are not pixel evidence. Verify the actual transient SystemUI pill contrast separately.
- [ ] Upgrade verifier (R8): supplement upgrade checks on a disposable emulator. Verify synthetic record-shaped bytes survive the upgrade and an existing Android Keystore key remains usable. This does not establish actual pairing or real PC pairing-record retention.

### Fresh rewrite release coordination (R1–R11)

The owner authorizes a verified normal push to the existing private origin and a new-UI private prerelease only. Target: `android-rc.7` / `versionCode 7`, after the push is verified. Nothing has been pushed or published for this rewrite. RC 6 remains legacy/local only and requires separate approval to publish. M6 is still open. No physical device access, network changes, service restart or general/public release without separate approval under the [standing permissions](GOAL.md#permissions).

- [ ] Privacy reviewer (R9, R11): recheck owner-only private origin and release access immediately before push and prerelease. Stop if access is broader or uncertain.
- [ ] Privacy reviewer (R9, R11): scan the staged change, final outgoing history and candidate artifacts for secrets and private data. Keep generated evidence, pairing material and private content out of Git and release assets.
- [ ] Release verifier (R8, R11): confirm intended signer and safe upgrade from the prior release; test upgrade without pairing or saved-state loss. Verify candidate signature, version, checksums and release contents.
- [ ] Linux release verifier (R8, R11): after the Android RC, follow up separately on the coordinator Linux lane: an isolated stub service-manager query failure was allowed to overwrite an existing synthetic binary/unit before daemon-reload failed. Require confirmed safe inactive/not-found status before modifying; do not touch the real manager or PC service.
- [ ] Regression-test owner (R8, R11): add a regression test proving an uncertain/failed service-manager query blocks install.sh from modifying the existing synthetic binary or unit before daemon-reload; use only an isolated stub and never the real manager or PC service.
- [ ] Release verifier (R8, R11): check Linux installation, launch, recovery and removal against the documented steps; do not restart the PC service without approval.
- [ ] Git coordinator (R1–R11): review final diff and atomic staged commits, check the index and tracked tree, and record the exact candidate after all fixes and checks.
- [ ] Release coordinator (R1–R11): only after required verification, perform and verify the normal push, create the private RC 7 prerelease, and verify the downloaded APK's checksum and signature against the tested bytes.
- [ ] Rights reviewer (R1, R11; blocked for sharing): resolve rights for 190 brand glyphs and verify redistribution terms before any shared APK, shared repository or public distribution. The same-owner private backup/RC decision does not grant these rights.

### Approved Android integration (R1–R11)

The owner separately approved all 14 native scenes at `005a4c9` under the [screen gate](.agents/skills/remote-pi-design/SKILL.md#review-gate). The integration from `1f400c3` adapts OpenCode Mobile Android Kotlin/Compose from `4336aa02e4174c05d1c0fdbc519bc9d23b1c8f4e` with Anomaly’s MIT attribution. Keep one production UI backed by real Pi state and capability checks; no fixture content or simulated progress in production. Use the [Android design language](docs/android-design-language.md), [design skill](.agents/skills/remote-pi-design/SKILL.md) and [workflow preservation checklist](docs/android-workflow-audit.md). No private site or feedback changes are in scope.

### Private owner feedback — open checks (R1–R2, R9–R10)

The local save-confirmation fix is deployed. Do not modify the private site, responses, notes, decisions or the owner’s open review. Do not reload or resubmit on the owner’s behalf. Keep private material out of Git and do not infer the owner’s browser, save status or decision from synthetic results.

- [ ] Local diagnostics agent (R9–R10): check review server health with read-only local GETs only, without accessing raw feedback.
- [ ] Durability reviewer (R9–R10): check persistence using GET-only metadata, never raw feedback; report unknown if inconclusive.
- [ ] API investigator (R9–R10): trace save, persistence and confirmation independently on an isolated API with synthetic data only.
- [ ] Version reviewer (R1, R10): check cache and review-version handling for a single open tab using synthetic data.
- [ ] Recovery reviewer (R1, R10): test recovery from an unconfirmed save in an isolated open tab without losing or duplicating the draft.

### Android conversation — remaining check (R2)

- [ ] Pi (R2): verify real-provider replies and live `say` separately. Synthetic streaming does not cover either.

### M6 release (R1–R11) — open

Base `b15ab9b`. Includes the owner-requested QR pairing and systemd changes, not R12. M6 has not passed.

- [ ] Finish local release checks before requesting approval for the [final physical trial](docs/release-checks.md#physical-trial-gate). No interim demo.
- [ ] Confirm the first release's setup requirements with the owner: can first-release users be asked to install Tailscale and adjust its access rules, or must pairing work without those steps from day one? The [README](README.md#scope-decisions) assumes Tailscale first; earlier notes require setup-free pairing and a restricted-network test before general release. Leave both in place pending confirmation.
- [ ] Get approval for physical device access and any network changes or PC restart needed for the trial.
- [ ] Verify the tested APK hash, then pair by QR on the phone; verify access, second-pair rejection, revocation during output, old-key rejection and replacement with the same PC-defined control.
- [ ] Verify handoff during output, exclusive control, stale input rejection and interruption.
- [ ] Check live `say` replies and child navigation. The RC 5 spot check confirmed a phone message and command card, not live `say` or child navigation.
- [ ] Test direct and relayed connections separately across different networks; verify recovery without duplicate prompts or automatic takeover.
- [ ] Check backup and log privacy, verify saved history after restarting the PC, and remove temporary access and test data.
- [ ] Complete the M6 review against R1–R11 and deliver the build, instructions, evidence and limitations to the owner.

### After the initial release — not started

- [ ] Implement the [R12 self-hosted relay](README.md#future-requirement).
- [ ] Verify R12 with Tailscale disabled, including end-to-end encryption and metadata-only retention.

### Unscheduled — not started

- [ ] Future work (R1, owner deferred): verify physical-device accessibility and TalkBack navigation, including handoff during output. Keep automated accessibility checks active.
- [ ] Verify durable session identity and extension ownership before grouping saved history (R3–R5).

## Verification

Earlier ordinary runs recorded 40 passes and 3 failures, then 48 passes and 6 failures, with 2 opt-in Gallery assumption skips each time. The prose-fix rerun passed 57 ordinary cases. The last pre-dialog run, `android-verify-test.q3B8KM`, passed 70 ordinary cases with 2 opt-in Gallery assumption skips. The corrected ordinary run and separate opt-in Gallery comparison are recorded under [Final Android integration verification](#final-android-integration-verification-r1r11); neither verifies the release artifact.

- [ ] Final Android candidate (R1–R11): repeat any snapshot-specific checks invalidated by further changes and verify the final artifact before release.

## Decisions and history

<a id="revised-interaction-map--verified-rollout-and-owner-go-ahead"></a>

- **Interaction mapping (R1–R11):** Incorporation, independent verification and deployment of the requested map revisions fulfilled the owner’s conditional chat approval of the [interaction map](docs/agent-interaction-map.md). The separate website response remains pending; no additional map vote is required. The chat approval of the 14 scenes is separate and does not authorize any other screens. Preserve all original owner feedback and decisions without interpreting or changing them.
- **Synchronization (R2–R4, R10):** PR #2 (`c502144`) kept protocol v1, Linux control and full snapshots. [View IDs and receipts](docs/design.md#control-and-recovery) separate context, authority and dispatch. Don’t automatically resend uncertain work or take control after reconnect.
- **Managed children (R3–R5):** The service owns live parent identity and drops obsolete links on fork or switch. Known pi-subagents history stays visible but cannot be resumed or switched to. A path alone does not prove ownership.
- **Parity (R6–R7):** Keep the [owner-approved PC-only exceptions](docs/parity.md#initial-release-decisions). Resource discovery does not prove arbitrary third-party workflow execution. Phone-aware result proposals are not approved scope; tool output is untrusted data, not code or authority.
- **Assignment routing:** Use Luna for routine checks and edits, Sol for code and minor interpretation, and Astra only for orchestration or complex decisions.

### History

The [plan](PLAN.md#milestone-review) records milestone decisions. The [release checks](docs/release-checks.md#requirement-evidence) retain the R1–R11 evidence and limitations, including candidate test counts. For detailed earlier counts, retries and fixes, see `git show a9f87ca:TODO.md`; review and planning history is in Git. Earlier product checks do not verify the new integration.

## Completed

- [x] M1–M5 passed the [milestone reviews](PLAN.md#m1-review-pass-for-feasibility) for their approved scope. [Installation, recovery and removal](docs/installation.md) are documented.
- [x] Release baseline (R1–R11): at `e9ab129`, Go build, race tests and vet passed for all eight packages. Offline Android build, lint (one warning, no errors), APK signature, seven JVM tests and 21 Android 15 emulator tests passed. Later local RC 6 passed 16 JVM and 30 emulator tests, RC 5 upgrade, both themes and signer checks. [Candidate-specific results](docs/release-checks.md) are not M6 acceptance.
- [x] Live Android workflow evidence (R1–R10): disposable Android 15 loopback mTLS runs with real Pi and synthetic providers covered parent and child, original project and branch, prompt and image, control handoff and recovery, question answers, revocation and PC-defined controls after replacement pairing. The replacement used a new key on the same emulator. Backup rejection and synthetic storage/log scans passed; vendor backup and actual Tailscale routes remain unverified. See [requirement evidence](docs/release-checks.md#requirement-evidence).
- [x] Synthetic reply evidence (R2, R10): `TestServiceHandoff` and one-off `TestAndroidStream` passed. The latter showed partial text before and after reconnect and then final output without duplicate sends over loopback mTLS. `ProtocolRenderTest` passed 2/2 per navigation mode with a simulated cutout: active `say` input hidden, completed result visible. This does not verify a live `say` reply or a real provider.
- [x] Regression baseline (R1–R11): the [workflow audit](docs/android-workflow-audit.md#ranked-risks-and-required-checks) verified the preservation checklist against source, ran 20 race-enabled service repetitions per ownership case and used isolated Kotlin state checks. Synthetic Android 15 instrumentation reproduced zero visible bounds for the transcript and busy actions at 320 × 640 dp, 200% text and keyboard open with extra controls. Retained control, changed reconnect context, lost attachment, stale live labels and light-theme contrast still require production checks above.
- [x] Screen evidence (R1): the 14 approved scenes were rendered in both themes at 360 × 800 dp and normal text scale. The isolated checks passed 29/29 after emulator warm-up, including real IME and Back; simulated status-bar/cutout checks passed 128/128 after initial clipping. The highlighted command marker measured 7.80:1 light and 5.59:1 dark. Render results are not verification of the production app or physical-device behavior.
- [x] Private feedback fix (R9–R10): synthetic WebKit and Chromium checks confirmed that a valid Origin passes the unchanged server guard and that a reload can recover the full snapshot without a second POST. Read-only deployment verification passed. No owner save status or decision was verified.

### Supplemental Go-only evidence

- [x] Local sandbox Go service checks passed with `-race`: `TestModelOptions`, `TestProjectCommands`, `TestChildLinks`, `TestReconnectDuringToolOutput`, `TestImagePrompt`, `TestBusyInput`, `TestServiceHandoff`, `TestPhoneTree`, `TestExtensionButton`, `TestExtensionPanels`, `TestOpenQuestionHandoff` and `TestResumeBranch`. Supplemental Go evidence only; not an Android result.

### Rewrite evidence (R1–R11)

- [x] Guarded import at `1f400c3`: all ten lanes finished their implementation handoff before post-import corrections. Exact 63-file import including assets independently verified by diff hashes; index was empty. This verifies the import, not the subsequent edits or Android behavior.
- [x] Go baseline (R2–R11): `go build -trimpath`, `go test -race -tags integration -count=1 -timeout 5m ./...` (all eight packages), and `go vet -tags integration ./...` passed offline on clean `1f400c3`. No Go changes in the rewrite.
- [x] Prior history scan (R9, R11): `e9ab129..1f400c3` and 23 outgoing commits checked through `1f400c3`; no material blockers after manual triage of heuristic matches. Staged, final outgoing and artifact scans are still open.
- [x] Private prerelease preflight (R9, R11): existing origin was private and owner-only at preflight. Decision: `android-rc.7` / `versionCode 7` after the verified push, not RC 6. The final privacy recheck remains open.
- [x] Private-only attribution evidence (R1, R11): publisher records and installed bytes identified original Weather Icons metadata and SIL OFL 1.1, and 6,896 Material Design Icons credits. No missing specific notice was identified for same-owner private-only backup/RC. This does not clear 190 brand rights for sharing or public distribution and does not verify the packaged notices.

### Production integration planning (R1–R11)

- [x] Android integration lead: the approved team brief defined typed production state and callback interfaces for the Compose port.
- [x] Workflow reviewer: the approved brief mapped those seams to the workflow preservation checklist, including session identity, retained control, uncertain delivery, true streaming and recovery.
- [x] Worktree coordinator: prepared and handed off ten isolated lanes at `1f400c3`: theme, lifecycle, chrome, actions, library, composer, thread, tests, tools and docs. `git worktree list` confirmed all ten at the agreed base. This verifies setup only; the guarded import is recorded above, and production regression checks remain open.

### Offline verification before runtime fixes (R1–R11)

- [x] Build verifier (R1, R11): `sh android/verify-android.sh compile` assembled the production debug and instrumentation APKs offline; 76 Gradle tasks executed successfully.
- [x] Unit test verifier (R1–R11): the same run passed all 51 JVM tests (0 failures, 0 skips).
- [x] Lint verifier (R1, R11): offline lint reported 0 errors and 2 warnings: `MissingApplicationIcon` and `GradleDependency` for an available newer AndroidX test runner.
- [x] Debug APK packaging (R1, R8, R11): `apksigner verify` passed for the debug APK; all three pinned font faces and 19 notices matched byte for byte. This does not verify the RC signer or an upgrade.
- [x] Isolated Linux verification (R8, R11): with Go 1.26.1 and stub `systemctl` only, installation, launch and locking, offline errors, refusal to upgrade an active service, synthetic inventory retention after relaunch, and removal passed. Real systemd, PC service restart and the separate manager-query failure remain open.

### Disposable production streaming evidence before paragraph, rotation and pressure changes

- [x] Live reply (R2): `TestAndroidStream` showed partial `one` in the actual Android app before completion and final `onetwo` once. The synthetic provider received one prompt. The run used installed Pi and mutual TLS with a disposable loopback address check in place of Tailscale; the tunnel was removed. This does not verify tool events, a real provider, Tailscale or the later snapshot.
- [x] Same-view reconnect (R2, R10): the same run showed partial `one` again after reconnecting read-only while the PC held control, without automatic takeover or a duplicate send.
- [x] Control handoff (R2, R3): after the final reply in the same run, the PC saw the explicit return handoff.

### Offline verification after the compact correction (R1–R11)

- [x] `sh android/verify-android.sh compile` built both debug APKs (76 tasks) and passed all 51 JVM tests (0 failures, 0 skips). Lint had 0 errors and the same 2 warnings (`MissingApplicationIcon` and the available newer test runner). Debug APK signature verification passed; all 3 pinned font faces and 19 notices matched byte for byte. This snapshot predates the test-only linked navigation changes and does not establish runtime acceptance or RC signing.

### Disposable production tool-event evidence (R2, R10)

- [x] One-off `TestAndroidToolEvents` passed with installed Pi and the actual Android 15 app, using mutual TLS with a disposable loopback address check in place of Tailscale. The run used a synthetic project, and the synthetic provider received one prompt. The app showed actual Bash progress held before and after a same-view read-only reconnect, with no automatic takeover. Complete and Failed were visible before disclosure; a URL and fake question in the output stayed inert. The disposable harness used a read-only structured observer instead of the local TUI observer, and the tunnel was removed. This does not verify a real provider, live `say`, Tailscale, or the later model-width fix.

### Android verification after the prose correction (R1–R11)

- [x] Ordinary Compose run (`android-verify-test.V0B7ZA`, production with paragraph fix, before the gallery-only geometry edit): 57 ordinary passes and 0 failures. The runner reported 59 entries; only the 57 ordinary passes count here, with the opt-in gallery tracked separately above.
- [x] Prose regression (R1, R2): all three `TranscriptProseTest` cases passed, including 12 px and 36 px gaps for live and completed replies, unchanged hard breaks and native text, the plain 129th gap, and the copy helper’s text. This does not test system clipboard or TalkBack.
- [x] Linked navigation (R3, R5, R10): all six linked/direct recreation cases passed after waiting for Compose idle before hardware Back. Both rejected linked watches preserved the original session’s draft and control across refresh and late snapshots; Stop and Release still dispatched.
- [x] Questions and command gating (R2, R6, I07): controller-question Back navigated without answering or canceling, phone-clock skew did not block denial or cancellation before PC dismissal, and the non-editable `/check` action assertions passed for image and busy states.
- [x] Picker and draft regressions (R2, R10): all four `AttachmentPickerTest` cases passed, covering same-draft results after backgrounding, reconnect or a question replacing the composer, and stale results after session or view changes. Interrupted-send coverage passed for retained same-view text, image and warning through Back and reopen, without an automatic resend. The offline `ComposerAttachmentsTest` suite passed for keyed attachment results and validation.
- [x] Composer safety and pairing (R1, R2, R8): all four `ComposerSafetyTest` cases and `ConversationImeTest` passed, covering retained status and attachment delivery gates, busy controls, and IME intervention and Back. Pairing Scan reachability at 200% text and confirmed-access gating passed in Compose; this is not camera or physical pairing evidence.
- [x] Offline compile (`android-verify-compile.0LEP9W`, after the gallery-only geometry edit): 76 tasks built the production debug and instrumentation APKs. All 51 JVM tests across 11 suites passed, with 0 skips, failures or errors. Lint reported 0 errors and 2 warnings (`MissingApplicationIcon` and the newer AndroidX test runner). Debug APK v2 verification passed with one disposable signer, and all 3 pinned font faces and 19 licenses matched byte for byte. This does not verify the RC signer or upgrade; gallery runtime is recorded separately below.

### Production gallery and preview retirement (R1, R2, R6)

- [x] Opt-in gallery and primary visual comparison: `android-verify-gallery.V1zHJH` passed all 7 runs and produced 37 captures: all 14 scenes in both gesture themes, light three-button Writing, and 8 compact pressure frames. The primary review compared six reference pair sheets, three-button Writing and the pressure frames with `005a4c9`; no display blocker was observed. Additional project and authority details, subtasks, tool IDs and disclosed raw results reflect actual Pi state rather than manufactured diffs.
- [x] Compact draft and intervention: in both themes and navigation modes at 320 × 640 dp and 200% text, the full draft was legible in the 810 px editor. Open choices stayed below the readable reply and editor; Stop remained unobstructed at ≥48 dp. Stop, Steer and Queue each dispatched once. Back dismissed the IME and choices without dispatch. Status and cutout measured 128 px at normal size and 102 px at compact size; the real IME measured 934 px and 883 px respectively.
- [x] Writing model and offline ink: the model fit on one visible, unellipsized line inside its text and clickable bounds, and the chip met the 48 dp target check. Independent review confirmed a full one-line model and measured offline status and retained draft contrast at 13.64:1 light and 10.87:1 dark; warning contrast was 5.80:1 light and 7.09:1 dark.
- [x] Independent compact pressure evidence: the eight existing frames show a readable reply and draft before and after Back. With the choices open at 200% text in both navigation modes and themes, geometry showed a 48 × 48 dp Stop, 118 × 69 dp each for Steer and Queue, 4 dp gaps, and a 127 dp transcript. This was a geometry check, not a pixel review of the open choices; the later chooser-open review is recorded below.
- [x] Preview cleanup: retired exactly 20 standalone preview files that matched the approved `005a4c9` tree. The reference remains in Git history. The production OpenCode MIT notice retains the exact license bytes, and `android/verify-android.sh` and its production gallery remain unchanged. Active preview references were checked after removal.

These checks apply to the captured snapshot before the cold-restore-only correction. Later scope, pairing UI and independent accessibility evidence is recorded below. Final release verification remains open.

### Supported transcript lifecycle source review (R2, R10)

- [x] Installed Pi 1.10.0 and bridge source review: `message_end` or a reset clears partial output before the reply settles, including on abort and errors. The review found no missing-end sequence on the supported path. An injected idle-without-reset event order can retain an old delta, but that unsupported sequence does not warrant a production change. The corrected Compose regression remains open; the real cancellation probe is recorded below.

### Disposable production identity evidence (R4, R10)

- [x] `TestAndroidIdentity` passed on the pre-cold-restore-fix app with installed Pi 1.10.0, a synthetic provider, a MediaStore PNG, and isolated emulator mTLS with one disposable loopback address exception. Fork reused the live ID and changed the Pi ID; Tree changed the view. Notices were visible, draft text and PNG attachments stayed isolated across changes, and a same-view reload retained both. Three seed prompts were sent exactly once each, three read-only rewatches retained PC control, and the phone took control explicitly twice; no automatic send or takeover occurred. The tunnel was removed. This does not verify a real provider, Tailscale, picker behavior, lost receipts, offline exit, process death, or physical devices.

### Pre-fix delayed-watch reproduction (R5, R10)

- [x] The isolated test-only overlay built in 62 tasks and ran exactly one `childOpenedThroughLinkReturnsToParentAfterDelayedRestoredWatch` case against unfixed `Screens.kt` (`d75c90367…`). At `ScreensTest.kt:564`, the assertion expected `[Open(child), Open(parent)]` and got `[Open(child), Back]`. This confirms the reproduction only; it is not a passing test or verification of the fix.

### Real Pi cancellation bridge probe (R2, R10)

- [x] `TestPiCancellationResetsDeltaBeforeIdle` passed in an isolated, loopback-only Go integration overlay on `1f400c3` with installed Pi 1.10.0 and a delayed synthetic provider. After aborting on the first live delta, the test observed a reset before idle. A fresh second delta appeared without the old text in both the live stream and a read-only watch, with no authority or epoch change and exactly two provider requests. This is not Android or real-provider evidence.

### Watch pin source review and offline validation

- [x] Independent navigation source re-review (R5, R10): a blank saved Pi ID accepts the model’s first known ID for the same live child and rejects later replacements. The retry, manual and direct-entry paths retain their validation, and the restore does not grant control authority. This was a source review; later Compose saved-state checks are recorded below.
- [x] Offline compile (`android-verify-compile.qzB8X6`, after watch pin changes and before dialog corrections): both debug APKs assembled in 76 tasks. All 54 JVM tests across 12 suites passed with 0 skips, failures or errors. Lint reported 0 errors and 2 warnings (`GradleDependency` for a newer test runner and `MissingApplicationIcon`). Debug APK v2 verification passed with one disposable signer; all 3 pinned fonts and 19 notices matched. This is not release signing, upgrade, dialog or emulator evidence.
- [x] Attachment JVM validation (R2, R10): both `ImageTest` cases and `SessionLifecycleTest.imageReadRequiresBothCurrentAndStoredDraftIdentityAtStartAndFinish` passed in the same offline run. The checks cover JPEG bytes, the 4 MiB limit, unsupported or incomplete signatures, and rejection of in-flight results when current or stored draft identity changes.

### Documentation precision and reviewed supplemental captures

- [x] Independent docs review (R1–R11): checked 194 local links and 104 fragment targets, found no active references to retired preview source, and confirmed identical MIT text and the approved preview removal scope. The reviewed docs now clarify handoff timing, fixture callbacks versus service requests, harness prerequisites and the installer warning. Broader production documentation verification remains open.
- [x] Pairing and prose recapture (R1, R2, R8): visual reviews of `android-verify-gallery.qU8Mr8` confirmed 12 successful cases and 36 ink-guarded synthetic PNGs before the dialog correction. Five Ready frames needed a retry; all eight ultimately rendered. Compact scroll targets and dialog focus were visible; Cancel emitted no action, and explicit Forget emitted the fixture callback. All four large-prose frames measured a 36 px gap with all three animation scales at zero. This is not live QR, credential, or real-motion evidence. Later dialog and dark-launch checks are recorded below.

### Android ordinary run after navigation pin (R2, R3, R5, R10)

`android-verify-test.Zn20Go` ran after the navigation pin and before any shared dialog correction. Gradle completed 76 tasks, and both APKs installed. Instrumentation reported 71 cases: 69 passes, 0 failures and 2 opt-in Gallery assumption skips (`-4`).

- [x] Linked navigation restore (R5, R10): all 17 link recreation cases passed: 6 retained-session and 11 delayed-watch cases. `childOpenedThroughLinkReturnsToParentAfterDelayedRestoredWatch`, which failed against the pre-fix app, passed on this snapshot. A matching read-only watch preserved the eligible linked Back path without restoring control. This is Compose saved-state and reducer coverage, not full process-death evidence.
- [x] Linked navigation edge cases (R3, R5, R10): the recreation set passed retry and rejection cases for stale, unavailable or replaced parents, a replaced child, direct entry, and manual reopen after watch failure. Both separate rejected-link control/refresh tests passed: the current draft and control survived refresh and late snapshots, and Stop and Release remained available.
- [x] First Pi ID timing (R5, R10): both cases in the delayed-watch set passed. Back retained the eligible path when the model saved the first matching Pi ID before Compose recorded it and rejected a later replacement, without restoring authority.
- [x] Transcript lifecycle regression (R2, R10): `replyStatusUsesFreshFramesAndSurvivesReleaseDisconnectAndExit` and `idleWithoutAssistantResetShowsRetainedPartialAsNonLive` both passed. The checks cover reset before idle, a fresh busy turn, partial output on exit, and non-live labeling of retained partial text. Idle without reset is a defensive test, not supported production ordering.

### Chooser-open gallery and integration scope review

- [x] Opt-in gallery and chooser-open review (R1): `build/android-verify-gallery.ALcv43` passed 7 opt-in runs and produced 41 frames. The review compared all 14 scenes in both themes with the approved reference, checked light three-button Writing, and passed all four open-choice frames at 320 × 640 dp and 200% text with the real IME. The focused draft and live reply were fully visible, Stop measured 48 × 48 dp, Steer and Queue each measured 118 × 69 dp, the gaps were 4 dp, and the transcript measured 127 dp. Back closed the choices and IME without dispatch. Stop, Steer and Queue each produced one UI callback, not a service request.
- [x] Independent scope review (R1–R11, reviewed snapshot): the earlier scope reviews against `1f400c3` and the current comparison with approved scenes at `005a4c9` confirmed one Compose UI wired to real data, with no production fixture shell. Tool output remains inert evidence rather than fabricated diffs. Additional Pi authority indicators, actions and details are intentional workflow behavior. This scope review does not verify accessibility, later regressions, or the M6 release.

### Ordinary Android regressions and harness review (R1–R11)

- [x] Offline exit and rejected rewatch (R4, R10): `ScreensTest.rejectedAutomaticWatchAfterOfflineExitReturnsToSessions` passed in `android-verify-test.q3B8KM`. Injected frames kept the cached partial non-live while disconnected, returned to Sessions after the rejected automatic watch, and ignored the late snapshot without sending or taking control. This is not a service-offline exit test.
- [x] `say` transcript regression (R2): expanded `ScreensTest.completedSayResultRendersAsReply` passed in the same run. Injected active input and updates stayed hidden, completion rendered as a reply, and Failed appeared before disclosure of inert evidence. This is not live `say` evidence.
- [x] Composer lane (R1–R3, R6, reviewed snapshot): ordinary `android-verify-test.q3B8KM` passed `ComposerSafetyTest`, `ConversationImeTest.busyActionsKeepTheKeyboardOpenAndBackDismissesItFirst`, and image/busy command gating. `android-verify-gallery.ALcv43` passed `GalleryTest.renderScreens` and `busyActionsWithRealImeAtLargeText`, checking the full draft, live reply, Stop, Steer and Queue at 320 × 640 dp and 200% text with real LatinIME in both themes and navigation modes. The fixture includes model and extension data. Its callbacks are not service requests.
- [x] Test and tools lanes (R1–R11, reviewed snapshot): ordinary `android-verify-test.q3B8KM` passed 54 JVM tests across 12 suites and 70 ordinary Compose cases; its two opt-in skips are not counted as passes. The separate `android-verify-gallery.ALcv43` passed 7 opt-in runs and produced 41 captures using production Compose screens with injected state. The harness isolates ADB and networking, logs loopback only, and traps cleanup; emulator shutdown is recorded. This is not a standalone render, final-candidate verification, or proof of physical or service behavior.

### Forget PC system-bar contrast diagnostic (R1)

- [x] Measured seven variants on a synthetic production-themed Android 15 host at 360 dp, normal text, light theme and three-button navigation. Only excluding the system bars from the content dim met both rendered pixel gates: navigation icons measured 9.33:1 versus the 1.63:1 baseline, and status icons measured 5.56:1. Sampled colors returned to their prior values after dismissal. This is a diagnostic result, not an adopted product fix or full verification across themes and navigation modes.

### Supplemental workflow evidence and aggregate review

- [x] Manual project path (R1, R4): scratch `SupplementalWorkflowTest` verified a valid manually entered absolute path emitted the exact `Action.Start` callback; no service session was started.
- [x] Thinking update (R6): the scratch test verified a returned synthetic Thinking response changed the displayed selection.
- [x] Settings and usage (R6): the scratch test verified the full settings and usage render in read-only mode from injected state; it did not change PC settings.
- [x] Offline tool status (R1, R10): the scratch test verified an active tool changed to Last update when injected state went offline.
- [x] Long tool output (R1): the scratch test verified page navigation on a long injected result, not just page bounds.
- [x] Actions lane (R6–R7, reviewed snapshots): Compose covers model handoff and empty inventory, read-only details, Tree/fork, command insertion and gating, PC-defined button gating and read-only updates, plus the scratch Thinking and settings checks above. Actual-service evidence includes `TestModelOptions`, `TestSessionDetails`, `TestPhoneTree`, `TestProjectCommands`, `TestExtensionButton`, `TestExtensionPanels` and earlier `TestAndroidButtons` with replacement pairing. The parity table governs PC-only exceptions; command rejection does not audit them all.
- [x] Transcript and question lane (R2–R3, R7, R10, reviewed snapshots): Compose and reducer tests cover live and cached/ended replies, hidden active `say` inputs, completed and failed `say`, inert evidence, escaping and page bounds, with scratch offline status and page navigation above. `TestAndroidStream` and `TestAndroidToolEvents` supply bounded Pi/loopback evidence. Picker and Compose cases cover question substitution, handoff, multiline replies and phone-clock skew. `SessionLifecycleTest.questionAnswerAndCancellationLeaveDeadlineChecksToThePc` covers stale IDs and epochs; `TestOpenQuestionHandoff` covers actual timeout and late/duplicate answers. Deadline authority was covered across layers, not in one combined run. Real-provider streaming and live `say` remain open.

### Isolated offline exit, local Forget, and drawer retry

`TestAndroidOfflineExitForget` and `OfflineExitForgetTest.offlineExitReturnsToSavedSessionsAndForgetIsLocal` passed against the pre-dialog production snapshot with installed Pi 1.10.0, a synthetic provider and registration, and mutual TLS over an isolated loopback tunnel using one disposable address-check substitution. The tunnel was removed. This does not verify real pairing or QR, a real provider, revocation, a physical device, Tailscale, or production signing.

- [x] Offline exit and rewatch (R4, R10): after the Android activity stopped with an unsent draft, the explicitly controlling PC sent `wire.Stop` and Pi exited. The automatic watch was rejected; a fresh list showed only Saved, with no auto-open, resend or takeover. Android requests were List → Start → Prompt → Watch → List; the synthetic provider received exactly one request.
- [x] Local Forget (R8): Cancel preserved the local pairing record and Keystore alias. Confirmed Forget removed the record, its atomic sidecars, and the alias.
- [x] PC registration after Forget (R8): the PC still rejected a fresh invitation, including after reopening its registration store. The local Forget did not revoke PC registration.
- [x] Lifecycle lane (R2–R5, R8–R10, reviewed snapshots): Compose verifies pairing access gating and callbacks, no offline takeover, explicit takeover in watch mode, and retained draft/control with Stop and Release after rejected linked watches and late snapshots. `SessionLifecycleTest.reconnectWaitsForRequestedSnapshotAndIdentifiesChangedPiOrView` and `TestAndroidIdentity` cover changed work and same-view reload without automatic resend or takeover. `ConnectionTest.forgetClosesTheOldClientOffTheCallerThread` proves client cancellation only; the injected offline-exit case remains distinct from the isolated real-Pi and local Forget checks above. Final candidate and physical checks remain open.
- [x] Clear session search (R1, R4): the single-method `clearSearchRestoresRowsAndOfflineRowCannotOpen` retry in `android-verify-test.bnjiMx` selected the non-editable Parser row. Clear restored both drawer rows.
- [x] Offline drawer row (R4, R10): in the same scratch Compose retry, tapping the offline row produced no action. This verifies fixture UI behavior, not an actual connection attempt.

### Final Android integration verification (R1–R11)

- [x] Compile/package check: `build/android-verify-compile.L9cI9B` passed 54 JVM tests in 12 suites; lint reported 0 errors and 2 prior warnings. Three fonts and 19 license assets matched, and the disposable APK v2 signer verified. `build/android-verify-test.VdykDK` passed 72 ordinary Android cases, including both new dialog selectors; 2 Gallery assumption skips are not passes.
- [x] Shared Forget PC dialog correction (R1, R8): adopted content-only dim excluding system bars, with no `FLAG_SECURE` change. `android-verify-nav-content.vDRWNn` records 24 synthetic frames across eight configurations with status/navigation/restore results. Four alert cases and nonhost native fallback passed. The initial Rename Back input was not observed by host/dialog callbacks; later settled Back after popup readiness and platform idle restored the host. This does not identify the cause of the missed input or establish a rapid-Back guarantee.
- [x] Targeted Android 15 checks (R1, R2, R3, R5, R8, R10): all three selected tests passed in `evidence.UdafMK`. Continuous Back closed real LatinIME, then the model picker, then returned to the linked parent; the child and its control stayed unchanged through the first two presses, and only the expected open callbacks were emitted with injected watch frames. The unpaired `MainActivity` test checked secure-window appearance requests, not pixels. The dark 360 dp normal-text prose test found a 36 px gap and a fitting injected reply with all three animation scales at zero; it did not measure rendered motion. The earlier 200% text evidence is separate. This does not verify rapid or predictive Back, a live PC request, or physical behavior.
- [x] Final primary Gallery comparison (R1): `build/android-verify-gallery.kwk9NV` passed 7 separate opt-in runs with 41 captures. Visual review of all 11 comparison sheets against `005a4c9`, including four pressure triptychs, found no new overlap or blank frame. Compared with `ALcv43`, 37 cropped app bodies matched exactly, two differed by one channel level, and two differed only at the caret. Ordinary Gallery assumption skips are not passes.
- [x] Independent accessibility review and evidence consolidation (R1): bounded signoff on 12 keyboard-pressure captures and normal-size samples in both themes. Checks covered labels, focus, contrast, non-color cues, nonoverlapping 48 dp targets, clipping, cutout and insets, and reduced-motion settings. At 320 × 640 dp and 200% text in both navigation modes, the real-IME captures showed readable reply and draft, including with choices open and after Back. This does not establish physical-device accessibility, TalkBack, a rapid-Back guarantee, or secure dark-start gesture-pill pixel contrast.
- [x] First reviewed Android commit (R1–R11): `f80f97e` contains the 62-path Android change. Staged-diff review and privacy triage found no material blocker for that commit. Remaining Git review, outgoing-history and artifact scans, and release verification are still open.
