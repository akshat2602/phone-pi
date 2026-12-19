# Design notes

These notes explain the architecture behind the [release requirements](../README.md#release-requirements). See the [M1 review](../PLAN.md#m1-review-pass-for-feasibility) for the adapter decision.

## What Pi supports

We checked the installed Pi 1.10.0 documentation. The upstream links below can change. Record the tested Pi version with each compatibility result.

| Evidence | Consequence |
| --- | --- |
| [RPC](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/rpc.md) uses JSON records on standard input and output. | A service can control a child process. This is not an interface to attach to an existing terminal session. |
| [RPC commands](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/rpc-commands.md) list extension commands, skills, and templates. | Compare that list with [built-in commands](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/slash-commands.md). Do not send unknown slash commands as model prompts. |
| [Extension UI](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/rpc-extension-ui.md) supports dialogs and status updates. RPC drops some custom terminal components. | Map standard interactions to Compose. Test a real custom component. An RPC-only design can lose laptop features too. |
| [Sessions](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/sessions.md) contain branches and a working directory. [Extensions](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/extensions.md) can discover saved sessions. | Combine Pi history with a live registry. A file timestamp cannot prove that a process runs or accepts input. |

## One Pi process, two clients

The Linux service owns the session registry and control decisions. Android and the local client request actions. Neither writes session files.

The service owns a pseudo-terminal for the Linux client. The Pi extension provides structured events and actions for Android. The launcher gates local input before it reaches Pi, including shortcuts, paste and interrupts. RPC alone did not preserve custom laptop UI.

Do not run a terminal process and an RPC process against the same session file.
A local user can bypass a launcher. Do not claim an operating system lock against arbitrary programs.
Test managed resume paths, identify unmanaged sessions where possible, and refuse unsafe duplicate starts.

Use the live registry for process identity, parent links, and state. Use Pi for saved history, working directories, and branch selection.
Give new sessions a live identity before Pi saves the first entry. Reconcile it with Pi's session ID.
Test the actual child launcher. A background job or a saved transcript is not necessarily an interactive child.

## Control and recovery

- Serialize control changes and user actions per session. Bind control to one authenticated client connection and a generation number.
- Increment the generation on takeover or loss of control. Reject stale generations at dispatch, even after control returns to the same device.
- Apply this rule to prompts, dialog replies, aborts, configuration, session changes, and extension actions. Never rely on disabled buttons.
- Let accepted work finish across handoff. Transfer open questions with their IDs and deadlines. Accept each answer once.
- Give commands request IDs. Prompt receipts confirm dispatch to the Pi API; child receipts confirm launch. Neither confirms completion, and receipts are not replayed on reconnect. Do not resend an uncertain command after a disconnect.
- Order events per session. After a gap, restore a consistent snapshot and stream later events. Include partial replies, pending dialogs, and current control.
- A fork or a different tree leaf gets a new view ID, independent of the control epoch. Rewatching, extension reloads and canceled navigation preserve it. Android clears local input on a view change; with a legacy peer it falls back to the epoch. An empty message with a view ID clears partial text only when marked `resetDelta`; legacy empty messages clear it without that flag.
- Bound each subscriber queue. A slow phone must not block Pi output. Resynchronize instead of silently dropping text.
- After service failure, check for live children before resume. Report a stopped process honestly. Never replay past tool calls to reconstruct state.

## Network and trust

[Tailscale](https://tailscale.com/kb/1257/connection-types) encrypts both direct and relayed connections with WireGuard.
Its relay fallback removes the initial need for a Fly.io service.
Remote Pi uses [mutual TLS directly on the Tailscale interface](pairing.md).
This lets the Linux service verify the phone certificate itself. Do not use a public endpoint.
Restrict tailnet access to the intended devices. Use a user-only Unix socket for local control.

- Authenticate the app separately from tailnet membership. See the [QR pairing procedure](installation.md#install-and-pair) for invitation handling.
- Bind the pair to a device key in [Android Keystore](https://developer.android.com/privacy-and-security/keystore). Use standard authenticated protocols, not custom encryption.
- Reject expired or reused invitations. Revocation must close active streams and invalidate credentials before replacement.
- Follow [OWASP guidance](https://cheatsheetseries.owasp.org/cheatsheets/WebSocket_Security_Cheat_Sheet.html) for secure streams. Check authorization per message, validate input, and bound size and rate.
- Keep credentials, prompts, paths, tool output, and pairing links out of logs and crash reports. Keep the phone transcript in memory by default.
- Preserve [Pi project trust](https://github.com/earendil-works/pi/blob/main/packages/coding-agent/docs/security.md). Do not approve projects automatically. A paired phone can act with Pi's Linux permissions.

## Android and extensions

Follow the [approved Android design](android-design-language.md) and [Android architecture guidance](https://developer.android.com/topic/architecture/recommendations).
A repository owns the connection. ViewModels expose immutable screen state. Compose collects state with the screen lifecycle and sends actions back.
After process death, restore the selected session ID and fetch fresh state. Do not persist control authority.

Use a versioned, typed protocol and synthetic fixtures for Kotlin and Go. Separate Pi records from the phone protocol.

Start with standard controls. Add a small declarative format only for gaps that real extensions expose.

Validate definitions, limit their size, and bind action IDs to registered PC handlers. Reject unknown actions and scripts.
Keep definitions on Linux. Show unsupported capabilities explicitly and test a new pair against the same definitions.
