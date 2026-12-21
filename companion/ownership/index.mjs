import { spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { closeSync, constants, lstatSync, mkdirSync, openSync, readdirSync, realpathSync, statSync, writeSync } from "node:fs";
import { homedir } from "node:os";
import { basename, dirname, isAbsolute, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { canonical, matchesProject, readHeader } from "./files.mjs";

// Pi creates new extension instances on /reload and session replacement.
const locks = globalThis[Symbol.for("pi-remote.session-locks")] ??= new Map();
const directory = process.env.PI_REMOTE_LOCK_DIR ?? join(homedir(), ".local/state/pi-remote/locks");
const busy = new Error("Session already in use. Close it in the other Pi terminal or on the phone first.");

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

function argument(flag) {
  const index = process.argv.lastIndexOf(flag);
  return index < 0 ? undefined : process.argv[index + 1];
}

async function guardResumePicker(ui) {
  // Get the host's manager (an imported pi-tui can be a different copy). Close before mounting.
  const keys = await ui.custom((_tui, _theme, bindings, done) => done(bindings), { overlay: true });
  // Pi 1.10.0 dispatches these actions without session_before_switch.
  const disabled = { "app.session.rename": [], "app.session.delete": [], "app.session.deleteNoninvasive": [] };
  const actions = Object.keys(disabled);
  if (actions.some(action => !keys.getDefinition(action))) throw new Error("Unsupported Pi session picker.");
  function disableMutations() {
    if (actions.some(action => keys.getKeys(action).length)) {
      keys.setUserBindings({ ...keys.getUserBindings(), ...disabled });
    }
  }
  disableMutations();
  // /reload restores user bindings *after* session_start. Recheck before input reaches the picker.
  ui.onTerminalInput(disableMutations);
}

function verifyUnique(folder, id, project, file) {
  if (!lstatSync(folder, { throwIfNoEntry: false })) return;
  for (const name of readdirSync(folder)) {
    const path = join(folder, name);
    if (path === file || !name.endsWith(".jsonl")) continue;
    const stat = lstatSync(path, { throwIfNoEntry: false });
    if (!stat) continue;
    if (!stat.isFile() || stat.nlink !== 1) {
      // --session-id searches *all* files before deciding to create a session.
      if (!file) throw new Error("Unsafe entry in the session directory.");
      continue;
    }
    const header = readHeader(path);
    if (header?.id === id && (!file || matchesProject(header.cwd, project))) {
      throw new Error("Ambiguous or already existing session ID.");
    }
  }
}

function prepare() {
  const file = argument("--session");
  const phone = process.env.PI_REMOTE_OWNER === "phone";
  const project = realpathSync(process.cwd());
  const id = process.env.PI_REMOTE_EXPECT_ID;
  const folder = argument("--session-dir");
  if (phone && (!id || process.env.PI_REMOTE_EXPECT_CWD !== project ||
      !folder || !isAbsolute(folder) || canonical(folder) !== folder)) {
    throw new Error("Expected a session ID, canonical project and session directory.");
  }
  if (!file) {
    if (phone) {
      if (argument("--session-id") !== id) throw new Error("Unexpected new session ID.");
      verifyUnique(folder, id, project);
    }
    return { phone, project, id, folder };
  }
  const key = acquire(file);
  if (key !== file || (phone && dirname(key) !== folder)) throw new Error("Unexpected session path.");
  const header = readHeader(file);
  if (!header || (phone && header.id !== id) || !matchesProject(header.cwd, project)) {
    throw new Error("Session ID or project changed. Refresh the workspace.");
  }
  if (phone) verifyUnique(folder, id, project, file);
  return { phone, project, id: header.id, file };
}

// The preload and Pi's extension loader can evaluate this module independently.
const startup = Symbol.for("pi-remote.startup");
if (process.env.NODE_OPTIONS === `--import=${import.meta.url}`) {
  delete process.env.NODE_OPTIONS;
  if (process.env.PI_REMOTE_OWNER) {
    try {
      globalThis[startup] = prepare();
    } catch (error) {
      fail(error);
    }
  }
}
if (process.env.PI_REMOTE_OWNER && !globalThis[startup]) fail(new Error("Missing Pi ownership preload."));
const initial = argument("--session");
if (!globalThis[startup] && initial && (initial.includes("/") || initial.endsWith(".jsonl"))) {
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

  pi.on("session_start", async (event, ctx) => {
    try {
      const file = ctx.sessionManager.getSessionFile();
      const expected = globalThis[startup];
      if (!file && expected) throw new Error("Expected a persistent Pi session.");
      const current = file && acquire(file);
      if (expected && event.reason === "startup") {
        const { id, project, folder, file: target, phone } = expected;
        if (file !== current || (target && current !== target) ||
            (id && ctx.sessionManager.getSessionId() !== id) ||
            !matchesProject(ctx.sessionManager.getCwd(), project)) {
          throw new Error("Unexpected Pi session identity.");
        }
        if (phone && !target && (dirname(current) !== folder || !basename(current).endsWith(`_${id}.jsonl`)
            || lstatSync(current, { throwIfNoEntry: false }))) throw new Error("Expected a new session file.");
      }
      if (ctx.mode === "tui") await guardResumePicker(ctx.ui);
      // Keep both locks through teardown. Never unlink lock files or unlock on reload/quit.
      for (const [key, fd] of locks) {
        if (key !== current) {
          closeSync(fd);
          locks.delete(key);
        }
      }
      if (expected?.phone && event.reason === "startup") writeSync(2, "PI_REMOTE_LOCK_READY\n");
    } catch (error) {
      fail(error);
    }
  });
}
