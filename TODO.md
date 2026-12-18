# Work tracker

Read [the goal](GOAL.md), [requirements](README.md), [plan](PLAN.md), and [design](docs/design.md) after each context reset.
Check Git status and recent commits before you continue. Keep one milestone active. Update this file with evidence and the next action.

**Current:** M6, base `b15ab9b`. Verify R1–R11 for release. Include the requested R8 QR and systemd changes. Exclude R12. The owner approved the GitHub push and test APK workflow.

**Project tools:** The owner approved a project-only install of `mobile-android-design` and all 44 skills from `android/skills`.
The installer checked all 45 skills under `.agents/skills/`. No product code changed.
On a new clone, run `npx skills install --frozen-lockfile --agent pi`. Use `/reload` in an active Pi session.

**Redesign (R1–R7, R9–R10):** The owner approved the mockups and the tool preview. Apply the [design skill](.agents/skills/remote-pi-design/SKILL.md). The local gallery compares 173 views in two themes. The preview uses seven synthetic commands. Keep agent-generated UI out of this redesign.

**Composer (R2, R3, R6):** The model selector now sits above the input on the left. A progress line replaces the busy label. The session menu contains Release. Stop reply stays near the draft.

The offline build, lint, eight JVM tests and 28 emulator tests passed. The large text test checked separate Stop and Release actions. I checked both themes and the 200% busy view. Next: revise tool previews and check the type study. Physical accessibility checks remain open.

**M6 sync correction (R2, R3, R4, R10), base `440a239`.** Keep protocol v1, Linux control and full snapshots. Exclude UI changes, navigation and command replay.

The bridge assigns a view ID when Pi replaces the branch. A new watch keeps that ID. Android clears local input on a view change.
With an older service, an epoch change also clears input because Android cannot verify the branch.

A prompt receipt confirms dispatch to the Pi API, not completion. A child receipt confirms launch only. The service does not store receipts for reconnects.

Go race tests and vet passed for eight packages. The internal tests used the integration tag and synthetic data.
The first JVM run exposed an incorrect test expectation. Android must ignore control events from other sessions.

After the test correction, all 11 JVM tests passed offline. Android test sources compiled. Lint reported one icon warning and no errors.

PR #2 review (R2, R3, R4, R10): The bridge keeps the view ID across extension reloads and canceled navigation. A fork or a different tree leaf gets a new ID. The control epoch still changes independently.

Android clears partial text on an empty legacy message without a view ID. With a view ID, an empty message needs `resetDelta` to clear partial text.

After merge `3e26a2c`, all eight Go packages passed race tests and vet with the integration tag. `TestChildLinks` checked the launch receipt and parent view with the family checks.

All 13 offline JVM tests passed. Android test sources compiled. Lint found no errors and one icon warning.

The independent reviewer verified the fixes and merged PR #2 at `c502144`. At `282da91`, the combined Android build, lint, 13 JVM tests and 28 emulator tests passed. ADB inherited the emulator lock on the first run. Use `flock -o` to prevent lock inheritance. The emulator stopped and ADB listed no devices.

**Typography (R1, R2, R4):** The owner approved pair A and both SIL Open Font License 1.1 notices. Android uses Adwaita Sans from `adwaita-fonts` 51.0 and [JetBrains Mono NL 2.304](https://github.com/JetBrains/JetBrainsMono/releases/tag/v2.304). Both fonts and notices in the APK matched the source files byte for byte.

The offline build, 13 JVM tests and 29 emulator tests passed. Lint reported one warning and no errors. I checked both themes, code, paths and 200% text. The phone trial remains open.

**Tool cards (R2, R9, R10):** The bridge sends call identity, tool type and a limited target. It omits arbitrary shell arguments from titles. Android shows the latest lines with expandable output.

The service and wire packages passed race tests with integration and vet. The Android build, lint and 29 emulator tests passed.

**Navigation (R2–R5):** Live session rows expand into a tree. Search keeps parent access. Back follows a known live parent without control transfer. Recent paths come from the session list, not a PC file scan.

The Android build, lint, 15 JVM tests and 30 emulator tests passed. Keep saved forks and unverified links separate.

**Local RC 5 (R1–R7, R10):** Session details, branch navigation, model search and extension updates use bottom sheets. The rename dialog shows the character count. Reconnect has an icon.

The first screenshot review found vertical thinking labels. I fixed the labels and added a regression test. I checked the corrected picker in both themes.

The offline build, 15 JVM tests, 30 emulator tests and RC 4 upgrade passed. Lint reported one warning and no errors. All eight Linux packages passed race tests with integration and vet.

The APK uses the RC 4 signer. SHA-256: `5398459df90d285b4bfc4f27c5ee33287e81f4be47bea1fe95c69a70e3866310`. The local comparison gallery contains 15 views per theme.

The owner approved publication. I pushed `main` and `android-rc.5` at `7088689` and published the [private prerelease](https://github.com/akshat2602/phone-pi/releases/tag/android-rc.5). The downloaded APK and checksum file matched the local files byte for byte.

**PC update (R2, R5, R8):** The owner approved the restart with three idle sessions. The restart stopped all three. The active executable matched the RC 5 build byte for byte.

The service listed saved history and opened the phone listener. The pairing file remained in place. The owner sent a phone message and confirmed the command card. Child navigation still needs a phone check.

**Local RC 6 (R2, R10):** The phone showed `Run say` instead of chat replies. Android now hides active `say` calls and displays successful results as assistant text. Errors stay visible.

The RC 5 upgrade, 16 JVM tests and 30 emulator tests passed. I checked both themes and the APK signer. Next: ask before publication and verify live replies on the phone.

**Owner decision:** Finish all local implementation and release checks before the phone trial. Do not start an interim demo. Keep the physical and separate network checks open until the final trial.

**M6 · R3–R5:** The owner limited this change to the service, protocol and tests. Managed children retain the launch parent Pi ID while they run. A fork or switch removes obsolete live links.

The service blocks resume and switch for known pi-subagents storage layouts. A path does not prove ownership. All history rows remain visible.

An isolated export passed `go vet`, race tests for all eight packages and seven service integration tests with race detection. `TestChildLinks` rejected a stale Pi ID and verified return without control.

Next: verify durable identity and extension ownership before any history grouping. Android changes need mockup approval.

**Physical trial (R8):** The owner scanned a QR code with [Android RC 3](https://github.com/akshat2602/phone-pi/releases/tag/android-rc.3). The PC did not receive the request.
Tailscale reported 43 drops to TCP port 8443 with no matching rule.

The owner changed the test tailnet policy. The installer shows a wildcard grant and explains how to restrict it.
The offline installer test passed. I did not change network access or restart the service.

**General release condition:** Users must be able to pair without Tailscale setup or policy edits. Test a restricted network before general release.
The R12 relay is one option. The current direct connection cannot bypass a tailnet policy.

**Next:** Test QR pairing and session access on the phone with Android RC 4. Continue the [physical trial](docs/release-checks.md#physical-trial-gate).

R8: Android now waits for the authenticated session connection before it shows Sessions. QR pairing no longer shows a manual fingerprint prompt.
After a lost response, Reconnect checks the same key without another scan.

The first run passed 27 of 28 tests. The test expected Forget instead of Forget PC in the confirmation dialog.
After the test correction, all 28 emulator tests and eight JVM tests passed. Lint reported seven warnings and no errors.

The Android 15 emulator accepted the RC 3 upgrade and stopped after testing. The PC pairing and command tests passed with race checks.
The offline installation test passed with a fresh build.

RC 4 APK SHA-256: `8cb211a0fbf3ad5b70172dd2e3b434f5c92f35d7d0386b6879201b5baee3cc90`.

The Android redesign covers `1423779..5b930af` (R1, R2, R3, R4, R6, R8, R10).
The GitHub download passed the SHA-256 check and matched the tested APK byte for byte.

The offline debug build, seven JVM tests and 27 emulator tests passed. Lint found no errors, six version warnings and one icon warning.
Android 15 accepted the upgrade from version code 2 to 3 with the same v2 signer.

I reviewed 20 synthetic Compose images in `build/design/renders/index.html`, including both palettes and 200% text. The emulator stopped after the tests.
Physical QR capture, TalkBack and live phone handoff remain open.

APK SHA-256: `f547de1c48a9bdd55dca7992ec856afece29aefc6a5ee03e72417a1f511e2708`.

Six subagents compared pairing, search, chat, busy, handoff and model selection.
I recommend The Control Line because it keeps the conversation visible and the main action near the thumb.
I reviewed six static mockups in light and dark modes and opened `build/design/preview.html` in Zen.

The owner requested smaller text and less space. I opened `build/design/compact/index.html` in Zen.
The compact version shows eight session rows instead of six.

Chat uses 14 px text and 14 px side margins. I reviewed both themes at 360 × 760.
Chromium loaded all 24 images across both versions and themes.

The owner requested less space again. I opened `build/design/tight/index.html` with 11 px chat margins and ten session rows.
Both themes passed the image load check and visual review at 360 × 760.

The owner approved The Control Line and the tighter mockup. These are HTML renders, not Compose screenshots.

An independent review compared OpenCode `7a5ed55` and OpenCode Mobile `7d4f7da` with Remote Pi and the original boards.
Keep the authenticated WebSocket and exclusive device control. Do not retry a message if delivery is uncertain.

The owner approved busy status, model access and a warning for uncertain delivery. A second independent review covered all 12 tight mockups.
The reviewer found that Stop reply replaced Release during a reply.

I kept Release in the ownership row and separated Stop reply from message actions. Chromium loaded 18 images in `build/design/review/index.html`.
I corrected an overlap near the draft warning and checked both themes at 360 × 760.

The owner approved the revised controls, Android changes, tests and GitHub test release.
Use [Dracula and Alucard](https://github.com/dracula/dracula-theme#color-palette) instead of the original teal palette.
Keep the QR RC 2 signer for an upgrade without a new pairing.

The first emulator run passed 25 of 27 tests. I added the missing search label and corrected tool clipping.
The second run passed 26 tests. Search now stays above the list, so its test checks visibility instead of scrolling.

At 200% text, the project name touched the transcript. I changed the header height to follow the font scale.

Working Edition favored reading. Control Rail and Reference Monitor gave more space to status.
Control Clasp emphasized motion. Thumbline put search and creation together near the keyboard.

Use purple for phone control and orange for PC control. Keep text labels and 48 dp targets.
Use flat session rows, a fixed control line, full-width replies and a model sheet.
Check the actual Compose screens with synthetic data. Keep the backend and installed service unchanged.

The authenticated [QR upgrade](https://github.com/akshat2602/phone-pi/releases/tag/qr-rc.2) download matched the local APK byte for byte at `da5aedf`.
SHA-256: `167f8369589e3d2a93174652de3d82916e26d97142a8d0f68ed9039d86ee4d59`.
The user service remained active and answered `remote-pi list`. The service cannot attach to this standalone chat.
Do not access the phone, change network settings or restart the PC without explicit approval.
The owner approved all five PC-only groups for this release, plus shell control and independent queue removal.

1. Provider login, logout and project trust.
2. General settings changes and model scope changes.
3. Session import, export, sharing and bug reports.
4. Custom terminal dialogs and widgets, including the full llama.cpp and MCP managers.
5. Terminal hotkeys, external editor shortcuts and the Pi changelog.

Pi 1.10.0 exposes settings for reading. Its interactive interface handles file paths, replacement confirmation and publication actions.
Do not treat RPC limitations as proof of Android support. Keep M6 and the phone trial open.

M4 passed the [session review](PLAN.md#m4-review-pass-for-emulator-session-workflows). The final `TestAndroidHistory` run verified both projects, the second Pi ID, directory, active branch and rename. The runner removed the tunnel and stopped the emulator. Keep TalkBack navigation open for M6.

**Standing approval:** The owner approved routine local development and emulator checks through M6, including temporary local ADB tunnels and retries. Remove each tunnel and stop the emulator after tests. Ask separately for physical device access, other network changes, installations, licenses, publication or scope changes.

- R3, R4: The first `renameAfterSearchAndResume` run lost the Compose hierarchy before project selection. The test did not reach Rename. The runner now checks launcher focus before instrumentation and records activity changes without session data.
  The Android 15 retry passed with synthetic snapshots. Rename accepted text after resume and closed on control loss. Android recreated the test activity during startup. This does not prove the cause of the live failure.
- R4: The owner approved the temporary local ADB tunnel for the `TestAndroidHistory` rerun. The approved rerun restored the first branch. Compose could not find the Session name field after Rename. The cause remains unknown. The runner removed the tunnel and stopped the emulator. The next test isolates project switching and checks the second Pi ID, directory and messages.
- R4: `TestAndroidHistory` verified the first project, active branch, rename and fork. The test matched both the search field and the second project. The selector now checks for the Saved label. The second resume still needs verification. The runner stopped the emulator.

- R2, R10: `TestReconnectDuringToolOutput` failed before disconnect. Pi 1.10.0 sends `content: []` before Bash produces output. The bridge now skips empty updates. The race test passed for partial output, read-only recovery and the complete result.
- R1–R5: The disposable loopback `TestAndroidWorkflow` passed on Android 15. After approval, Compose started a parent and a child, opened the active child, stopped its reply, sent another prompt and returned to the parent. The system picker supplied a synthetic PNG to the provider. No PC input after approval.
- R1, R10: The 2,000-message Compose test passed for stable scrolling, navigation labels and control announcements. At 200% font scale, the emulator displayed partial text, control transfer, Steer and Queue. Stop reply accepted a tap. The emulator has no TalkBack package. Actual screen reader navigation remains unverified.

- R3–R5: `TestChildLinks` passed with real Pi and race detection. A new child appeared without a list request. The client stopped a live reply, returned to the parent without control and could not reuse the old lease.
  `startSubtaskAndFollowLiveLinks` passed with synthetic Compose state. The test runner stopped the emulator after the test.

- R2, R10: `TestPhoneToolResults` passed with race detection. Real Pi read a synthetic file and reported a missing file. The Android unit test restored two active tools and kept the final error after idle.

- R2: The first image test read an empty message event. `TestImagePrompt` now checks the first visible message and the original PNG at the synthetic provider. It passed with `TestAttachmentLimits` under race detection.
  The Android unit test passed for image size, encoding, session isolation and acknowledgment. One regular prompt accepts one PNG or JPEG up to 4 MiB and 16 megapixels.

- R3, R4, R6: The first fork test sent the command to the synthetic provider. Pi 1.10.0 needs explicit command expansion. The bridge now checks command availability and enables expansion.
  `TestPhoneFork` passed with race detection. Pi kept the selected history, issued a new ID and rejected stale input. `forkSelectsTheEntryAndClosesOnHandoff` passed on Android 15.

- R3, R4, R6: `TestPhoneRename` passed with race detection. Pi kept its identity after rename. Linux rejected a multiline name and a stale lease. The emulator test verified the control and blank name checks.

- R2, R3: `TestBusyInput` passed with race detection and real Pi for Steer and Queue. Pi received each next prompt, and Linux rejected both actions while idle. The emulator test verified that both controls wait for acknowledgment and retain the draft on error.

- R1, R2, R4, R5: The Android 15 Compose test `searchKeepsParentAndProjectActions` passed for name and path search, parent links and project selection. It checked UI actions with synthetic sessions, not service responses.

The owner moved physical phone tests to the final proof of concept. Do not block implementation on phone access. Emulator results do not prove physical device or Tailscale behavior.

**Approved:** The owner approved local JDK 17, Gradle 8.11.1, and Android SDK 35 installation and accepted the Android SDK license. The owner also approved the local Android Emulator and Android 15 x86_64 image.

JDK 17, Gradle 8.11.1, SDK 35, and Build Tools 35.0.0 passed installation checks. Only `android-sdk-license` appears in the SDK license directory. Get separate approval before physical device or network changes or publication.

- `TestAndroidRecovery` passed with a new process and a replacement Keystore key. The local backup service rejected the package. The test restored emulator settings and removed the ADB tunnel and both apps.
- At `7b56506`, `:app:assembleDebug` built the Tailscale APK for the phone. The first `apksigner` command could not find Java. With JDK 17 on `PATH`, `apksigner verify --verbose` confirmed one signer and a valid v2 signature.
  SHA-256: `88045b2b857ba67f965b8a1db4856067ca9c6036968f7116cad6440569160df9`.
- R8–R10: **Forget PC** now uses the old OkHttp client worker for TLS cleanup. The focused `ConnectionTest` passed. The Android 15 loopback test passed with the fix.
  `TestAndroidM3` and `HandoffTest` verified denial after revocation and removal of the Keystore key and PC record. The logcat scan found no invitation token, fingerprint code or test prompt marker. The test removed both apps and the ADB tunnel.
- R2, R3, R8–R10: The corrected observer confirmed the Android prompt and control transfers in both directions during output. Android restored the partial reply after activity recreation and a stop and restart. The transcript contained one prompt and the complete reply.
  The PC revoked access during the second reply and denied reconnection. The app storage scan found no invitation token or synthetic prompts. The log check did not run.
  `Connection.forget` called `evictAll` on the main thread. TLS socket closure caused `NetworkOnMainThreadException` before local credential removal. The test removed the tunnel and both apps.
- R3, R8–R10: The Android 15 emulator used a disposable build with a loopback address check. Production still accepts only Tailscale addresses.
  The PC approved the matching Android Keystore fingerprint. Android took control. `TestAndroidM3` then timed out because it expected a delta on the local terminal connection.
  `internal/service/events.go` sends structured reply events only to remote viewers. The next run used a separate remote observer.
- `dba5c14`: Bind before identity creation and sync the directory after key changes. Pair, CLI, and paired stream race tests passed. No power loss test.
- `b837258` and `f178bdf`: Keep the key after a lost approval response. Block Send during dialogs and keep drafts until acknowledgment. Android checks remain open.
- `89e5721`: The debug APK disables backup and contains nine legacy exclusions and 18 cloud and transfer exclusions. Lint: zero errors, six version warnings, one missing icon. Actual backup behavior still needs a device check.
- Android 15 x86_64 with KVM: The first prompt test found no Compose screen. After wake, unlock, and HOME launch, both tests passed three consecutive runs. These tests use synthetic UI state, not a live PC.
- At `e58afed`, Gradle built both debug APKs. All four protocol tests passed. Lint reported zero errors and eight warnings, including Android 12 backup rules.
- `089363b`: A synthetic TLS client paired with a real Pi process on loopback. Output continued through takeover. Revocation closed the stream.
- `4ff775a` and `fce5ca5`: PC approval, replacement, and opt-in mutual TLS on `tailscale0`. No real network access change.
- Module verification, vet, the Linux build, and three integration runs with race detection passed for eight packages. The WebSocket dependency needs Go 1.26.

- `e9e2cd1`: Linux guide and full M2 review. All seven packages passed five integration runs with race detection.
- `0b7ef10`: Dialog handoff, delayed prompts, replaced files, final output, and terminal redraw have regression tests.
- `0be851a`: Real Pi displayed its project trust dialog. Rename, clone, and new session tests passed.
- `0cb1753`: Three integration race runs covered handoff, partial reply recovery, a managed child, duplicate resume, and branch history.
- `763a81c`: Saved-session discovery includes custom roots. Records over 1 MiB do not supply metadata.
- `25f9570`: Transport tests cover inherited locks, resize, write deadlines, and process shutdown.

- `a91e4af`: Five real Pi runs passed with a mock provider. Use a managed terminal, not RPC alone. See [parity](docs/parity.md).
- `e4c4535`: `go test -race -count=100 ./internal/control` passed with Go 1.27.3. This covers stale leases and concurrent takeover, not Pi integration.

## M1: Laptop and child feasibility (R3–R6, R11)

- [x] Record Pi version, commands, extensions, laptop interactions, and child launch paths.
- [x] Compare structured RPC with a managed terminal and a narrow Pi integration.
- [x] Test read-only input, interrupts, paste, handoff during output, and an open dialog with two local clients.
- [x] Start an interactive child through Pi. Prove independent control before it exits.
- [x] Record the adapter decision, limits, parity table, test evidence, and milestone review.

## M2: Linux service (R2–R6, R10, R11)

- [x] Build the typed protocol, managed launcher, local client, and session registry.
- [x] Track active, saved, and child sessions across projects. Preserve trust, identity, and branches.
- [x] Enforce one controller per session. Test races, stale writes, duplicate starts, and dialog replies.
- [x] Test recovery after slow clients, connection loss, service restart, and child exit. Run race tests.
- [x] Repeat the M1 checks and record the review.

## M3: Secure Android handoff (R1–R3, R8–R11)

- [x] Check available Android tools and get approval for the local build tools and SDK license.
- [x] Build a native Kotlin, Compose, and Material 3 app with a session list and live chat.
- [x] Add Tailscale transport, one-to-one pairing, PC approval, protected keys, revocation, and replacement.
- [x] Test rejected access, replay, live handoff, interrupted streams, app recreation, and private data handling.
- [x] Verify the Android emulator and Linux handoff. Record the review.

## M4: Session workflows (R1–R6, R10, R11)

- [x] Add project selection, search, history, resume, rename, fork, and switch.
- [x] Complete prompts, attachments, streaming, tool output, errors, steering, queues, and cancellation.
- [x] Start a subtask from the phone and control parent and child separately.
- [x] Test reconnect, accessibility, and long conversations. Record the review.

## M5: Parity and extensions (R2, R3, R6–R8, R11)

- R6, R7: `TestDialogBoundaries` passed under Go race detection. The first question kept its answer. The second input returned no value.
  The service rejected a remote answer to a custom terminal dialog. After takeover, Enter on the PC completed the dialog.
- R6: `TestBuiltinExtensionWarnings` received a command rejection instead of a panel. The synthetic Pi launcher still used `--no-extensions`.
  The retry enabled extensions in the empty fixture. It passed under Go race detection for `/llama` and `/mcp reconnect`.
  Pi listed both commands and sent the missing configuration warnings. Configured servers, authentication and custom managers remain unverified.
- R6: Pi 1.10.0 handles `!` and `!!` in its interactive editor. The extension API does not expose that handler or Bash cancellation.
  A separate shell would bypass Pi's `user_bash` extension checks. Do not send shell input as model prompts. The Go race test `TestProjectCommands` verified rejection of both prefixes and the internal reload command.
  The owner approved PC-only shell execution, shell cancellation and independent queue removal for this release.
  I removed the experimental editor hook. Android retains Queue and Stop reply.
- R2, R6: `TestStopRestoresQueueToPC` passed under Go race detection. Stop reply restored the queued text to the PC editor.
  After takeover, Enter alone sent the original text. Use the PC to clear the queue without stopping the reply.
- R6: `TestCloneAndReload` passed with Pi and Go race detection. Clone kept both messages under a new Pi ID.
  Reload preserved the ID and messages and found a new prompt template. Both actions invalidated stale input.
  Android 15 passed `cloneAndReloadFromDetails`, `compactAndStop` and `quitNeedsConfirmation` with synthetic state. The runner stopped the emulator.
- R6: Android 15 passed `copyOnlyCompletedReplies`. Partial output alone did not enable copying. The test checked text and the sensitive flag without changing the system clipboard.
  The runner stopped the emulator. Actual paste and clipboard synchronization remain unverified.
- R6: `TestResumeBranch` and `TestModelOptions` passed with Go race detection. Quit uses Pi shutdown instead of a process kill.
  Pi exited without an error and kept the session file. The service rejected Quit during a reply.
  Android 15 passed `quitNeedsConfirmation` for Cancel and Quit with synthetic state. The runner stopped the emulator.
- R6: Android 15 passed `compactAndStop` with synthetic state. The runner stopped the emulator. The first Pi test received no summary request.
  The default retention window covered both short turns. The retry uses a longer prompt and a 100-token window in the fixture only.
  `TestPhoneCompaction` passed with Pi 1.10.0 and Go race detection. Pi canceled the first summary and completed the next one. The service rejected Steer during compaction.
- R6: `TestSessionDetails` passed with Go race detection and Pi 1.10.0. The observer saw one prompt, one reply and 20 tokens without control.
  The test checked model scope, Steer and retry settings. The response excluded a private editor setting. General settings and scope changes still need the PC.
  Android 15 passed `readOnlySessionDetails` with synthetic state. The runner stopped the emulator. The test did not cover live delivery.
- R7, R8: `TestAndroidButtons` passed with Android 15, Pi 1.10.0 and Go race detection. The first pair used the native Mark ready button.
  The test revoked the key, cleared app data and approved a distinct key on the same emulator without an APK change.
  The replacement opened the live session without control, took control, renamed the session and used the same PC-defined button.
  The disposable test used loopback and mutual TLS, not Tailscale. The runner removed the tunnel and stopped the emulator.
- R6, R7: `TestExtensionButton` passed with Go race detection. The PC terminal and remote client ran the same registered action. Invalid labels and a script field did not create buttons.
  The service rejected an unknown action, a command without a button, arguments and read-only input. Android 15 passed `nativeButtonNeedsControl` with synthetic state. The runner stopped the emulator.
- R6, R7: `TestExtensionPanels` passed under Go race detection. A synthetic extension sent a warning, status changes, a text widget and a custom terminal component.
  A new observer received the current entries and saw removal. The clock component stayed on the PC.
  Android 15 passed `extensionUpdatesInReadOnlyMode` with synthetic state. The runner stopped the emulator. Early startup updates and live Android delivery remain unverified.
- R3, R6, R7: `TestOpenQuestionHandoff` and `TestRequests` passed under Go race detection. Pi 1.10.0 accepted PC and remote confirmations, selection, text and cancellation.
  A new observer saw the same question ID and deadline. Invalid choices, stale control, duplicate replies and late input failed.
  The bridge uses the shared Pi UI context and abort signals, not terminal keys. Custom dialogs still need the PC.
- R3, R6: The extended `TestOpenQuestionHandoff` passed with Go race detection. Pi received multiline edits and cancellation. The PC took control and submitted the original text.
  The first Android editor test lost its Compose screen before text replacement. Android recreated the test activity. The runner now checks for a stable display configuration.
  Android 15 passed `editMultilineQuestion` on retry with synthetic state. The test verified initial text and line breaks after replacement. The runner stopped the emulator.
- R3: Android 15 passed `answerAfterTakeover` with synthetic state. The runner stopped the emulator. The JVM test `onlyMatchingAcknowledgmentClearsDraft` passed.
  Live Android answers remain unverified. The bridge cancels a second simultaneous standard question.
- R2, R6: `TestPhoneTree` and `TestPhoneFork` passed under Go race detection with Pi 1.10.0. Navigation restored the original branch after an alternate reply and kept the Pi ID.
  The service rejected stale input. Pi rejected a fork from an inactive branch. Navigation targets completed replies only.
  Android 15 passed `forkSelectsTheEntryAndClosesOnHandoff` with synthetic branches. The test checked both action IDs and dialog closure on control loss. The runner stopped the emulator.
- R2, R6: `TestModelOptions` passed with Pi 1.10.0 and Go race detection. The provider received the new model ID. A read-only observer saw the new model and high thinking level.
  The service rejected unknown values and a model change during a reply. Android 15 passed `modelOptionsCloseOnHandoff` with synthetic state. The runner stopped the emulator.
  The tests did not cover live Android model changes or scoped defaults.
- R2, R6: `TestProjectCommands` timed out before Pi sent the ready snapshot. The retry with trust approval for the synthetic project alone passed under Go race detection.
  Pi listed an extension command, a template and a skill. The provider received both expansions. The service rejected unknown, malformed and internal fork commands.
  Production still needs PC approval for untrusted projects. The Android and service tests ran separately.
- R2, R6: Android 15 passed `selectProjectCommandBeforeSend` with a synthetic command list. Selection changed the draft. Only Send dispatched the command.
  The runner stopped the emulator.

- [x] Complete the laptop parity table. Map built-ins, slash commands, skills, templates, models, and settings.
- [x] Cover dialogs, timeouts, notifications, widgets, editor requests, and unsupported capabilities.
- [x] Test a Pi-authored control on both devices. Restore it after replacement pairing from PC-local data.
- [x] Reject scripts, malformed definitions, and unknown actions.
- [x] Record the review and any open gaps. M5 passed in `b15ab9b` for the approved scope.

## M6: Release (R1–R11)

- R1, R8, R9: The owner requested a systemd user service and one QR scan. The PC command grants one use for two minutes.
  Anyone with the QR and network access can claim the invitation. Keep the terminal private.
  The installed service uses the existing Pi and starts at login. It cannot adopt a standalone Pi process.
- The initial Go command included ignored fixture packages under `build/` without their overlays.
  All eight source packages passed race tests and vet with `./cmd/... ./internal/...`. The offline installer test passed after its fixture included `cat`.
  The actual user unit passed verification. It was active and enabled. Session listing worked. Only the Tailscale interface and address listened on port 8443.
- A synthetic terminal QR round trip passed. All seven JVM tests and the emulator `pairWithCamera` screen test passed. Lint found no errors and seven warnings.
  The local APK signer matches RC 1. Camera capture and real phone pairing remain open. The earlier workflow on main passed in 4 minutes 33 seconds.
- GitHub listed no workflow after the first tag push. I created the `v0.1.0-rc.1` prerelease with the tested Tailscale APK and checksum.
  The authenticated download matched the local candidate byte for byte. The repository now needs sign-in. I did not change its visibility.
- Version tags trigger a test prerelease with a temporary debug key. Only the publication job can write release assets.
- R2, R3, R6: `TestAndroidAnswers` passed on Android 15 with the clean Go checkout, loopback build and synthetic Pi extension.
  Android answered a confirmation, selection, text input and multiline editor request. It canceled another input and selected the test model and high thinking.
  The runner removed the tunnel and stopped the emulator. Both candidate hashes match. No product code changed since `e9ab129`.
- R1–R8: The clean Go checkout passed `TestAndroidWorkflow`, `TestAndroidHistory` and `TestAndroidButtons` with race detection and the Android 15 loopback fixture.
  Android controlled a child, returned to its parent, sent a PNG and restored both projects with the correct branch.
  The same APK used the PC button before and after revocation and replacement. The two key fingerprints differed.
  The runner checked tunnel removal after each test and stopped the emulator.
- R4, R10: The first binary restart test timed out. Pi saved the synthetic name, but local terminal clients do not receive structured name events.
  The revised test passed with the M6 Linux binary. It verified the live inventory before SIGTERM and the saved name after restart.
  Both runs resumed the same Pi ID and directory with control. This tested a service restart, not a PC reboot.
- R3, R8–R10: `TestAndroidM3` passed on loopback. `TestAndroidRecovery` stopped at `RecoveryTest.kt:78`.
  Screen sleep disconnected the app, but Android did not report a locked keyguard within the test limit.
  The emulator had its lock screen disabled. The retry enabled it with immediate lock.

  Start, resume and replacement passed. Android rejected backup. The runner restored the emulator settings, checked tunnel removal and stopped the emulator.
- R1–R3, R6, R7: Android 15 on RemotePi35 passed all 21 Compose tests with the clean APK. The runner stopped the emulator.
  The separate loopback fixture compiled. Its app source differs only in the address check. It does not prove Tailscale access.
- [Installation, recovery and removal](docs/installation.md) covers the local build. Physical steps remain unverified.
- R1, R11: Clean checkout `e9ab129` built both debug APKs offline without the Gradle build cache.
  All seven JVM tests passed without skips. `lintDebug` reported zero errors and one warning: `MissingApplicationIcon`.
  `apksigner verify --verbose` verified one v2 signer. This is a debug APK, not a store release.
  SHA-256: `7478f9889e3e054ec174914d327621494215e97dc284b44e8e8bbb7f1b3d4eec`.
- Clean checkout `e9ab129`: Go 1.27.3 on Linux built `build/m6/remote-pi` with `go build -trimpath`.
  All eight packages passed `go test -count=1 -race -tags integration -timeout 5m ./...` with the Go proxy off. `go vet -tags integration ./...` also passed.
  SHA-256: `693dd9624f32d0f0fcd8a05a4936d8eef261a8cfd0aa5cc3d248b5506ca2f6b1`.
- R9: The history check covered 84 commits through `e9ab129`. Filename and patch patterns found no private paths, logs, keys or real pairing data.
  Address and UUID matches were validation code and synthetic fixtures. Pattern checks cannot exclude all secrets. Check later commits before publication.

- [x] Verify clean builds, Go race tests, Android unit tests, lint, Compose and emulator tests. See [local evidence](docs/release-checks.md).
- [ ] Get approval for the physical test and network changes after all other checks. Test the [physical handoff](docs/pairing.md) over separate networks and check TalkBack navigation.
- [ ] Repeat handoff, child workflow, revocation, privacy, restart, and direct and relayed Tailscale checks.
- [x] Document setup, recovery, removal, and limitations. Check history for private data.
- [ ] Review all requirements with evidence. Deliver the local product and instructions. Do not publish without permission.

## Future idea: phone-aware tool results (R2, R7, R9)

- [ ] Tell the agent when the phone displays a tool result. Let the agent propose structured output for native Android components. Keep the original tool output available.
- [ ] Validate a versioned schema against a fixed set of components. Treat model output as untrusted data, never executable code. Preserve ownership checks and use plain text for unsupported results.

Owner references: [OpenAI](https://openai.com/index/gpt-6-for-everyone/) and [OpenUI](https://www.openui.com/blog/how-chatgpt-intelligent-ui-works).

## After the initial release (R12)

- [ ] Deliver a self-hosted relay that works without Tailscale. Test with Tailscale disabled.
- [ ] Verify end-to-end encryption and metadata-only retention. Prove that the relay cannot read or store conversations.
