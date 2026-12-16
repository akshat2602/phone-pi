# M6 local verification

The target is one Android app and one Linux service for R1–R11. This record does not approve release or publication.
See [installation and removal](installation.md), [build hashes](../TODO.md#m6-release-r1r11) and [PC-only actions](parity.md#initial-release-decisions).

## Candidate and checks

The clean Git checkout was `e9ab129`. Go 1.27.3 built the Linux executable. Pi 1.10.0 used synthetic projects and a mock provider.

```sh
go build -trimpath -o ../remote-pi ./cmd/remote-pi
go test -count=1 -race -tags integration -timeout 5m ./...
go vet -tags integration ./...
```

All eight packages passed. The service restart check used the executable, private runtime storage and synthetic saved history.
It checked the live name, stopped the service with SIGTERM and resumed the same Pi ID and directory after restart.

The Android build used JDK 17, Gradle 8.11.1 and SDK 35 from `build/android-tools/`.

```sh
gradle --offline --max-workers=2 --no-build-cache -p android clean :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
apksigner verify --verbose android/app/build/outputs/apk/debug/app-debug.apk
```

Seven unit tests passed without skips. Lint reported one warning for the missing application icon and no errors. The debug APK passed v2 signature verification.
All 21 `ScreensTest` cases passed on RemotePi35 with Android 15 and the unmodified app.

The live checks below used a separate app build. Only its address check changed to accept loopback instead of Tailscale.
Disposable Go overlays connected the emulator through temporary ADB tunnels with mutual TLS. They are not part of the checked-in test suite.

## Requirement evidence

| ID | Local evidence | Remaining check or limit |
| --- | --- | --- |
| R1 | Compose and Material 3 screens, long transcript and large text tests | Physical TalkBack navigation |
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

## Physical trial gate

Wait for separate permission before device access, installation, network changes or a PC restart. Use only synthetic content.
Follow the [pairing procedure](pairing.md). Keep the QR code private. The first valid scan grants access. Never record an invitation or a real session in a test report.

- Verify the actual APK hash. Test the phone and PC on different networks without an ADB tunnel.
- Check the active path with `tailscale status` during traffic. Record only the path type and outcome, not peer details.
- Verify a direct path and a relay path separately. A successful connection alone does not prove either path.
- Check TalkBack, handoff during output, stale input rejection, child control, interruption, recovery and duplicate prompts.
- Test revocation during a stream and rejection of the old key. Pair a replacement and use the same PC button.
- Check backup and log privacy. Verify saved history after a PC restart. Remove temporary access and test data.

M6 still needs the physical results, final review and owner delivery. R12 is outside this release.
