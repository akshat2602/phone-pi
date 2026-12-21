# One Pi process per session file

Linux, Node-based Pi 1.10.0 and util-linux `/usr/bin/flock`. No config changes or npm install. Use the same extension, user, home and local lock directory on **both** sides. Stop any unguarded Pi already running. This is cooperative exclusion, not synchronization or access control.

```sh
# From the repository root; choose the same absolute session path on each side.
ext="$PWD/companion/ownership/index.mjs"
session=/absolute/path/to/session.jsonl
preload="--import=$(node -p 'require("node:url").pathToFileURL(process.argv[1]).href' "$ext")"

# Terminal:
NODE_OPTIONS="$preload" pi -e "$ext" --session "$session"

# Companion (instead of the terminal):
NODE_OPTIONS="$preload" PI_REMOTE_OWNER=phone pi --mode rpc --no-extensions -e "$ext" --session "$session"
```

**Why both flags?** `-e` installs the extension for startup, reloads and session changes. With explicit `--session <path>`, it locks before Pi initializes model/thinking metadata. But Pi opens the file **before loading extensions**: it can already repair a missing newline, initialize an empty file, migrate an old version, append `--name`, or read a stale snapshot. The optional Node preload takes the same lock *before Pi runs*. Use both with an explicit absolute file path to prevent those startup races and writes. The example sets `NODE_OPTIONS` for this invocation only; the module removes that exact preload value before Pi launches children. Don't drop required pre-existing Node options without reviewing them.

For a new session omit `--session`; Pi supplies a generated path. Startup by ID, `--continue` or `--resume` only gets protection at `session_start`, **after** Pi's early reads/writes. In-memory sessions have no shared file; phone mode refuses them.

## Companion contract

- Spawn Pi with `PI_REMOTE_OWNER=phone`, pipe stderr separately, and wait for an exact line `PI_REMOTE_LOCK_READY` before sending RPC. Fail closed on timeout, exit, or missing signal (including a missing extension); terminate the child on timeout. Then use `get_state` to verify the expected session. Nothing is added to RPC stdout by the handshake.
- Exit **75** with `PI_REMOTE_LOCK_BUSY:` on startup contention; **74** with `PI_REMOTE_LOCK_ERROR:` on other lock failures. Don't treat other Pi startup failures as ready. To hand off, end RPC stdin and wait for Pi to exit. A disconnected phone still owns its session while its Pi process lives.
- Serialize switches. A busy `/resume` or `switch_session` is cancelled before Pi opens the destination; check `data.cancelled` even on a successful RPC response. The old session stays locked. On success the old lock releases when the new `session_start` runs. `/new` and `/fork` lock the generated target when Pi first reports it during shutdown; Pi can create a fork file before that hook. A switch cancelled by a later extension or failing after reservation can keep the destination reserved until the next successful switch, reload or exit.

Locks are empty files named by SHA-256 of the canonical session path in `~/.local/state/pi-remote/locks`, independent of `--agent-dir`. To override, give both processes the same absolute `PI_REMOTE_LOCK_DIR` (user-owned, not group/world writable). Symlink aliases resolve to the same path; hard-linked files are rejected. Renames, bind mounts, changing symlinks while open, unguarded writers, direct file edits and unloading the extension are outside this guarantee. Use one Pi CLI runtime per process.

The kernel releases the lock when Pi closes the descriptor or dies, including `SIGKILL`. **Do not delete lock files**: they are reused, not evidence of a live owner. `/reload` retains the descriptor across extension instances.

Run `node --test companion/ownership/ownership.test.mjs` with Pi on `PATH`. Tests use isolated temporary homes, offline RPC and no prompts.
