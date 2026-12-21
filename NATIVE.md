# Pi Remote · one Android phone, one Linux PC

Feasibility experiment: Kotlin/Compose talks to a loopback companion running real `pi --mode rpc`. `--demo` substitutes a scripted local model, not a mock Pi. The build used an isolated temporary JDK 21 / Android SDK 37.1 toolchain and an Android 15 emulator.

From the repo root, with `JAVA_HOME`, `ANDROID_HOME`, one authorized adb device, Node 24, Node-based `pi` 1.10.0 and `/usr/bin/flock`:

```sh
(cd android && ./gradlew :app:installDebug)
node --test companion/server.test.mjs companion/ownership/ownership.test.mjs
```

## Private QR demo

Use `qrencode` and an existing tailnet with MagicDNS, HTTPS and access from your phone. Check `tailscale serve status` first. If port 443 is in use or setup requires changing routes or settings, stop. **Never use Funnel**: it makes the service public. Use only [foreground Serve](https://tailscale.com/kb/1312/serve) ([CLI reference](https://tailscale.com/kb/1242/tailscale-serve)).

```sh
# Terminal 1
node companion/server.mjs --demo
# Terminal 2, once the companion is listening
tailscale serve --https=443 http://127.0.0.1:8787
```

Verify the private URL matches your PC (`https://pc.tailnet.ts.net`). Tap **Scan pairing QR** within two minutes; restart the unpaired companion if it expires. Keep the single-use QR private. The phone stores a bearer token in app-private, non-backup storage; the PC stores its hash.

**One pairing slot per `PI_REMOTE_HOME`** (default `~/.local/state/pi-remote`), for demo **or** live. Keep demo credentials out of live workspaces: to switch either way, stop Serve and the companion, run `node companion/server.mjs --unpair`, tap the PC label → **Forget PC**, then restart in the new mode and pair again.

**New session** → **Add a review button** or **Start another session** → **Send**. The `phone_control` tool proposes limited A2UI cards (Column, Text, Button). Tapping fills a draft or asks before sending a prompt to a separate session. Only the latest 50 text messages are shown. Foreground polling reconnects automatically; going offline or leaving the screen does **not** stop Pi or release ownership.

**Teardown:** Stop running turns, then **Release** each idle session. Ctrl+C Serve first, then the companion. Check `tailscale serve status`. To revoke pairing, run `node companion/server.mjs --unpair` and tap the PC label → **Forget PC**. Forgetting alone does not revoke access or erase PC histories.

## USB demo instead (debug only)

No Serve or QR. Use separate temporary state and a trusted adb connection:

```sh
adb reverse tcp:8787 tcp:8787
usb=$(mktemp -d) && PI_REMOTE_HOME="$usb" node companion/server.mjs --demo --usb
```

Paste the full printed `http://127.0.0.1:8787#…` into **Debug pairing code** → **Pair with code**. Release sessions, **Forget PC**, Ctrl+C, then in the same shell:

```sh
adb reverse --remove tcp:8787
rm -r -- "${usb:?}"  # discards this temporary demo and pairing
```

## Live provider and optional terminal handoff

For the QR flow, replace terminal 1 with `node companion/server.mjs --live`. Pi uses your configured provider: prompts and session context can leave the PC and **incur charges**. Built-in tools, MCP, auto-loaded extensions, skills, prompt templates and context files are disabled for companion RPC. This is not a sandbox.

To offer an existing session instead, run from its recorded working directory. Use the same Linux user, home and lock directory. Close unguarded writers first.

```sh
repo=/absolute/path/to/remote-pi
session=/absolute/path/to/session.jsonl
ext="$repo/companion/ownership/index.mjs"
preload="--import=$(node -p 'require("node:url").pathToFileURL(process.argv[1]).href' "$ext")"
NODE_OPTIONS="$preload" pi -e "$ext" --session "$session"
# Exit terminal Pi, then:
PI_REMOTE_SESSION="$session" node "$repo/companion/server.mjs" --live
```

Open **Terminal session** on the phone. **Release** and wait for **Released** before restarting guarded terminal Pi. [Locks are cooperative](companion/ownership/README.md): no simultaneous editing, synchronization or protection against ordinary unguarded Pi.
