# Private pairing test

**Physical phone verification remains open.** These are test steps, not release instructions. Use a disposable Linux project and synthetic messages.
Do not pair an untrusted phone. A paired device can control Pi with the permissions of the Linux account.

## Prerequisites

- Linux with a `tailscale0` interface, Pi, and the [local launcher](linux.md).
- Android 10 or later with Tailscale. Check [Tailscale access to TCP port 8443](installation.md#tailscale-access).
- JDK 17, Gradle 8.11.1, Android SDK 35, and an authorized Android test device for device tests.

## Build checks

From the repository root:

```sh
go test -race -tags integration ./...
go build -o build/remote-pi ./cmd/remote-pi
cd android
gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
gradle :app:connectedDebugAndroidTest
```

The expected debug APK path is `android/app/build/outputs/apk/debug/app-debug.apk`.
The Go test uses a synthetic client on loopback. It does not test Android Keystore or an actual Tailscale connection.

## Pair

1. Run `remote-pi pair` in a private terminal. This command approves the first valid scan for two minutes.
2. Select **Scan QR code** in Remote Pi on your phone. Scan the entire code.

If the code wraps, reduce the terminal font size and run the command again. A new code cancels the old code.
Anyone who can reach the service and copy the code can claim the pair. Keep the screen private.

Do not share the invitation in a bug report, screenshot, shell command, or public clipboard.
The PC retains its private identity and the approved phone key hash in the user configuration directory.
The app stores the PC certificate and address outside Android backup storage. The phone private key belongs to Android Keystore.

## Verify and revoke

- Start a session in a trusted test project. Send an ordinary prompt. Switch control between the app and a local client during the reply.
- Try old input after takeover. Check that the other device cannot change the session.
- Rotate and lock the phone. Change from Wi-Fi to mobile data. Verify that the reply continues and the app does not submit the prompt again.
- Interrupt the connection after approval. Select **Reconnect** to check access with the same key.
- If the PC denies access, revoke the pair on Linux. Select **Forget PC** and request a new invitation.
- Run `remote-pi revoke` on the PC during a live connection. Verify that the app loses access and cannot reconnect with its old key.
- Select **Forget PC** on the phone. This clears the local pair. It does not revoke access on Linux.
- Pair a replacement and verify that the first phone cannot connect.

The PC endpoint uses mutual TLS 1.3 directly on Tailscale. Do not use a proxy that removes the phone certificate.
The default `serve` command without `--phone` opens only the local Unix socket.
