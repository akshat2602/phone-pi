# Delivery plan

**Current state:** The owner approved M1–M6. See [TODO.md](TODO.md) for progress. R12 follows the initial release.

The [requirements](README.md#release-requirements) define scope. The [design notes](docs/design.md) explain the options and their limits.
Each milestone ends with the [review below](#milestone-review). Do not combine milestones to bypass a failed check.

## M1. Prove the laptop and child session paths

**R3, R4, R5, R6, R11.** Use a disposable project and synthetic data. No Android app, pairing, or deployment yet.

- Record the Pi version, laptop actions, extension interactions, and actual ways that Pi starts children.
- Compare a managed terminal integration with a Pi RPC process. Use two local clients before any network exposure.
- Start a reply on Linux. Transfer control during output and during a dialog. Return control without restarting Pi.
- Try local shortcuts, paste, cancellation, and a late dialog answer from the previous controller.
- Start a separate child through Pi. Verify live discovery and independent input, not just history after exit.

**Exit:** Record the selected adapter, test evidence, and a parity table with one row per laptop action or extension.
Mark each row as verified, untested, or blocked. Stop if the laptop workflow, input gate, or live child path fails.

## M2. Build the Linux session service

**R2–R6, R10, R11.** Implement the selected adapter, launcher, local control, and typed message contract. No remote listener yet.

- Register new, active, saved, and child sessions. Keep identity stable across save, rename, switch, fork, and resume.
- Route all user actions through the same control check. Include queued requests, extension actions, and pending questions.
- Cover two simultaneous takeovers, stale requests after a round trip, duplicate resume, slow readers, process exit, and service restart.
- Verify that a second session stays independent. Check branch history, project trust, missing directories, and custom session locations.

**Exit:** Run Go tests and the [race detector](https://go.dev/doc/articles/race_detector). Replay synthetic protocol fixtures and repeat M1 with real Pi.
A stale client must never change a session. No test may use a personal conversation as a fixture.

## M3. Complete one secure Android round trip

**R1–R3, R8–R11.** Build the smallest native session list and chat screen. Pair over private Tailscale HTTPS.

- Approve one phone on Linux. Reject another phone, another PC, expired invitations, replay, and unauthorized reads.
- Send a prompt from Android. Watch the reply on Linux. Take control in each direction while output continues.
- Lock the phone, interrupt the network, rotate the screen, and recreate the app. Verify state recovery without duplicate input.
- Revoke the phone during a stream. Confirm that the old connection and stored credential fail. Pair a replacement.

**Exit:** Build and test the app. Verify mutual TLS and handoff between the Android emulator and Linux.
Record any limits of the emulator and defer only tests that need a physical phone to M6.
Check test logs, storage, and backups for synthetic secrets. No public endpoint or custom relay.

## M4. Complete everyday session controls

**R1–R6, R10, R11.** Connect the Android UI to the full session registry and the verified Pi actions.

- Start, search, resume, rename, fork, and switch sessions across projects. Show live state, parent links, and saved history.
- Send text and attachments. Render streaming messages, tool calls, results, errors, cancellation, steering, and queues.
- From the phone, ask Pi to start a subtask. Open the child before it finishes. Send input and return to the parent.
- Test independent ownership, disconnects during tool output, long transcripts, large text, and TalkBack navigation.

**Exit:** Complete the parent and child workflow without PC input after pairing. Compare each result with the laptop baseline.

## M5. Close command and extension gaps

**R2, R3, R6–R8, R11.** Complete the M1 parity table. Do not build a general plugin runtime.

- Discover commands, templates, and skills. Map built-ins to equivalent actions. Test model selection, thinking levels, settings, and branch navigation.
- Render dialogs, editor requests, notifications, status, and widgets. Test timeout, cancellation, and takeover with an open question.
- Ask Pi to add a PC-side action and a native control. Use it on both devices. Pair a replacement phone without rebuilding the app.
- Reject malformed definitions and unknown actions. Identify unsupported terminal features by name. Never silently send them to the model.

**Exit:** Verify each parity row or record the owner's explicit decision about the gap. A missing feature does not pass by default.

## M6. Verify the release

**R1–R11.** Release verification, including the owner-approved QR pairing and systemd changes and the [approved native Android integration](docs/android-design-language.md). Build from a clean checkout. Repeat the full paired-device scenario and negative security tests.

- Verify the [Android workflows and regressions](docs/android-workflow-audit.md) and compare actual app captures with the approved reference. Check the production APK’s fonts and notices. Approval of the screens does not verify the integrated app.
- Run Go tests with race detection, Android unit tests, lint, Compose tests, and device tests. Record versions and results.
- Complete the [physical trial gate](docs/release-checks.md#physical-trial-gate) after all other checks.
- Document installation, launch, pairing, recovery, removal, and known limits. Check Git history for sensitive data before publication.

**Exit:** Each requirement has evidence. The owner must approve scope changes, license choice, and publication separately.

## Milestone review

Before each milestone, record the starting commit, target IDs, and exclusions. After it, compare the complete diff with that baseline.
Append a review to this file in a separate commit. Report it to the owner before the next milestone.

| Review item | What to record |
| --- | --- |
| Scope | Milestone, base and final implementation commits, changed behavior, and the requirement ID for each change. |
| Evidence | Test commands, device and Pi versions, outcomes, and checks not run. Use synthetic or redacted examples. |
| Coverage | Status for every R1–R11: verified, partial, failed, or not tested. Link each verified result to evidence. |
| Drift | List unrelated changes, new dependencies, regressions, and unresolved parity gaps. Explain removal or owner approval. |
| Decision | Pass or stop, reason, and next allowed step. Future milestones can remain untested. |

Stop for an unmet exit check, a regression, or an unapproved scope change. Do not weaken a requirement to pass a review.
Record approved scope changes in the requirements before implementation. Keep the original decision in Git history.

## M1 review: pass for feasibility

**Scope:** `4ed4548..a91e4af`. The Go gate covers R3. The two-client tests and Pi extension cover R3–R6 and R11.
See the [parity record](docs/parity.md). No app, remote listener, or product deployment entered this milestone.

**Evidence:** Linux, Go 1.27.3, Pi 1.10.0. The tests used private temporary directories and a loopback mock provider.
Run `go test -race -count=100 ./internal/control` and `go test -tags integration -count=5 -race -timeout 80s ./...`. Both passed.

- A real terminal session continued its reply through takeover. The old lease could not interrupt, paste, change the model, quit, or answer a dialog.
- A second handoff let the laptop answer the open question. A custom terminal panel accepted input. RPC reported the dialog but returned no panel result.
- A Pi command requested a separate task. The test host started a distinct Pi session. The parent accepted input during child output.
- The child accepted cancellation and a new prompt before exit. This proves the managed path, not arbitrary third-party child support.

**Coverage:** R3, R4, R5, R6, and R11 are partial. R1, R2, R7, R8, R9, and R10 are not tested at product level.

**Decision:** Use a service-owned pseudo-terminal for Linux and a small Pi extension for structured phone events. Keep raw keys local.
RPC alone loses custom laptop UI. A prompt notification alone lacks the full dialog content. Test structured dialog support separately.

Use `github.com/creack/pty` for the Linux terminal. No other Go dependency entered M1. No scope changes.

**Next:** M2 can start. Replace the test host with a service, enforce control at its input boundary, and automate child registration.

## M2 review: pass for the Linux service

**Scope:** `540c2f3..e9e2cd1`. The launcher, terminal transport, and client cover R3 and R6.
The registry, saved-session scan, and Pi bridge cover R2–R5 and R10. The message types and Go implementation cover R11.
Only the Pi integration and its test fixture use TypeScript. No remote listener, installation, or deployment entered M2.

**Evidence:** Linux, Go 1.27.3, Pi 1.10.0. Module verification, `go vet -tags integration ./...`, and the CLI build passed.
All seven Go packages passed `go test -race -tags integration -count=5 -timeout 110s ./...`.

- The CLI used a real terminal and a private socket. A second local test connection took control and returned it.
- Pi kept its live reply through a disconnect. The new connection saw the partial text without control. The child accepted independent input.
- A saved branch resumed in its original directory. Duplicate resume and missing directories failed. The trust prompt appeared.
- The tests covered concurrent takeover, stale dialog replies, slow subscribers, process exit, inherited locks, and service restart.
- Review found four issues. Regression tests cover delayed prompts, replaced files, redraw after attach, and final output before stream closure.

**Coverage:** R2–R6, R10, and R11 are partial. R1, R7, R8, and R9 are not tested at product level.
Only managed launches enforce exclusive control. Restart does not continue an interrupted tool. The tests did not use a physical phone.

**Drift:** The terminal client uses `x/term` and `x/sys` for Linux terminal state and input. No unrelated features entered the diff.
The M1 terminal decision remains in force. Native answers to arbitrary extension questions remain an M5 check.

**Next:** Start M3 with private pairing and a native client. Get permission before installing tools or changing network access.

## M3 review: pass for emulator handoff

**Scope:** `5ba0a0f..475d4fa`. The Kotlin app adds a native session list, chat and control transfer (R1–R3, R11).
Go and Android add mutual TLS, pairing, revocation and recovery (R8–R10).

**Evidence:** Linux, Go 1.27.3, Pi 1.10.0, Android 15 x86_64 emulator, JDK 17 and Gradle 8.11.1.
See the [historical tracker](TODO.md#history) for test counts and fixes.

- Go race tests (`go test -race -tags integration ./...`) covered replay, expiry, access before approval, second devices and revocation.
- The debug build, protocol tests and two Compose tests passed. Lint had warnings but no errors.
- Disposable tests (`TestAndroidM3`, `TestAndroidRecovery`) used a loopback address check instead of the Tailscale address check.
  A local ADB tunnel carried mutual TLS to the Go service with a real Pi process and synthetic provider.
  The tests used the app model, not automated taps for the entire workflow.
- Android sent a prompt, transferred control both ways and recovered one complete reply.
  Rotation, screen lock, a lost stream and a fresh process did not duplicate the prompt.
  After a forced stop, the test reopened the session from the list.
- The PC denied the revoked key. Android deleted it and paired a different key.
  The emulator rejected local backup (`bmgr backupnow dev.remotepi`).
  App storage and log scans found no test prompt or invitation token.

**Coverage:** R1–R6 and R8–R11 are partial. R7 has no product test.
The emulator does not prove a physical handoff, a second handset, vendor backups or private Tailscale routes.

**Drift:** Go now needs 1.26 for `github.com/coder/websocket`.
Android adds Compose, Material 3, lifecycle support, serialization and OkHttp. No unrelated product changes.

**Decision:** M3 passes under the owner decision in `475d4fa`. Start M4.
Keep physical phone and separate network checks open for the final proof of concept in M6.

## M4 review: pass for emulator session workflows

**Scope:** The review covered `d608d20..0fd877f`. Product changes end at `afc7034`. The last Compose test is in `19ed742`.

**Evidence:** Linux ran Pi 1.10.0 with synthetic projects and a test provider. Android 15 ran on RemotePi35.
The live tests used mutual TLS and a disposable loopback address check. They did not test Tailscale.

- R1, R4: `TestAndroidHistory` passed under `go test -race -tags integration` with a local test overlay.
  Android resumed two projects, matched the second Pi ID and directory, excluded the abandoned branch and renamed the second session.
- R4: The first run verified the fork before an ambiguous search match. A later run missed the rename field.
  The final test selected the saved row and waited for the dialog. The runner removed the tunnel and stopped the emulator.
- R2, R3, R5: `TestAndroidWorkflow` passed without PC input after pairing. Android opened the active child, took control, canceled output and sent another prompt.
  It returned to the original parent without control. The provider received the PNG from the system picker.
- R2–R6, R10: Focused `go test -race -tags integration` checks in `internal/service` passed.
  `TestChildLinks` rejected stale control. `TestReconnectDuringToolOutput` restored partial output without control and received the complete result.
  `TestPhoneToolResults` covered success and failure. `TestBusyInput` verified Steer and Queue.
- R2, R4, R6: Against the [laptop baseline](docs/parity.md), Rename kept the Pi ID and Fork retained selected history under a new ID.
  See `TestPhoneRename`, `TestPhoneFork` and `TestImagePrompt`. One regular prompt accepts one PNG or JPEG up to 4 MiB and 16 megapixels.
- R1, R3: Android instrumentation passed for 2,000 messages, 200% text, accessibility labels and dialog closure on control loss.
  The emulator lacks TalkBack. Check spoken navigation on the final phone.

**Coverage:** R5 passed for the emulator workflow. R11 passed source review. Only the Pi bridge uses TypeScript.
R1–R4, R6 and R10 remain partial for release. M4 did not test R7 or repeat R8 and R9 security checks.

**Drift:** No new dependencies, unrelated product changes or known regressions. The cause of the earlier dialog failure remains uncertain.
Native extension questions, model controls and full command parity remain open for M5.

**Decision:** M4 passes the parent and child exit check. Start M5. Keep physical and network checks in M6.

## M5 review: Pass for the approved parity scope

**Scope:** `9b806b7..0690bf0`. Product changes ended at `82dc2e9`. The last integration test change was `2acd6c0`.
The 16 files cover the Pi bridge, service, wire types, Compose client, tests, tracker and [parity table](docs/parity.md).

**Evidence:** See the [historical tracker](TODO.md#history) for focused runs and retries.
The service tests used `go test -race -tags integration -run <test> ./internal/service` with Pi 1.10.0 and synthetic data.
Android 15 ran Compose tests via `adb shell am instrument` on RemotePi35.

- R2, R3 partial: `TestOpenQuestionHandoff` covered takeover, deadlines, cancellation and multiline answers. `TestDialogBoundaries` checked overlapping questions and custom dialogs.
  `answerAfterTakeover` and `editMultilineQuestion` used synthetic state. They did not test live Android answers.
- R6 verified for the approved milestone scope: `TestProjectCommands`, `TestModelOptions`, `TestSessionDetails` and `TestPhoneTree` covered discovery, expansion, model controls, settings and branch navigation.
  `TestCloneAndReload`, `TestPhoneCompaction` and `TestResumeBranch` checked session actions. `copyOnlyCompletedReplies` checked clip metadata, not system paste.
- R7 verified on the emulator: `TestExtensionPanels` and `TestExtensionButton` covered updates, registered commands and invalid definitions.
  `TestAndroidButtons` used the same APK and PC definition before and after replacement pairing. The test used a disposable loopback build with mutual TLS.
- R8 partial: the replacement used a new key on the same emulator. R11 verified by source review. The TypeScript changes implement Pi integration and its fixture.
- R1, R4, R5, R9 and R10 had no separate M5 acceptance run. M6 must check the complete product.

**Drift:** No new dependency, unrelated change or known regression. The owner accepted the PC-only actions in `b756f8e` and `0690bf0` for this release.
Installed resource rows cover discovery, not execution of every third-party workflow. Tests did not cover early startup notices or transfer of unsent editor text.

**Decision:** M5 passes. Start M6 with clean local builds. Keep the physical phone and separate networks for the final trial after approval.
