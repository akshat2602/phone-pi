# One Pi process per session file

Linux, Node-based Pi 1.10.0 and util-linux `/usr/bin/flock`. Use the same extension, user, home and local lock directory on **both** sides. Stop any unguarded Pi already running. This is cooperative exclusion: **ordinary `pi` bypasses the lock**. The terminal launcher needs no installation or host configuration.

```sh
# From the selected project, start a new session or resume by canonical path:
/path/to/remote-pi/companion/ownership/pi-guarded
/path/to/remote-pi/companion/ownership/pi-guarded --session /absolute/path/to/session.jsonl
```

**Why a launcher?** `-e` installs the extension for startup, reloads and session changes. But Pi opens a file **before loading extensions**: it can already repair a missing newline, initialize an empty file, migrate an old version, append `--name`, or read a stale snapshot. The launcher adds a Node preload to take the same lock *before Pi runs*. It rejects indirect startup selectors and pre-existing `NODE_OPTIONS` instead of silently dropping them. The preload removes its own `NODE_OPTIONS` before Pi launches child tools.

**The guarded `/resume` picker is read-only.** Search and selection work, but rename and both delete shortcuts are disabled for **all** rows, including custom bindings and after `/reload`. Pi 1.10.0 bypasses the switch hook for those actions. The guard changes only in-memory bindings; Pi may still show the action labels without keys. To rename, resume the session first and use `/name` while you own it. This covers Pi 1.10.0's built-in picker, not other extensions or direct file operations. Recheck the picker before upgrading Pi.

Live discovery uses the companion override `PI_REMOTE_SESSION_DIR` (equivalent to Pi's `--session-dir`), then `PI_CODING_AGENT_SESSION_DIR`, Pi project/global `sessionDir` settings and Pi's default per-project store. When using the companion override, give the terminal the same `--session-dir`. Demo discovery uses only the private project's `sessions` directory. Discovery omits ambiguous IDs, non-regular files, links, and other projects. It never opens a session for writing.

## Companion contract

- Set child `cwd` and `PI_REMOTE_EXPECT_CWD` to the canonical project, `PI_REMOTE_OWNER=phone`, `PI_REMOTE_EXPECT_ID` to the real Pi ID (not a phone handle), and `NODE_OPTIONS=--import=<file URL of index.mjs>`. Spawn `pi --mode rpc -e <absolute index.mjs path> --session-dir <canonical folder>` with exactly one selector:
  - Resume: `--session <absolute file from discovery>`. The preload locks that path and validates its location, regular-file status, header ID and project before Pi runs. A missing, redirected, changed or ambiguous file fails closed.
  - New: `--session-id <fresh UUID>`. Pi can otherwise reuse an existing ID. The preload checks for conflicts before launch and refuses stores containing linked or special `*.jsonl` entries, because Pi searches every entry. `session_start` locks the generated file and checks its path, ID and project. No history file exists until Pi has a conversation to save.
- Pipe stderr separately and wait for an exact line `PI_REMOTE_LOCK_READY` before sending RPC. Fail closed on timeout, exit, or missing signal (including a missing extension); terminate the child on timeout. Then use `get_state` to verify both `sessionId` and `sessionFile`. Nothing is added to RPC stdout by the handshake.
- Exit **75** with `PI_REMOTE_LOCK_BUSY:` on startup contention; **74** with `PI_REMOTE_LOCK_ERROR:` on other lock failures. Don't treat other Pi startup failures as ready. To hand off, end RPC stdin and wait for Pi to exit. A disconnected phone still owns its session while its Pi process lives.
- Serialize switches. A busy `/resume` or `switch_session` is cancelled before Pi opens the destination; check `data.cancelled` even on a successful RPC response. The old session stays locked. On success the old lock releases when the new `session_start` runs. `/new` and `/fork` lock the generated target when Pi first reports it during shutdown; Pi can create a fork file before that hook. A switch cancelled by a later extension or failing after reservation can keep the destination reserved until the next successful switch, reload or exit.

Locks are empty files named by SHA-256 of the canonical session path in `~/.local/state/pi-remote/locks`, independent of `--agent-dir`. To override, give both processes the same absolute `PI_REMOTE_LOCK_DIR` (user-owned, not group/world writable). Symlink aliases resolve to the same path; hard-linked files are rejected. Renames, bind mounts, changing symlinks while open, unguarded writers, direct file edits and unloading the extension are outside this guarantee. Use one Pi CLI runtime per process.

The kernel releases the lock when Pi closes the descriptor or dies, including `SIGKILL`. **Do not delete lock files**: they are reused, not evidence of a live owner. `/reload` retains the descriptor across extension instances.

Run `node --test companion/discovery.test.mjs companion/ownership/ownership.test.mjs` with companion dependencies installed and Pi and util-linux `script` on `PATH`. Tests use isolated temporary homes, offline RPC and a pseudo-terminal, with no model prompts.
