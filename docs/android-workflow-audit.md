# Android workflow preservation checklist

Verify [R1–R11](../README.md#release-requirements) through the [approved Android design](android-design-language.md). The checklist names behaviors to check in the integrated app, not passing results. The [ranked risks](#ranked-risks-and-required-checks) identify the regression scenarios. See [candidate-specific evidence](release-checks.md). **M6 remains open.**

## Pair and recover access

- [ ] **R8 · Pair once.** On Tailscale, run `remote-pi pair` privately on Linux. The first valid QR scan within two minutes grants access; there is no second PC confirmation. Handle camera/scan errors, expiry, refusal and second-pair rejection on either side. Distinguish contacting the PC from checking access. Wait for authenticated access before showing sessions.
- [ ] **R8 · Recover or replace.** Lost confirmation: reconnect with the saved key. Pairing refused: scan a fresh code. Confirm Forget PC: it clears local credentials only. Revoke on Linux to close access and invalidate the old key before pairing a replacement.
- [ ] **R9 · Protect content.** Keep certificate-specific mutual TLS, Android Keystore, secure app/scanner windows and backup exclusions. Keep invitations, conversations and tool output out of logs, backups and relay storage.

Sources: [QR flow](installation.md#install-and-pair), [Connection.kt](../android/app/src/main/java/dev/remotepi/Connection.kt), [manifest](../android/app/src/main/AndroidManifest.xml), [TestPair](../internal/pair/pair_test.go), `pairingNeedsConfirmedAccess`.

## Find and control work

- [ ] **R1, R4 · Browse.** Browse and dismiss the Sessions drawer without releasing the current session. Refresh, search by name/project, clear search and find valid live relationships, including from search. Distinguish empty, no match, live, last seen offline, saved and PC-only history. Show owner, busy and compaction states. Disable offline opens.
- [ ] **R2, R4 · Start or resume.** Choose a recent project, reuse a row’s directory or enter an absolute PC path. Resume the saved branch in its original directory. Surface missing projects and duplicate starts. Keep reserved extension history visible but blocked. Start/resume grants control before Pi is ready; trust may need PC input.
- [ ] **R3 · Watch or act.** Watch live work read-only; distinguish not ready from ended. Take control explicitly. Owner release or disconnect leaves no owner. Preserve output through handoff. Linux checks session, controller and control generation on mutations. Observers can read updates, pending question titles and ready-session details, not answer or send.
- [ ] **R5 · Run a managed subtask.** Use Start subtask (controller, text only), `/remote-child` or Pi’s `start_pi_session`. Discover the child automatically, open it, take independent control, stop or send. A successful switch releases the previous session. For a child opened through its parent's link, Back watches that parent if it is still eligible; otherwise return to Sessions after dismissing the IME and panels. Do not infer control or family from saved files.

Sources: [SessionTree.kt](../android/app/src/main/java/dev/remotepi/SessionTree.kt), [service.go](../internal/service/service.go), [TestResumeBranch](../internal/service/resume_test.go), [TestFamilyIdentity and TestReservedHistory](../internal/service/family_test.go), `TestChildLinks`, `TestServiceHandoff`.

## Converse and recover

- [ ] **R2 · Send.** Require a ready session, control and nonblank text. Block submission during questions, pending sends and image reads. Idle regular prompts accept one removable PNG/JPEG (4 MiB, 16 MP maximum). Handle read failures. During replies, steer now, queue next or stop. Stop restores queued text to the PC editor. During compaction, stop without steering or queuing.
- [ ] **R2 · Read.** Preserve scroll position while reading history. Append actual partial text before completion, never replay final text. Distinguish user, assistant and errors. Keep tool identity, available target, reported activity, last offline update and expandable results, including failures. The end of activity does not prove success. Treat output as untrusted text. Hide active `say` input; display successful nonblank results as replies and retain errors.
- [ ] **R10 · Reconnect.** Offline is read-only. Keep manual reconnect and foreground retries after connection loss, not access denial. Restore snapshots without takeover. A matching acknowledgment clears input and confirms dispatch or child launch, not completion. Retain same-view drafts on rejection or uncertainty; warn on unknown delivery, never resend automatically. Clearing input on a different session, Pi ID or branch is [intentional isolation](design.md#control-and-recovery), not draft loss.

Sources: [RemoteModel.kt](../android/app/src/main/java/dev/remotepi/RemoteModel.kt), [Protocol.kt](../android/app/src/main/java/dev/remotepi/Protocol.kt), [ProtocolTest](../android/app/src/test/java/dev/remotepi/ProtocolTest.kt), [service tests](../internal/service/integration_test.go) including `TestBusyInput`, `TestImagePrompt` and `TestReconnectDuringToolOutput`.

## Manage sessions and extensions

- [ ] **R6 · Inspect and manage.** Keep details, usage and read-only settings/scope. Mark copies of the last completed reply sensitive; clipboard sync remains possible. Ready controllers without open questions can rename. When idle, search models, select supported thinking levels, open completed replies in Tree, fork active entries, clone, reload, compact with cost warning or confirm Quit.
- [ ] **R6–R7 · Discover and invoke.** Idle controllers without a question can browse project `/` commands, skills and templates by source, edit arguments and send. Reject unknown commands and shell input. Preserve notices, status and text widgets for observers. Restore validated PC-defined buttons on replacement pairing. Require idle control and no question for registered actions. Never execute downloaded code.
- [ ] **R2, R7 · Answer.** Preserve confirmation, choice, single-line input, prefilled multiline editing, cancellation and timeout. Transfer the question ID and deadline on takeover. Reject late, duplicate or stale answers.

[Approved PC-only exceptions](parity.md#initial-release-decisions): shell, independent queue removal, provider login/logout, trust, settings and model scope changes, import/export/share, bug reports, custom terminal dialogs/widgets and full managers, hotkeys, external editor shortcuts and changelog. Discovery does not prove execution.

Sources: [Pi bridge](../internal/service/bridge.ts), [TestOpenQuestionHandoff and TestExtensionButton](../internal/service/lifecycle_test.go), `TestProjectCommands`, `TestModelOptions`, [replacement evidence](../PLAN.md#m5-review-pass-for-the-approved-parity-scope) (same emulator, new key).

## Ranked risks and required checks

1. **R1–R2 · Keyboard pressure.** In both navigation modes, read the partial reply and use Stop reply, Steer now and Queue next with the real IME at 320 × 640 dp and 200% text, including when model and extension data are present. Keep the transcript visible and targets named, nonoverlapping and at least 48 dp. Back must close the keyboard without dropping the draft or navigating.
2. **R3, R5 · Control after failed navigation.** A rejected watch can leave the phone controlling the original session; refreshes and a late snapshot do not release it. Fail navigation in both directions, refresh, and deliver a late update. Keep retained control visible and releasable, and prevent late navigation.
3. **R4, R10 · Changed work on reconnect.** A fork can change Pi ID while the live ID remains the same. Check offline fork, switch, branch change, reload and exit; identify changed or ended work. No automatic takeover or draft transfer across views.
4. **R2, R10 · Uncertain attachment delivery.** Test direct reconnect and Back to Sessions then reopen. Retain text, attachment and the delivery warning for the same view; never resend automatically. Switching session or view must isolate the draft.
5. **R2, R10 · Stale “Live reply”.** Delay a fresh snapshot and interrupt output without a final. Cached, restoring and ended output is not live. Verify real-provider streaming and live `say` separately from synthetic checks.
6. **R1, R8 · Forget PC contrast.** Verify confirmation text reaches at least 4.5:1 in both themes.

**Evidence limits:** The two service scenarios (2–3) reproduced in 20 race-enabled runs each without Android. Earlier synthetic emulator and isolated Kotlin checks exercised keyboard clipping, attachment retention and stale live labeling; they do not establish the integrated app’s behavior. See the [synthetic streaming record](agent-interface-research.md#direct-observations--android-15-emulator) and the [production verification requirements](release-checks.md).

**R1, R11:** Keep native Kotlin Compose/Material 3, Go on Linux and TypeScript only for Pi integration. Review the [Android app](../android/app/src/main/java/dev/remotepi) and [Compose tests](../android/app/src/androidTest/java/dev/remotepi/ScreensTest.kt). Static, automated and emulator checks remain required: both themes, contrast, non-color cues, named 48 dp targets, focus, 200% text, long output, narrow widths, clipping, cutouts, insets, gesture/three-button navigation and Back with keyboard open and closed. Physical accessibility and TalkBack are **deferred, not passed**. The separate [physical trial](release-checks.md#physical-trial-gate) remains required.
