import { spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { closeSync, constants, lstatSync, mkdirSync, openSync, realpathSync, statSync, writeSync } from "node:fs";
import { homedir } from "node:os";
import { basename, dirname, isAbsolute, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

// Pi creates new extension instances on /reload and session replacement.
const locks = globalThis[Symbol.for("pi-remote.session-locks")] ??= new Map();
const directory = process.env.PI_REMOTE_LOCK_DIR ?? join(homedir(), ".local/state/pi-remote/locks");
const busy = new Error("Session already in use. Close it in the other Pi terminal or on the phone first.");

// New sessions (and their parent directories) need not exist until the first message.
function canonical(path) {
  if (!lstatSync(path, { throwIfNoEntry: false })) return join(canonical(dirname(path)), basename(path));
  return realpathSync(path);
}

function acquire(file) {
  if (file.startsWith("file://")) file = fileURLToPath(file);
  if (file.startsWith("~/")) file = join(homedir(), file.slice(2));
  const key = canonical(resolve(file));
  if (locks.has(key)) return key;
  if (statSync(key, { throwIfNoEntry: false })?.nlink > 1) throw new Error("Hard-linked sessions are unsupported.");
  if (!isAbsolute(directory)) throw new Error("PI_REMOTE_LOCK_DIR must be absolute.");
  mkdirSync(directory, { recursive: true, mode: 0o700 });
  const info = lstatSync(directory);
  if (!info.isDirectory() || info.uid !== process.getuid() || (info.mode & 0o022)) {
    throw new Error("Use a private, user-owned lock directory.");
  }
  const name = createHash("sha256").update(key).digest("hex");
  const fd = openSync(join(directory, name), constants.O_CREAT | constants.O_RDWR | constants.O_NOFOLLOW, 0o600);
  try {
    // flock locks the shared open file description. Pi holds its copy after the helper exits.
    const result = spawnSync("/usr/bin/flock", ["-n", "-E", "75", "3"], {
      stdio: ["ignore", "ignore", "ignore", fd],
    });
    if (result.error) throw result.error;
    if (result.status === 75) throw busy;
    if (result.status !== 0) throw new Error("flock failed.");
    locks.set(key, fd);
    return key;
  } catch (error) {
    closeSync(fd);
    throw error;
  }
}

function fail(error) {
  // Pi catches extension exceptions and continues, so throwing alone is not a guard.
  const conflict = error === busy;
  try {
    writeSync(2, `PI_REMOTE_LOCK_${conflict ? "BUSY" : "ERROR"}: ${error.message}\n`);
  } finally {
    process.exit(conflict ? 75 : 74);
  }
}

function requireLock(file) {
  try {
    return acquire(file);
  } catch (error) {
    fail(error);
  }
}

// Optional Node preload protects even Pi's initial JSONL read/repair. Don't preload child tools.
if (process.env.NODE_OPTIONS === `--import=${import.meta.url}`) delete process.env.NODE_OPTIONS;
const option = process.argv.lastIndexOf("--session");
const initial = option !== -1 && process.argv[option + 1];
if (!locks.size && initial && (initial.includes("/") || initial.endsWith(".jsonl"))) {
  requireLock(initial);
}

export default function ownership(pi) {
  pi.on("session_before_switch", (event, ctx) => {
    if (event.reason !== "resume") return;
    try {
      acquire(event.targetSessionFile);
    } catch (error) {
      try {
        ctx.ui.notify(error.message, "error");
      } catch {
        fail(error);
      }
      return { cancel: true };
    }
  });

  pi.on("session_shutdown", event => {
    // /new and /fork first expose their generated destination here.
    if (event.targetSessionFile) requireLock(event.targetSessionFile);
  });

  pi.on("session_start", (event, ctx) => {
    try {
      const file = ctx.sessionManager.getSessionFile();
      const phone = process.env.PI_REMOTE_OWNER === "phone";
      if (!file && phone) throw new Error("Expected a persistent Pi session.");
      const current = file && acquire(file);
      // Keep both locks through teardown. Never unlink lock files or unlock on reload/quit.
      for (const [key, fd] of locks) {
        if (key !== current) {
          closeSync(fd);
          locks.delete(key);
        }
      }
      if (phone && event.reason === "startup") writeSync(2, "PI_REMOTE_LOCK_READY\n");
    } catch (error) {
      fail(error);
    }
  });
}
