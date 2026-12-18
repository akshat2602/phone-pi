# M6 verification

This record covers [R1–R11](../README.md#release-requirements). Test results do not approve release or publication. See the [work tracker](../TODO.md) for what's next.

## Clean-checkout baseline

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

- **QR RC 4:** Eight JVM and 28 emulator tests passed, including upgrade from RC 3. Go pairing and command race tests, the offline installer test and QR rendering checks passed. Lint reported seven warnings and no errors. In the earlier RC 3 phone attempt, a missing tailnet rule blocked TCP 8443. The owner changed the test policy; the installer only prints guidance.
- **Sync and UI:** At `282da91`, Android build, lint, 13 JVM and 28 emulator tests passed. Go race tests and vet passed for all eight packages after the sync merge, including parent view and launch receipt coverage. Typography and tool-card runs passed 29 emulator tests; the navigation run passed 15 JVM and 30 emulator tests. See the [historical tracker](../TODO.md#history) for retries and visual checks.
- **[Android RC 5](https://github.com/akshat2602/phone-pi/releases/tag/android-rc.5)** (`7088689`, private prerelease): Offline build, 15 JVM tests, 30 emulator tests and upgrade from RC 4 passed. All eight Go packages passed race tests and vet; lint had one warning and no errors. The APK used the RC 4 signer. The downloaded APK and checksum matched the tested files byte for byte. APK SHA-256: `5398459df90d285b4bfc4f27c5ee33287e81f4be47bea1fe95c69a70e3866310`.
- **RC 5 service restart:** The approved restart stopped three idle Pi sessions and left pairing intact. The running executable matched the RC 5 build. The owner sent a phone message and confirmed the command card; child navigation was not verified.
- **Local RC 6** (`f114e40`): Successful `say` results appear as assistant replies; errors stay visible. Upgrade from RC 5, 16 JVM tests and 30 emulator tests passed. Both themes and the APK signer were checked. Live phone replies remain unverified.

## Requirement evidence

| ID | Local evidence | Remaining check or limit |
| --- | --- | --- |
| R1 | Compose and Material 3 screens, long transcript and large text tests | Emulator and static accessibility checks remain required. Physical accessibility checks are deferred (see below). |
| R2 | `TestAndroidWorkflow`, `TestAndroidAnswers`, `TestBusyInput`, `TestImagePrompt`, `TestPhoneToolResults` | One PNG or JPEG per regular prompt |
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
