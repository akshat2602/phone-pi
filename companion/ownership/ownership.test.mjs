import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { on, once } from "node:events";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, symlinkSync, unlinkSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { createInterface } from "node:readline";
import test from "node:test";
import { fileURLToPath } from "node:url";

const extension = new URL("./index.mjs", import.meta.url);
const launcher = fileURLToPath(new URL("./pi-guarded", import.meta.url));

function fixture(t) {
  const home = mkdtempSync(join(process.env.TMPDIR || "/tmp", "pi-ownership-"));
  const folder = join(home, "sessions");
  mkdirSync(folder);
  const file = join(folder, "session.jsonl");
  const header = JSON.stringify({ type: "session", version: 3, id: "test", timestamp: new Date().toISOString(), cwd: home });
  writeFileSync(file, header);
  const children = [];
  t.after(async () => {
    for (const { child } of children) child.kill("SIGKILL");
    await Promise.all(children.map(c => c.closed));
    rmSync(home, { recursive: true, force: true });
  });

  const phone = { PI_REMOTE_OWNER: "phone", PI_REMOTE_EXPECT_ID: "test", PI_REMOTE_EXPECT_CWD: home,
    NODE_OPTIONS: `--import=${extension.href}` };
  function launch(session, env = {}) {
    // A dummy credential lets offline Pi initialize RPC. Never send a prompt.
    const child = spawn(env.PI_REMOTE_OWNER ? "pi" : launcher, ["--offline", "--mode", "rpc", "--no-mcp", "--no-extensions",
      ...(env.PI_REMOTE_OWNER ? ["-e", fileURLToPath(extension)] : []),
      "--agent-dir", join(home, `agent-${children.length}`), "--session-dir", folder,
      ...(Array.isArray(session) ? session : ["--session", session])], {
      cwd: home,
      env: { HOME: home, TMPDIR: home, PATH: process.env.PATH, OPENAI_API_KEY: "unused", ...env },
    });
    const closed = once(child, "close");
    children.push({ child, closed });
    const lines = createInterface({ input: child.stdout })[Symbol.asyncIterator]();
    let stderr = "";
    child.stderr.on("data", chunk => stderr += chunk);
    async function rpc(type, args = {}) {
      child.stdin.write(JSON.stringify({ type, ...args }) + "\n");
      while (true) {
        const line = await lines.next();
        assert.ok(!line.done, stderr);
        const result = JSON.parse(line.value);
        if (result.type === "extension_ui_request") continue;
        assert.equal(result.command, type, line.value);
        assert.ok(result.success, line.value);
        return result.data;
      }
    }
    return { child, closed, rpc, get stderr() { return stderr; } };
  }
  return { home, folder, file, header, phone, launch };
}

test("Pi ownership across independent agent directories", { timeout: 30000 }, async t => {
  const { home, folder, file, header, phone, launch } = fixture(t);
  const alias = join(home, "alias.jsonl");
  symlinkSync(file, alias);
  const terminal = launch(file);
  assert.equal((await terminal.rpc("get_state")).sessionFile, file);
  // Even a missing-newline repair must wait for the current owner.
  writeFileSync(file, header);
  const before = readFileSync(file, "utf8");
  const denied = launch(alias, phone);
  assert.deepEqual(await denied.closed, [75, null], denied.stderr);
  assert.match(denied.stderr, /PI_REMOTE_LOCK_BUSY/);
  assert.doesNotMatch(denied.stderr, /PI_REMOTE_LOCK_READY/);
  assert.equal(readFileSync(file, "utf8"), before);

  const mobile = launch(["--session-id", "fresh"], { ...phone, PI_REMOTE_EXPECT_ID: "fresh" });
  const other = (await mobile.rpc("get_state")).sessionFile;
  assert.ok(other.startsWith(folder + "/") && other.endsWith("_fresh.jsonl"));
  assert.match(mobile.stderr, /^PI_REMOTE_LOCK_READY$/m);
  assert.ok(!existsSync(other));
  assert.deepEqual(await mobile.rpc("switch_session", { sessionPath: file }), { cancelled: true });
  assert.equal((await mobile.rpc("get_state")).sessionFile, other);
  assert.equal(readFileSync(file, "utf8"), before);
  terminal.child.stdin.end();
  assert.deepEqual(await terminal.closed, [0, null]);
  assert.deepEqual(await mobile.rpc("switch_session", { sessionPath: file }), { cancelled: false });
  assert.equal((await mobile.rpc("get_state")).sessionFile, file);
  writeFileSync(other, header.replace('"test"', '"fresh"'));
  const next = launch(other);
  assert.equal((await next.rpc("get_state")).sessionFile, other);
  assert.deepEqual(await next.rpc("new_session"), { cancelled: false });
  const fresh = (await next.rpc("get_state")).sessionFile;
  assert.notEqual(fresh, other);
  assert.deepEqual(await mobile.rpc("switch_session", { sessionPath: fresh }), { cancelled: true });

  // Preload must stop even the initial missing-newline repair before -e runs.
  writeFileSync(file, header);
  const blocked = launch(file);
  assert.deepEqual(await blocked.closed, [75, null], blocked.stderr);
  assert.equal(readFileSync(file, "utf8"), header);
  mobile.child.kill("SIGKILL");
  assert.deepEqual(await mobile.closed, [null, "SIGKILL"]);
  const recovered = launch(file, phone);
  assert.equal((await recovered.rpc("get_state")).sessionFile, file);
  assert.match(recovered.stderr, /^PI_REMOTE_LOCK_READY$/m);

  const bad = launch(other, { ...phone, PI_REMOTE_LOCK_DIR: file });
  assert.deepEqual(await bad.closed, [74, null], bad.stderr);
  assert.match(bad.stderr, /PI_REMOTE_LOCK_ERROR/);
});

test("reject stale claims before Pi can repair or recreate a file", { timeout: 15000 }, async t => {
  const { home, folder, file, header, phone, launch } = fixture(t);
  async function refuse(session, env = phone) {
    const rejected = launch(session, env);
    assert.deepEqual(await rejected.closed, [74, null], rejected.stderr);
    assert.match(rejected.stderr, /PI_REMOTE_LOCK_ERROR/);
    assert.doesNotMatch(rejected.stderr, /PI_REMOTE_LOCK_READY/);
  }
  await refuse(file, { ...phone, PI_REMOTE_EXPECT_ID: "stale" });
  await refuse(file, { ...phone, PI_REMOTE_EXPECT_CWD: folder });
  await refuse(["--session-id", "test"]);
  const duplicate = join(folder, "duplicate.jsonl");
  writeFileSync(duplicate, header);
  await refuse(file);
  unlinkSync(duplicate);
  assert.equal(readFileSync(file, "utf8"), header);
  const wrongProject = header.replace(home, folder);
  writeFileSync(file, wrongProject);
  await refuse(file);
  await refuse(file, {});
  assert.equal(readFileSync(file, "utf8"), wrongProject);
  writeFileSync(file, "");
  await refuse(file);
  assert.equal(readFileSync(file, "utf8"), "");
  unlinkSync(file);
  await refuse(file);
  assert.ok(!existsSync(file));
  const outside = join(home, "outside.jsonl");
  writeFileSync(outside, header);
  await refuse(outside);
  symlinkSync(outside, file);
  await refuse(file);
  assert.equal(readFileSync(outside, "utf8"), header);
});

test("guarded launcher rejects indirect startup selectors", async t => {
  const { launch } = fixture(t);
  for (const args of [["--session", "id"], ["--resume"], ["-c"], ["--session-id", "existing"]]) {
    const child = launch(args);
    assert.deepEqual(await child.closed, [64, null], child.stderr);
  }
});

test("guarded /resume cannot rename or delete a phone-owned session, including after /reload", { timeout: 20000 }, async t => {
  const { home, file, header, phone, launch } = fixture(t);
  const name = { type: "session_info", id: "abc", parentId: null, timestamp: new Date().toISOString(), name: "PickerTarget" };
  writeFileSync(file, `${header}\n${JSON.stringify(name)}\n`);
  const mobile = launch(file, phone);
  assert.equal((await mobile.rpc("get_state")).sessionFile, file);
  const before = readFileSync(file, "utf8");

  // A real PTY exercises Pi's bundled TUI, not another copy of its keybindings manager.
  const command = 'stty rows 42 cols 150; exec "$LAUNCHER" --offline --no-tools --no-mcp --no-extensions ' +
    '--agent-dir "$HOME/terminal" --session-dir "$HOME/sessions"';
  const tty = spawn("script", ["-qefc", command, "/dev/null"], {
    cwd: home, env: { HOME: home, TMPDIR: home, PATH: process.env.PATH, LAUNCHER: launcher,
      TERM: "xterm-256color", OPENAI_API_KEY: "unused" },
  });
  const closed = once(tty, "close");
  t.after(async () => { tty.kill(); await closed; });
  const output = on(tty.stdout.setEncoding("utf8"), "data", { close: ["end"] });
  async function input(keys, expected) {
    if (keys) tty.stdin.write(keys);
    let screen = "";
    while (!screen.includes(expected)) {
      const chunk = await output.next();
      assert.ok(!chunk.done, screen);
      screen += chunk.value[0];
      assert.doesNotMatch(screen, /Rename Session|Delete session\?|Session deleted|Session moved to trash|PI_REMOTE_LOCK_ERROR/);
    }
  }
  async function attempt(keys, open = "/resume\r") {
    await input(open, "PickerTarget");
    await input(keys + "\r", "Session already in use");
    assert.equal(readFileSync(file, "utf8"), before);
  }
  await input("", "index.mjs");
  await attempt("\x12Picker"); // Ctrl+R should leave us in search, not rename.
  await attempt("\x04"); // Ctrl+D
  await attempt("\x1b[127;5u"); // Ctrl+Backspace
  const config = join(home, "terminal", "keybindings.json");
  const bindings = JSON.stringify({
    "app.session.resume": "ctrl+b", "app.session.rename": "ctrl+a",
    "app.session.delete": "ctrl+e", "app.session.deleteNoninvasive": "ctrl+f",
  });
  writeFileSync(config, bindings);
  await input("/reload\r", "Reloaded keybindings");
  await attempt("\x01Picker", "\x02"); // Custom resume key must still work.
  await attempt("\x05");
  await attempt("\x06");
  assert.equal(readFileSync(config, "utf8"), bindings);
  tty.stdin.write("/quit\r");
  assert.deepEqual(await closed, [0, null]);
});

test("simultaneous terminal and phone claim has exactly one owner", { timeout: 15000 }, async t => {
  const { file, phone, launch } = fixture(t);
  const contenders = [launch(file), launch(file, phone)];
  const loser = await Promise.race(contenders.map(c => c.closed.then(() => c)));
  assert.deepEqual(await loser.closed, [75, null], loser.stderr);
  assert.doesNotMatch(loser.stderr, /PI_REMOTE_LOCK_READY/);
  const winner = contenders.find(c => c !== loser);
  assert.equal((await winner.rpc("get_state")).sessionFile, file);
  winner.child.stdin.end();
  assert.deepEqual(await winner.closed, [0, null]);
});
