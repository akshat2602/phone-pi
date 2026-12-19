# M6 verification

This record covers [R1–R11](../README.md#release-requirements). The results below apply to their named candidates or integration snapshots; they do not establish acceptance of the [approved Android integration](android-design-language.md). Test results and screen approval do not approve release or publication. **M6 remains open.** See the [work tracker](../TODO.md) for what's next.

## Private backup and redistribution boundary

The owner approved a normal push to the existing private repository and the same-owner private RC 7 only. Sharing with others remains blocked pending the R1/R11 brand and logo rights review, including the 190 Material Design Icons brand glyphs. This is not public clearance or a legal opinion.

## Private Android RC 7

- **Git and access (R9, R11):** Reviewed the two integration commits; the second (`389bf98`) changed 32 paths, including 20 standalone preview deletions. Checked 195 local links, 105 fragments and all 61 interaction IDs. Before the push and again before release, verified the expected private repository and owner/admin. No other collaborators, invitations, forks, hooks or deploy keys were listed; installed apps were not covered.
- **Candidate (R1–R11):** A clean checkout of `389bf98beb3e61a55b13ae0438db6e13786521d1` assembled `dev.remotepi` (`versionCode 7`, `versionName 0.1.0`). The v2 signature verified and the signer matched RC 5 and local RC 6. All 3 pinned fonts and 19 notices matched. Lint reported 0 errors and 2 prior warnings (`MissingApplicationIcon` and `GradleDependency`). All 54 JVM tests and 72 ordinary Android 15 tests passed; 2 opt-in Gallery skips are not passes. Operator-triggered Gallery runs are recorded under [integration snapshot results](#integration-snapshot-results-r1r11).
- **Upgrade (R8):** RC 5 → 7 and local RC 6 → 7 each retained a synthetic file marker in app-private storage. In a separate probe Android refused independently signed instrumentation; the refusal was not bypassed. This did not verify Keystore key usability, real pairing retention or broader saved-state retention.
- **Privacy triage (R9, R11):** No material finding in the staged changes, 25 outgoing commits or candidate artifacts. Four scanner matches on two OkHttp 4.12.0 public-suffix resources matched the cached dependency and both prior APKs byte for byte. This was not an exhaustive scan.
- **Push and download (R8, R11):** Verified the normal `main` push and the owner-only, non-latest [private prerelease `android-rc.7`](https://github.com/akshat2602/phone-pi/releases/tag/android-rc.7) at the tested commit. The only uploaded assets were `remote-pi-debug.apk` and `SHA256SUMS`; both downloads matched the tested files byte for byte, and checksum and signer verification passed. APK SHA-256: `36f7049900ab82bef24038358a824a0d33ddd9ab6dd0af165e4ae1e613536333`. No legacy RC 6 release or shared distribution.

## Clean-checkout baseline

The rewrite Go baseline passed offline on clean `1f400c3`: `go build -trimpath`, `go test -race -tags integration -count=1 -timeout 5m ./...` (all eight packages), and `go vet -tags integration ./...`. No Go changes were made in the rewrite.

The clean Git checkout was `e9ab129`. Go 1.27.3 built the Linux executable. Pi 1.10.0 used synthetic projects and a mock provider.

```sh
go build -trimpath -o ../remote-pi ./cmd/remote-pi
go test -count=1 -race -tags integration -timeout 5m ./...
go vet -tags integration ./...
```

All eight packages passed. The executable SHA-256 was `693dd9624f32d0f0fcd8a05a4936d8eef261a8cfd0aa5cc3d248b5506ca2f6b1`.
The restart test checked the live name, stopped the service with SIGTERM and resumed the same Pi ID and directory with synthetic saved history. It did not reboot the PC.

The Android build used JDK 17, Gradle 8.11.1 and SDK 35 from `build/android-tools/`.

```sh
gradle --offline --max-workers=2 --no-build-cache -p android clean :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
apksigner verify --verbose android/app/build/outputs/apk/debug/app-debug.apk
```

Seven unit tests passed without skips. Lint reported one warning for the missing application icon and no errors. The debug APK passed v2 signature verification. Its SHA-256 was `7478f9889e3e054ec174914d327621494215e97dc284b44e8e8bbb7f1b3d4eec`.
All 21 `ScreensTest` cases passed on RemotePi35 with Android 15 and the unmodified app.

The live baseline checks in the requirement table used a separate app build. Only its address check changed to accept loopback instead of Tailscale.
Disposable Go overlays connected the emulator through temporary ADB tunnels with mutual TLS. They are not part of the checked-in test suite.

## Later candidates and spot checks

An earlier isolated Linux check found that a failed service-manager query could let the installer overwrite the synthetic binary and unit before `daemon-reload` failed. The regression reproduced on `389bf98`; the Linux fix is separate from Android RC 7. The corrected installer proceeds only on confirmed inactive or absent status. With Go 1.26.1 in Bubblewrap and stub `systemctl`, `sh tests/install.sh BINARY` passed all seven unsafe cases without changing either file or attempting build, reload or enable, including when a failed query printed safe-looking output. All three success cases, including reversed property order, and the offline CLI guards passed. A separate smoke check with the real Go CLI passed installation, launch and locking, active-upgrade refusal, offline errors, synthetic inventory retention after relaunch, and removal that preserved history and the project. Neither check accessed the real systemd manager, PC service or Tailscale.

- **QR RC 4:** Eight JVM and 28 emulator tests passed, including upgrade from RC 3. Go pairing and command race tests, the offline installer test and QR rendering checks passed. Lint reported seven warnings and no errors. In the earlier RC 3 phone attempt, a missing tailnet rule blocked TCP 8443. The owner changed the test policy; the installer only prints guidance.
- **Sync:** At `282da91`, Android build, lint, 13 JVM and 28 emulator tests passed. Go race tests and vet passed for all eight packages after the sync merge, including parent view and launch receipt coverage. Later runs passed 29 emulator tests, then 15 JVM and 30 emulator tests. See the [historical tracker](../TODO.md#history) for test details.
- **[Android RC 5](https://github.com/akshat2602/phone-pi/releases/tag/android-rc.5)** (`7088689`, private prerelease): Offline build, 15 JVM tests, 30 emulator tests and upgrade from RC 4 passed. All eight Go packages passed race tests and vet; lint had one warning and no errors. The APK used the RC 4 signer. The downloaded APK and checksum matched the tested files byte for byte. APK SHA-256: `5398459df90d285b4bfc4f27c5ee33287e81f4be47bea1fe95c69a70e3866310`.
- **RC 5 service restart:** The approved restart stopped three idle Pi sessions and left pairing intact. The running executable matched the RC 5 build. The owner sent a phone message and confirmed the command result display; child navigation was not verified.
- **Local RC 6** (`f114e40`): Successful `say` results appear as assistant replies; errors stay visible. Upgrade from RC 5, 16 JVM tests and 30 emulator tests passed. Both themes and the APK signer were checked. Live phone replies remain unverified.

## Integrated Android checks

The earlier `TestAndroidStream` ran before rotation, prose-spacing and pressure corrections. Android displayed `one` while the provider held the final chunk. It still showed `one` after a read-only reconnect under PC control, then displayed `onetwo` without resending. The provider received one request. After the reply completed, the phone explicitly took control, and the PC observed the change.

The later `TestAndroidToolEvents` ran after compact intervention changes. Android showed real Bash activity and a deliberate missing-file failure. A same-view watch reconnect restored progress without takeover; there was one user prompt, Complete/Failed appeared before intentional disclosure, and URL/question output was inert. The test removed its temporary ADB tunnel afterward.

Both checks used installed Pi, a synthetic project/provider, disposable Android 15, mTLS and one guard substitution to loopback. Neither used Tailscale, an actual QR scanner, a real provider, live `say`, a physical trial or a release artifact. Neither verifies the final app.

**Offline exit and local Forget PC (R4, R8, R10).** `TestAndroidOfflineExitForget` and `OfflineExitForgetTest.offlineExitReturnsToSavedSessionsAndForgetIsLocal` passed with Pi 1.10.0, an isolated Android 15 emulator and a synthetic provider. The only product change was a loopback address-guard substitution on the pre-dialog snapshot. A disposable invitation bypassed the scanner; the paired connection used mutual TLS. After Android stopped, a local fixture sent `wire.Stop` and observed Pi exit. The app showed the offline draft, then the rejected rewatch and fresh saved list. Android sent only List, Start, Prompt, Watch, List: one prompt and no takeover. Cancel retained the local record and Keystore alias; confirmed Forget removed the record, its sidecars and the alias. The PC registration still blocked a new invitation after reopening. The temporary reverse tunnel was removed.

**Supplemental workflows (R1, R4, R6, R10).** Six scratch Compose cases passed against pre-dialog screens with injected state: clearing search restored the rows and an offline row could not open; manual project entry emitted Start only on submit; Thinking changed only after options returned; settings and usage stayed read-only; the offline tool showed Last update; and long output paged both ways. Five passed initially. The single retry passed after narrowing an ambiguous row selector only. These are UI assertions and callbacks, not service requests or verification of a dialog change or the final app.

### Integration snapshot results (R1–R11)

- **Offline compile after the dialog correction** (`build/android-verify-compile.L9cI9B`): both debug APKs built; all 54 JVM tests across 12 suites passed with no skips. Lint reported 0 errors and the same 2 warnings: `MissingApplicationIcon` and `GradleDependency` for a newer AndroidX test runner. Debug APK v2 verification passed with one disposable signer; all 3 pinned font faces and 19 notices matched byte for byte. This does not verify the RC signer or an upgrade.
- **Ordinary Android 15 run after the dialog correction** (`build/android-verify-test.VdykDK`): 72 passes, including both `DialogContentDimTest` cases, 0 failures and 2 opt-in Gallery skips. The pre-dialog compile (`build/android-verify-compile.qzB8X6`) also passed all 54 JVM tests; the earlier ordinary run (`build/android-verify-test.q3B8KM`) passed 70 cases, including the rejected-rewatch and expanded `say` cases below.
- **Opt-in gallery** (`build/android-verify-gallery.ALcv43`, before the revised offline-exit and `say` tests): 7 passing runs and 41 captures: all 14 scenes in both gesture themes, light three-button Writing, and 12 keyboard-pressure frames. Visual review of all four chooser-open frames confirmed the draft, partial reply and actions remained visible at 320 × 640 dp and 200% text with LatinIME in both themes and navigation modes. The transcript measured 127 dp; Stop was 48 × 48 dp and Steer and Queue were each 118 × 69 dp, with 4 dp gaps. With injected session state, each action produced one UI callback, not a service request. Back closed the choices and keyboard without an action callback, leaving the draft and conversation in place.
- **Opt-in gallery after the shared dialog correction** (`build/android-verify-gallery.kwk9NV`): all 7 runs passed with 41 captures and the same keyboard-pressure geometry. Visual review checked all 11 comparison sheets against the approved `005a4c9` reference, including four pressure triptychs, and found no new overlap or blank frame. Compared with `ALcv43`, 37 of 41 cropped app bodies matched exactly. Two differed by one channel level, and two dark post-Back captures differed only in the 6 × 98 px caret.

The galleries and ordinary Compose regressions use injected state or frames, not a live PC connection, scanner or physical device.

**Targeted Android 15 checks (R1, R2, R5, R8, R10).** All three selected tests passed in `evidence.UdafMK`, using matching production sources with scratch instrumentation:

- Real unpaired `MainActivity` at 360 dp in dark gesture mode retained `FLAG_SECURE` and had both light system-bar appearance flags (`APPEARANCE_LIGHT_STATUS_BARS` and `APPEARANCE_LIGHT_NAVIGATION_BARS`) false at first app draw, the frame-commit callback and after settling. The enabled Scan QR code button was visible. This checks window requests, not SystemUI pixels or transient gesture-pill contrast.
- At normal text size with all three system animation scales set to zero, an injected live reply fit within the transcript with a 36 px paragraph gap. This checks Compose layout, not rendered motion or 200% text.
- Three sequential hardware Back events closed the real LatinIME, then the model picker, then returned to the linked parent. The child and its control remained unchanged through the first two events; only the expected child-open and parent-open callbacks were emitted. This used injected watch frames, not a live PC request or a predictive Back gesture.

### Ranked workflow risks

The gallery covers keyboard pressure (risk 1). The other results below correspond to the [ranked risks in the workflow audit](android-workflow-audit.md#ranked-risks-and-required-checks).

- **2 · Failed navigation (R3, R5):** Rejected watches in both directions kept the original draft and control through refresh and a late snapshot; Stop and Release still produced UI callbacks. All 17 linked-navigation recreation cases passed (6 with a retained session, 11 with a delayed watch). Eligible links restored the Back path without restoring control; retry and stale or replaced identity cases preserved that boundary. This is Compose saved-state and reducer coverage, not full process-death evidence.
- **3 · Changed work (R4, R10):** Disposable `TestAndroidIdentity` passed on the app before the later navigation correction. Installed Pi 1.10.0 with a synthetic provider performed real Fork, Reload and Tree actions while the Android 15 app was disconnected by backgrounding. A temporary address-guard substitution allowed isolated mutual TLS over ADB loopback. Fork kept the live ID but changed the Pi ID; Tree changed the view ID. Both displayed change notices and did not transfer unsent text or PNG. Same-view Reload retained both. Exactly 3 seed prompts, 3 read-only rewatches under PC control and 2 explicit phone takes occurred, with no resend or automatic takeover. That run did not exercise offline exit, lost receipts, the system picker, a real provider or production networking. Separately, `ScreensTest.rejectedAutomaticWatchAfterOfflineExitReturnsToSessions` passed with injected frames: the cached partial stayed non-live, the rejected rewatch returned to Sessions, and a late snapshot was ignored without a send or takeover.
- **4 · Uncertain delivery (R2, R10):** `ScreensTest.interruptedSendKeepsTheDraftWithItsSession` passed with injected frames: same-view reconnect and Back/reopen retained the text, PNG and warning without resending; a changed view cleared them. `AttachmentPickerTest` covered same-draft and stale picker-result callbacks, not a live lost receipt.
- **5 · Stale live reply (R2, R10):** The ordinary run passed injected-frame checks for fresh versus cached replies, reset before idle, a new busy turn and partial output on exit. The defensive idle-without-reset case kept the partial non-live; no supported source of that ordering was found in Pi 1.10.0. The expanded `ScreensTest.completedSayResultRendersAsReply` hid active arguments and updates, rendered the completed result as a reply, and showed Failed before disclosing inert error text. Separately, disposable Go overlay `TestPiCancellationResetsDeltaBeforeIdle` passed on clean `1f400c3` with installed Pi 1.10.0 and a delayed synthetic provider. Real abort emitted a reset before idle; the next live delta and rewatch carried no stale text, and control did not change. The overlay did not run Android or verify an unsupported idle-without-reset sequence. Real-provider streaming and live `say` remain unverified.
- **6 · Forget PC contrast (R1, R8):** `RemoteThemeTest.forgetPcColorsMeetTextContrast` passed the ≥4.5:1 theme text check in both themes. Separately, `android-verify-nav-content.vDRWNn` captured 24 synthetic Android 15 frames on the exact production content-scrim code across eight configurations (both themes and navigation modes, at 360 dp/normal and 320 dp/200% text). With Forget open, navigation contrast was 5.56–14.30:1, including 9.33:1 in light three-button mode versus the earlier 1.63:1 baseline. Status contrast was 5.56:1 light and 16.73:1 dark. The 60% dim stayed on the content, and sampled colors returned to baseline on dismissal. These pixels came from a synthetic host, not a secure production launch. In the corrected ordinary run, Forget, Rename, Quit and the image picker error stayed secure without native dimming; the nonhost fallback stayed secure with native dimming. Rename dismissed with hardware Back after platform input settled, not during rapid input or a Back gesture.

These are snapshot results, not final release verification. The checked-in harness requires Bubblewrap and cached JDK 17, Gradle 8.11.1 with dependencies, and Android SDK 35 with build-tools 35.0.0 under `build/android-tools/`. `compile` uses `unzip` for packaging checks. `test` and `gallery` also need `flock`, `/dev/kvm`, and cached ADB, emulator, Android 15 x86_64 system image and `RemotePi35` AVD configuration. `gallery` also needs ImageMagick `identify`.

Run from the checkout root:

```sh
sh android/verify-android.sh compile
mkdir -p build && touch build/emulator.lock
sh android/verify-android.sh test
sh android/verify-android.sh gallery
```

Before the physical trial, use the tested RC 7 artifact or build and lint a replacement offline and repeat JVM and emulator checks affected by changes. Finish the [workflow checklist](android-workflow-audit.md), using synthetic actual-app captures in both themes against the [approved reference](android-design-language.md#capture-reference-and-limits). Verify packaged notices for any replacement artifact; redistribution rights remain a separate gate. Repeat delayed synthetic replies, reconnect without duplicate sends or takeover, and Linux–Android handoff during output. Record the result and what was not exercised; isolated render checks do not count as runtime tests.

## Requirement evidence

| ID | Local evidence | Remaining check or limit |
| --- | --- | --- |
| R1 | Compose and Material 3 screens, long transcript and large text tests | Emulator and static accessibility checks remain required. Physical accessibility checks are deferred (see below). |
| R2 | `TestAndroidWorkflow`, `TestAndroidAnswers`, `TestBusyInput`, `TestImagePrompt`, `TestPhoneToolResults`; [one-off synthetic stream](agent-interface-research.md#direct-observations--android-15-emulator) | One PNG or JPEG per regular prompt. Real-provider streaming and live `say` remain unverified. |
| R3 | `TestAndroidM3`, `TestSimultaneousTakeover`, `TestDelayedPromptCannotCrossSessions` | Physical handoff on separate networks |
| R4 | `TestAndroidHistory`, `TestResumeBranch`, `TestPhoneTree`, `TestPhoneFork` and service restart | Saved history cannot restore a live process |
| R5 | `TestAndroidWorkflow` and `TestChildLinks` | Repeat on the phone |
| R6 | `TestAndroidAnswers`, `TestProjectCommands`, `TestModelOptions`, `TestCloneAndReload`, `TestPhoneCompaction` and the parity table | Approved PC-only actions remain on Linux |
| R7 | `TestExtensionButton`, `TestExtensionPanels` and `TestAndroidButtons` | Same emulator with a new key, not a second handset |
| R8 | `TestPair`, `TestPairedStream`, `TestAndroidRecovery` and `TestAndroidButtons` | Physical approval, second-pair rejection, revocation and replacement |
| R9 | `TestPrivateAddress`, synthetic app storage and log checks, Android backup rejection and Git history scan | Vendor backup and actual direct and relay paths |
| R10 | `TestAndroidRecovery`, `TestReconnectDuringToolOutput` and binary restart | Physical network changes and PC restart |
| R11 | Kotlin app, Go service and Pi integration with TypeScript fixtures | No Python or other target platform |

**R1 future work:** The owner deferred physical-device accessibility and TalkBack navigation tests, including during handoff while output streams. These tests remain unverified and do not block M6.

## Physical trial gate

Finish local checks and get the [required permissions](../GOAL.md#permissions) before starting. Use synthetic content and follow the [pairing and revocation checks](pairing.md). Never record an invitation or a real session in a test report.

- Verify the actual APK hash. Test the phone and PC on different networks without an ADB tunnel.
- Check the active path with `tailscale status` during traffic. Record only the path type and outcome, not peer details.
- Verify a direct path and a relay path separately. A successful connection alone does not prove either path.
- Check handoff during output, exclusive control, stale input rejection, child control, live `say` replies, interruption, recovery and duplicate prompts.
- Reject a second active pair. Test revocation during a stream and rejection of the old key. Pair a replacement and use the same PC button.
- Check backup and log privacy. Verify saved history after a PC restart. Remove temporary access and test data.
