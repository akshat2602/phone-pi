# Install Remote Pi

Use your normal Pi account on Linux with systemd, Go 1.26 or later, `qrencode` and a private `XDG_RUNTIME_DIR`. Install a [test APK](https://github.com/akshat2602/phone-pi/releases) with QR support on Android 10 or later (not RC 1). Verify its checksum first.
Both devices need Tailscale for pairing.

## Tailscale access

Allow TCP port 8443 from the phone to the PC before you scan the QR code.
If an existing rule allows this connection, skip this step.
Otherwise, ask a tailnet administrator to add this entry to the `grants` array in [Access controls](https://login.tailscale.com/admin/acls).

```json
{"src":["*"],"dst":["*"],"ip":["tcp:8443"]}
```

This example allows all tailnet sources to reach TCP port 8443 on all destinations, including other services.
For less access, restrict `src` to your phone and `dst` to your PC.
You can use [device tags](https://tailscale.com/kb/1068/tags) instead of IP addresses.

Keep the existing rules. The installer shows the example but does not change your policy.
Do not open a public port.

## Install and pair

**Before upgrading:** Run the installer only if you have confirmed that `remote-pi.service` is inactive or not installed. If the systemd user manager cannot confirm the service status, stop. The installer can overwrite the existing binary and unit when that check fails.

1. Run `./install.sh` from the repository in a private terminal. It enables the user service and shows a QR code when Tailscale is online. Otherwise, connect Tailscale and run `remote-pi pair`.
2. Open Remote Pi and select **Scan QR code**. Scan the entire code within two minutes. If it wraps, reduce the terminal font size and run `remote-pi pair` again.

Anyone who can reach the service and obtain the code can claim the invitation and act with your Pi account permissions. Keep it private; never share it in a screenshot, bug report or clipboard. There is no manual fingerprint confirmation in this QR flow. Remote Pi checks access before it shows the session list.

If the PC does not confirm pairing, check TCP port 8443 and select **Reconnect**.
If the PC denies access, select **Forget PC** and scan a new code from `remote-pi pair`.
The service starts at login and uses your installed Pi. It does not need a terminal.
If Tailscale is missing or offline, installation finishes with a warning. The service checks again every 15 seconds.

## Commands

- `remote-pi pair` shows a new code and cancels the old invitation.
- `remote-pi list` shows live and saved sessions.
- `remote-pi revoke` closes phone access and cancels any invitation.

These commands report an error without a connected tailnet. The installer puts the executable in `~/.local/bin`.
Use `remote-pi` in a project to start a managed session with your usual Pi. See [Linux controls](linux.md#switch-clients).
The service cannot adopt an existing standalone process. Close it before you resume its saved session.

## Verify and recover

- For GitHub Actions artifacts, download `remote-pi-debug.apk` and its `remote-pi-debug.apk.sha256`; for manually signed private releases, download `remote-pi-debug.apk` and `SHA256SUMS`. Verify before installation with `sha256sum -c remote-pi-debug.apk.sha256` or `sha256sum -c SHA256SUMS`, respectively, from the directory containing that release's APK and checksum file. Each checksum entry must name `remote-pi-debug.apk`; use both files from the same release and stop if verification fails.
- Use the debug APK only for tests. Never install the loopback fixture on your phone.
- Actions packages use temporary signing keys; private upgrade builds are separately signed. Never mix the two package types for installation or upgrade. If Android rejects an update, revoke the old pair before you uninstall the old app. Uninstallation deletes the local pairing key.
- After connection loss, check Tailscale and select **Reconnect**. Check the latest reply before you resend anything.
- After a PC restart, sign in with the same account and keep the same Tailscale address. Resume the saved session in its original project. A restart stops live Pi processes and cannot restore an unfinished tool or unsent draft.
- If you lose the phone, run `remote-pi revoke` immediately. If offline, stop the service before reconnection. Remove the pairing file before you restart the service.
- If the PC address changes, stop the service and remove its pairing file. Start the service, select **Forget PC** on Android and pair again. Never bypass the certificate check.

## Remove

Revoke phone access while online. Select **Forget PC** on Android and uninstall the app.
Finish active work before you stop the service. These commands preserve Pi history and project files.

```sh
systemctl --user disable --now remote-pi.service
config=${XDG_CONFIG_HOME:-$HOME/.config}
rm -i "$HOME/.local/bin/remote-pi" "$config/systemd/user/remote-pi.service" "$config/remote-pi/pair.json"
systemctl --user daemon-reload
```
