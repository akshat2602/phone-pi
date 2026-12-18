# Android workflow preservation checklist

Baseline: `b988b6f` (Android and service code unchanged at `76a44f7`). Preserve [R1–R11](../README.md#release-requirements), not layouts. The checklist names behaviors to verify, not passes. The [ranked risks](#ranked-risks-and-required-checks) distinguish targeted synthetic checks from source review. See [past release results](release-checks.md). **M6 remains open.**

## Pair and recover access

- [ ] **R8 · Pair once.** On Tailscale, run `remote-pi pair` privately on Linux. The first valid QR scan within two minutes grants access; there is no second PC confirmation. Handle camera/scan errors, expiry, refusal and second-pair rejection on either side. Distinguish contacting the PC from checking access. Wait for authenticated access before showing sessions.
- [ ] **R8 · Recover or replace.** Lost confirmation: reconnect with the saved key. Pairing refused: scan a fresh code. Confirm Forget PC: it clears local credentials only. Revoke on Linux to close access and invalidate the old key before pairing a replacement.
- [ ] **R9 · Protect content.** Keep certificate-specific mutual TLS, Android Keystore, secure app/scanner windows and backup exclusions. Keep invitations, conversations and tool output out of logs, backups and relay storage.

Sources: [QR flow](installation.md#install-and-pair), [Connection.kt](../android/app/src/main/java/dev/remotepi/Connection.kt), [manifest](../android/app/src/main/AndroidManifest.xml), [TestPair](../internal/pair/pair_test.go), `pairingNeedsConfirmedAccess`.

## Find and control work

- [ ] **R1, R4 · Browse.** Refresh, search by name/project, clear search, expand live families and follow parent links from search. Distinguish empty, no match, live, last seen offline, saved and PC-only history. Show owner, busy and compaction states. Disable offline opens.
- [ ] **R2, R4 · Start or resume.** Choose a recent project, reuse a row’s directory or enter an absolute PC path. Resume the saved branch in its original directory. Surface missing projects and duplicate starts. Keep reserved extension history visible but blocked. Start/resume grants control before Pi is ready; trust may need PC input.
- [ ] **R3 · Watch or act.** Watch live work read-only; distinguish not ready from ended. Take control explicitly. Owner release or disconnect leaves no owner. Preserve output through handoff. Linux checks session, controller and control generation on mutations. Observers can read updates, pending question titles and ready-session details, not answer or send.
- [ ] **R5 · Run a managed subtask.** Use Start subtask (controller, text only), `/remote-child` or Pi’s `start_pi_session`. Discover the child automatically, open it, take independent control, stop or send. A successful switch releases the previous session. Back watches the valid live parent when connected and not sending or reading an image; otherwise return to sessions. Do not infer control or family from saved files.

Sources: [SessionTree.kt](../android/app/src/main/java/dev/remotepi/SessionTree.kt), [service.go](../internal/service/service.go), [TestResumeBranch](../internal/service/resume_test.go), [TestFamilyIdentity and TestReservedHistory](../internal/service/family_test.go), `TestChildLinks`, `TestServiceHandoff`.

## Converse and recover

- [ ] **R2 · Send.** Require a ready session, control and nonblank text. Block submission during questions, pending sends and image reads. Idle regular prompts accept one removable PNG/JPEG (4 MiB, 16 MP maximum). Handle read failures. During replies, steer now, queue next or stop. Stop restores queued text to the PC editor. During compaction, stop without steering or queuing.
- [ ] **R2 · Read.** Preserve scroll position while reading history. Append actual partial text before completion, never replay final text. Distinguish user, assistant and errors. Keep tool identity, available target, progress, last offline update, expandable output, failure and completion. Treat output as untrusted text. Hide active `say` input; display successful nonblank results as replies and retain errors.
- [ ] **R10 · Reconnect.** Offline is read-only. Keep manual reconnect and foreground retries after connection loss, not access denial. Restore snapshots without takeover. A matching acknowledgment clears input and confirms dispatch or child launch, not completion. Retain same-view drafts on rejection or uncertainty; warn on unknown delivery, never resend automatically. Clearing input on a different session, Pi ID or branch is [intentional isolation](design.md#control-and-recovery), not draft loss.

Sources: [RemoteModel.kt](../android/app/src/main/java/dev/remotepi/RemoteModel.kt), [Protocol.kt](../android/app/src/main/java/dev/remotepi/Protocol.kt), [ProtocolTest](../android/app/src/test/java/dev/remotepi/ProtocolTest.kt), [service tests](../internal/service/integration_test.go) including `TestBusyInput`, `TestImagePrompt` and `TestReconnectDuringToolOutput`.

## Manage sessions and extensions

- [ ] **R6 · Inspect and manage.** Keep details, usage and read-only settings/scope. Mark copies of the last completed reply sensitive; clipboard sync remains possible. Ready controllers without open questions can rename. When idle, search models, select supported thinking levels, open completed replies in Tree, fork active entries, clone, reload, compact with cost warning or confirm Quit.
- [ ] **R6–R7 · Discover and invoke.** Idle controllers without a question can browse project `/` commands, skills and templates by source, edit arguments and send. Reject unknown commands and shell input. Preserve notices, status and text widgets for observers. Restore validated PC-defined buttons on replacement pairing. Require idle control and no question for registered actions. Never execute downloaded code.
- [ ] **R2, R7 · Answer.** Preserve confirmation, choice, single-line input, prefilled multiline editing, cancellation and timeout. Transfer the question ID and deadline on takeover. Reject late, duplicate or stale answers.

[Approved PC-only exceptions](parity.md#initial-release-decisions): shell, independent queue removal, provider login/logout, trust, settings and model scope changes, import/export/share, bug reports, custom terminal dialogs/widgets and full managers, hotkeys, external editor shortcuts and changelog. Discovery does not prove execution.

Sources: [Pi bridge](../internal/service/bridge.ts), [TestOpenQuestionHandoff and TestExtensionButton](../internal/service/lifecycle_test.go), `TestProjectCommands`, `TestModelOptions`, [replacement evidence](../PLAN.md#m5-review-pass-for-the-approved-parity-scope) (same emulator, new key).

## Ranked risks and required checks

1. **R1–R2 · The keyboard hides the transcript and busy actions.** The unchanged Compose `Screens` rendered synthetic busy state on the Android 15 emulator (320 × 640 dp, 200% text, gesture navigation, simulated punch-hole). This checked layout and callbacks, not a physical phone or end-to-end service delivery.
   - **Keyboard open, model selector + status panel + extension button:** the transcript, Stop reply, Steer now and Queue next each had **zero visible area within safe bounds**. Expanded touch bounds overlapped the editor and keyboard; no visible tap center remained. Invisible taps weren’t tested.
   - **Plain control:** all three taps worked, but only 1 px of partial text fit in the 37 px transcript. Adding just the model selector collapsed the transcript and clipped all three labels; taps still worked.
   - **Back key with all extras:** the keyboard closed without navigation. The transcript regained 400 px and all three taps fired the expected callbacks.
   - **Require:** in both navigation modes, read partial output and tap each fully labeled target (at least 48 dp) without closing the keyboard.
2. **R3, R5 · Control after failed navigation.** Go service checks reproduced a rejected child watch followed by two list refreshes: the phone still controlled and watched the parent. A later parent snapshot arrived unsolicited. Android source implies Sessions can hide Release and the parent can reopen unexpectedly. **Require:** fail navigation both ways, refresh and deliver a late snapshot. Keep retained control visible and releasable, or leave Sessions with no lingering control or subscription.
3. **R4, R10 · Different conversation on reconnect.** After a synthetic fork, the service rejected the old Pi ID but returned the replacement transcript for the live ID alone, read-only with PC control intact. Android source shows reconnect sends only the live ID, so the change could go unnoticed. **Require:** test offline fork, switch, branch change, reload and exit. Identify changed or ended work; prevent automatic takeover and draft transfer across views.
4. **R2, R10 · Missing attachment.** Isolated Kotlin checks using [State.kt](../android/app/src/main/java/dev/remotepi/State.kt), `Protocol.kt` and the extracted Back logic retained text and the delivery warning but lost the image on Back to Sessions and reopening the same view. Direct reconnect kept both text and image (`reconnectRetainsOnlyTheSameView`). **Require:** verify both paths in the app with uncertain delivery; keep the entire same-view draft and warning without resending.
5. **R2, R10 · Stale “Live reply”.** Isolated Kotlin checks of the socket and label logic marked cached text live before a fresh snapshot and alongside “Session ended” after abrupt exit without a final reply. This proves a reachable state, not a visible flash. **Require:** delay the snapshot and interrupt output; never label cached or ended output live. [Synthetic streaming](../TODO.md#completed) passed; real-provider streaming and live `say` remain unverified.
6. **R1, R8 · Forget PC contrast.** The light confirmation label calculates to 4.17:1 (`error` on `surfaceContainerHigh`). Verify at least 4.5:1 in both themes.

Both Go service cases reproduced in 20 race-enabled runs each. Neither exercised Android; the UI consequences are inferred from source. See [service events](../internal/service/events.go), `service.go`, `RemoteModel.kt` and `Protocol.kt`.

**R1, R11:** Keep native Kotlin Compose/Material 3, Go on Linux and TypeScript only for Pi integration. Check [Screens.kt](../android/app/src/main/java/dev/remotepi/Screens.kt), [Design.kt](../android/app/src/main/java/dev/remotepi/Design.kt) and [ScreensTest](../android/app/src/androidTest/java/dev/remotepi/ScreensTest.kt). Static, automated and emulator checks remain required: both themes, contrast, non-color cues, named 48 dp targets, focus, 200% text, long output, narrow widths, clipping, cutouts, system insets, gesture/three-button navigation and Back with keyboard open/closed. Physical accessibility and TalkBack are **deferred, not passed**. The separate [physical trial](release-checks.md#physical-trial-gate) remains required.

## Proposed task hierarchy

**R1–R7, R10 · Not approved or implemented.** Approval covers only the [Android design language](android-design-language.md).

**Sessions → one conversation.** Watch live work read-only; take control explicitly. Start in a chosen project or resume eligible history on its original branch and in its original directory. Both grant control before Pi is ready. Reconnect read-only. Flag changed work. Restore drafts, attachments and delivery warnings only for the same view. Never resend automatically.

**Return by entry path (proposed change).** Back currently follows an eligible parent regardless of entry. Back would dismiss the keyboard first. From a child opened through its parent, Back would watch that verified live parent. From a child opened via search, Back would detach and restore the query and position in Sessions. Keep Parent available separately. A successful switch releases prior control; a rejected switch must leave the original conversation and Release accessible.

**Read and intervene.** Keep actual partial replies and tool results readable. A structured question takes priority over sending; only the controller can answer. Tool output never authorizes action. While Pi replies, the controller can request interruption (Stop reply), redirect work (Steer now) or follow up (Queue next). During compaction, offer only Stop compaction.

**With the keyboard open**, prioritize readable output, questions, the draft and fully labeled busy actions over model settings, session management and extension controls, even at 200% text.
