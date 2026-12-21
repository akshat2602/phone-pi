# Pi Remote · native Android app and Linux companion

Pi Remote pairs **one Android app with one Linux PC**. Start the companion in the project it should serve; one companion serves one project at a time. The PC runs Pi and owns the histories and working files. The Kotlin/Compose app opens to **Workspace** after pairing. The Node companion uses the Pi SDK to discover sessions and runs a separate `pi --mode rpc` process per claimed session.

Pairing and image transfers use HTTPS. Commands, approvals and streamed chat share one authenticated WebSocket (WSS) while the app is visible. Reconnect refreshes state and checks outstanding command IDs against the PC journal; it does not automatically resend a prompt. If an outcome is unknown, check the session before retrying. See [the wire protocol](PROTOCOL.md).

Before dispatching a Steer or Queue message the PC saves its text, mode and image IDs. If Pi exits before the companion can verify delivery, reopen the session and look for **Delivery uncertain**. Check history before choosing **Recall and edit** or **Discard**. Recall puts the message back in the composer; sending it again is a separate action. A successful Recall or Stop that returns a pending draft records the acknowledgment and removes the pending copy in one SQLite transaction. Keep both companion databases in their default rollback-journal mode.

## Build

On Linux, use Node 24+, OpenSSL 3+, and util-linux `/usr/bin/flock`. Git is needed for change review. Install the pinned Pi 1.10.0 and companion dependencies, and keep that Node-based `pi` on `PATH` in shells that run the companion or guarded terminal. For Android, use JDK 21 and Android SDK 37.1 (`JAVA_HOME` and `ANDROID_HOME`); the Gradle wrapper pins 9.9.4. The app declares min SDK 26 and target SDK 37.

```sh
# From the repository root
npm ci --prefix companion
export PATH="$PWD/companion/node_modules/.bin:$PATH"
(cd android && ./gradlew :app:assembleDebug)
```

The debug APK is `android/app/build/outputs/apk/debug/app-debug.apk`. Use only dedicated emulators for QA.

## Emulator-only QA

Use the loopback demo, a disposable project and separate state. `--demo --usb` binds HTTPS/WSS to `127.0.0.1`; only a debug app accepts a demo loopback QR. This is still TLS with certificate and bearer checks, not a cleartext or manual-code flow. No Tailscale, real provider credentials, or live project is needed.

The repo's API 37 helper expects an isolated toolchain environment at `/tmp/opencode/pi-android/env`, and only installs its system image if the SDK license is already accepted. It provisions and checks the dedicated `PiRemote37` AVD (`emulator-5588`, adb server port `5043`). Provision it ahead of pairing; `PI_CAMERA_QR` only applies on a fresh emulator launch, not to an AVD already running.

From the repository root, with the build prerequisites plus `qrencode`, ImageMagick (`magick`), `zbarimg`, and Python with Pillow for `qa/device.py`:

```sh
# Shell 1: keep this local QA companion running.
export PATH="$PWD/companion/node_modules/.bin:$PATH"
node qa/server.mjs 5588 rpc
```

```sh
# Shell 2: start the dedicated AVD with the generated camera image.
source /tmp/opencode/pi-android/env
PI_CAMERA_QR=/tmp/opencode/pi-run/5588/camera.jpg bash qa/emulator37.sh
# Continue only after the helper verifies PiRemote37.
adb -P 5043 -s emulator-5588 reverse tcp:8788 tcp:8788
PI_AVD=5588 python qa/device.py install start
```

In the emulator, use **Scan pairing QR**, compare the number shown on the companion console, and select **Pair host** within two minutes. `rpc` is real Pi RPC using a scripted loopback model; the helper's optional `mock` mode substitutes the workspace for visual QA and keeps the production transport. Neither exercises tailnet routing or a live provider. See the [scene matrix](qa/scenes.md) and [emulator results](qa/results.md).

To repeat after a pairing, stop the QA companion, run `PI_REMOTE_HOME=/tmp/opencode/pi-run/5588 node companion/server.mjs --unpair`, and use **Remote host → Forget host** in the emulator. For an expired unused QR, restart the companion. Keep the camera image private and start the AVD with a fresh one. Remove the test mapping with `adb -P 5043 -s emulator-5588 reverse --remove tcp:8788` when done.

## Direct tailnet companion

The non-loopback companion requires an existing Tailscale setup and `qrencode`. It reads `tailscale ip -4`, checks the address is in `100.64.0.0/10` and active on Linux `tailscale0`, and binds **only that IPv4 address on TCP 8787**. The paired app needs reachability to that address and port on the same tailnet; restrict it to intended peers with tailnet policy. No Tailscale Serve, Funnel, MagicDNS, public forwarding, or public web endpoint. Loss of the bound address drops transport, not Pi sessions; the companion can listen again when that same address returns.

```sh
repo=/absolute/path/to/remote-pi
cd /absolute/path/to/project
node "$repo/companion/server.mjs" --demo
# Live operation uses --live instead, with the provider and tool behavior below.
```

The unpaired companion prints a six-digit confirmation number and writes `qr.png` under `PI_REMOTE_HOME` (also printing a terminal QR when attached to a TTY). The QR includes the endpoint, public CA certificate and a private, single-use code good for two minutes. Only pair from the intended PC's QR and compare the confirmation number before selecting **Pair host**. If an unused code expires, restart the companion for a new one. There is no code to scan when that state directory is already paired.

### Security, state and revocation

- `PI_REMOTE_HOME` defaults to `~/.local/state/pi-remote`. It must be private, owned by the Linux user, and outside the selected project. `ca.pem` holds the companion CA certificate **and private key**. The app trusts the scanned CA for this connection and still verifies the server IP; server leaf renewals use the same CA. Keep the private state and QR out of source control and shared artifacts.
- There is **one paired-phone slot per state directory**, not one per session or project. The `paired` file holds the token hash and binds the pairing to mode, IP and CA. The app stores the bearer credential and request recovery data in app-private, non-backed-up storage (`pairing-v1`), encrypted with an Android Keystore key. A copied bearer could impersonate the paired app; the slot is not hardware identity.
- Per-project companion state is under `$PI_REMOTE_HOME/{demo,live}/<project-hash>/`: `workspace.sqlite` for pin/archive metadata, pending messages and image mappings, `requests.sqlite` for command recovery, and `images/` for attachments. Demo Pi history is in that project's `sessions/`; live Pi history uses its configured store (below).
- Android saves drafts and attachment IDs in the encrypted pairing file, together with outstanding requests. The selected session ID stays in Android saved state. Edits save after a 200 ms pause or when backgrounding; an abrupt kill can lose the most recent keystrokes. Confirmed actions and their draft changes share one atomic file replacement. Local image previews live in private non-backup `media/`.
- Revoke on the PC with `node "$repo/companion/server.mjs" --unpair`, using the **same `PI_REMOTE_HOME`**. This removes the pairing record, closes authenticated connections when the running companion detects the removal, and blocks the old credential. It does not stop Pi or delete histories, uploads, or the CA. To pair a replacement app or switch mode, address or CA, revoke, use **Remote host → Forget host** to clear the local credential and drafts, then restart for a fresh QR. Forgetting the host in Android alone does not revoke the PC credential.

### Live provider and tool limits

`--demo` uses a scripted model with no real provider credentials and disables built-in tools, auto-loaded extensions, skills, templates and context files. `--live` inherits the Linux user's Pi configuration, credentials and environment. A live provider can receive prompts, history, attachments, context and tool results, and requests can incur charges. Pi's `--offline` here suppresses startup network operations; it does **not** prevent provider requests for turns or compaction.

Both modes disable Pi's built-in MCP and mark project-local Pi resources unapproved (`--no-approve`). Live mode enables built-in tools, global extensions, skills, templates and context files. The companion asks for **Allow once** or **Deny** on agent tool calls other than `read`, `grep`, `find`, `ls` and `phone_control`. An unanswered tool request times out after two minutes. Automatic file reads require an existing path resolved inside the project. Bash is blocked when `shellCommandPrefix` is configured.

Pi runs with the Linux user's access. This guard provides no OS sandbox: extensions and commands are trusted code, approved shell commands can act outside the project, and concurrent filesystem changes, mounts, hard links and implicit reads of ignore metadata are outside the guard's guarantees.

### Terminal ownership

Discovery reads histories for the selected project without claiming them. Live store precedence is `PI_REMOTE_SESSION_DIR`, `PI_CODING_AGENT_SESSION_DIR`, Pi's `sessionDir` setting, then Pi's default per-project store. Close unguarded writers before opening a history on the phone.

For terminal access to the same history, use the same Linux user, home, project and [guarded launcher](companion/ownership/README.md). If the companion sets `PI_REMOTE_SESSION_DIR`, point terminal Pi at that same store with `--session-dir`. From the project:

```sh
"$repo/companion/ownership/pi-guarded" --session /absolute/path/to/session.jsonl
```

Omit `--session` to start fresh. The launcher and companion take the same cooperative Linux `flock` before opening an existing history. Locks default to `~/.local/state/pi-remote/locks` independently of `PI_REMOTE_HOME`; if overriding `PI_REMOTE_LOCK_DIR`, set the same absolute directory on both sides. Do not delete lock files. Ordinary `pi` bypasses the guard: no mirroring, concurrent editing, or takeover of a running guarded terminal session.

Exit terminal Pi before opening its session from Workspace. To hand it back, use **Stop** if running, then **Release** once idle and wait for Pi to exit before opening it in the guarded terminal. Stop interrupts work without undoing changes; Release relinquishes ownership. Back, backgrounding, going offline and revoking the phone do not themselves release a session. Stopping the companion closes its RPC children.

### What the live app can do

- **Workspace:** discover, search, start and reopen sessions for the selected project; pin, archive and release. Archive does not delete the history or stop Pi.
- **Chat:** stream replies and inspect tool evidence, select available models and thinking levels, stop a run, or steer/queue a follow-up. A pending message can be recalled or discarded before Pi takes it. The composer supports project path suggestions, available skills/templates/commands, editable Android dictation when a recognizer is available, and up to four image attachments (8 MiB per upload; model support varies). Android prefers on-device recognition where available, otherwise it uses the system recognizer.
- **History:** the companion sends the current turn's tool evidence and up to 40 earlier calls from this branch, with up to 12,000 characters each for input and output. Opening a patch shows the current working tree. Removing an already uploaded image from a draft leaves its private copy on the PC.
- **Review and context:** view the project's Git changes and add file or line references to the draft; inspect Pi's usage and estimated context breakdown, or request idle compaction. The optional test-status widget summarizes recognized tool output; it does not run tests.
- **Session tree:** continue from a prior turn in the current history or fork from a user message into a separate session with an unsent draft. Neither rolls back files.
- **Agent cards:** `phone_control` can propose a constrained A2UI card that adds a prompt to the draft or asks the user to confirm sending an initial prompt in a separate session. It does not provide programmable screens, linked-session messaging, or arbitrary phone actions.
