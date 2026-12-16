# Remote Pi local release candidate

The physical trial and separate network checks remain open. Use synthetic data until those checks pass.
The APK uses a debug signature. Do not distribute it or install it on a shared device.

## Install

Use Linux with Pi 1.10.0, a private `XDG_RUNTIME_DIR` and a configured provider. The phone needs Android 10 or later.
Both devices need Tailscale. Use a private tailnet policy that limits the service port to your phone.

1. Check the SHA-256 values against [the M6 record](../TODO.md#m6-release-r1r11) from the repository root.

```sh
sha256sum build/m6/remote-pi build/m6/clean/android/app/build/outputs/apk/debug/app-debug.apk
```

2. Stop if a value differs. Do not install an APK from `loop` or a test APK.
3. Check that the destination does not contain another program. Install the Linux binary under your account, not as root.

```sh
install -d "$HOME/.local/bin"
install -m 700 build/m6/remote-pi "$HOME/.local/bin/remote-pi"
```

4. After device approval, transfer the verified APK privately. Use the Android package installer and remove the temporary installer permission afterward.
5. Start the service in a private terminal after network approval. Do not redirect its output to a log.

```sh
rp="$HOME/.local/bin/remote-pi"
"$rp" serve --phone "$(tailscale ip -4):8443"
```

6. Follow [Pair](pairing.md#pair) from step 4. Keep the service terminal open.
7. Use [the Linux controls](linux.md#switch-clients) to watch or take control. Review the [PC-only actions](parity.md#initial-release-decisions).

## Recover

- After connection loss, check Tailscale on both devices. Select **Reconnect**. Check the latest reply before you resend anything.
- After a service or PC restart, start the same service with the same Linux account and address. Resume the saved session in its original project.
  A restart stops live Pi processes. Saved history cannot restore an unfinished tool or unsent draft. Check project files before you repeat a task.
- If the address or identity changes, revoke the old pair. Select **Forget PC** and pair again. Never bypass the certificate check.
- If you lose the phone, type `revoke` on the PC immediately. Do not rely on Android app removal to revoke access.

## Remove

1. Type `revoke` in the service terminal. On the phone, select **Forget PC** and uninstall Remote Pi (`dev.remotepi`).
2. Finish active work. Press **Ctrl+C** in the service terminal. Confirm that the service stopped.
3. Remove only the installed executable and its private pairing file. Deleting `pair.json` removes the PC identity and forces new pairing.

```sh
rm -i "$HOME/.local/bin/remote-pi" "${XDG_CONFIG_HOME:-$HOME/.config}/remote-pi/pair.json"
```

4. Remove any APK copies. Remove only the tailnet rules you added for Remote Pi.
5. Keep Pi history and project files. These steps do not remove Pi, Tailscale or provider credentials.
