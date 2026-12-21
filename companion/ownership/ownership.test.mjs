import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { once } from "node:events";
import { existsSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { createInterface } from "node:readline";
import test from "node:test";
import { fileURLToPath } from "node:url";

const extension = new URL("./index.mjs", import.meta.url);

test("Pi ownership across independent agent directories", { timeout: 30000 }, async t => {
  const home = mkdtempSync(join(process.env.TMPDIR || "/tmp", "pi-ownership-"));
  const file = join(home, "session.jsonl");
  const alias = join(home, "alias.jsonl");
  const other = join(home, "not-yet-created.jsonl");
  const header = JSON.stringify({ type: "session", version: 3, id: "test", timestamp: new Date().toISOString(), cwd: home });
  writeFileSync(file, `${header}\n`);
  symlinkSync(file, alias);
  const children = [];
  t.after(async () => {
    for (const { child } of children) child.kill("SIGKILL");
    await Promise.all(children.map(c => c.closed));
    rmSync(home, { recursive: true, force: true });
  });

  function launch(session, env = {}) {
    // A dummy credential lets offline Pi initialize RPC. Never send a prompt.
    const child = spawn("pi", ["--offline", "--mode", "rpc", "--no-mcp", "--no-extensions",
      "-e", fileURLToPath(extension), "--agent-dir", join(home, `agent-${children.length}`), "--session", session], {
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

  const phone = { PI_REMOTE_OWNER: "phone" };
  const terminal = launch(file);
  assert.equal((await terminal.rpc("get_state")).sessionFile, file);
  const before = readFileSync(file, "utf8");
  const denied = launch(alias, phone);
  assert.deepEqual(await denied.closed, [75, null], denied.stderr);
  assert.match(denied.stderr, /PI_REMOTE_LOCK_BUSY/);
  assert.doesNotMatch(denied.stderr, /PI_REMOTE_LOCK_READY/);
  assert.equal(readFileSync(file, "utf8"), before);

  const mobile = launch(other, phone);
  assert.equal((await mobile.rpc("get_state")).sessionFile, other);
  assert.match(mobile.stderr, /^PI_REMOTE_LOCK_READY$/m);
  assert.ok(!existsSync(other));
  assert.deepEqual(await mobile.rpc("switch_session", { sessionPath: file }), { cancelled: true });
  assert.equal((await mobile.rpc("get_state")).sessionFile, other);
  assert.equal(readFileSync(file, "utf8"), before);
  terminal.child.stdin.end();
  assert.deepEqual(await terminal.closed, [0, null]);
  assert.deepEqual(await mobile.rpc("switch_session", { sessionPath: file }), { cancelled: false });
  assert.equal((await mobile.rpc("get_state")).sessionFile, file);
  const next = launch(other);
  assert.equal((await next.rpc("get_state")).sessionFile, other);
  assert.deepEqual(await next.rpc("new_session"), { cancelled: false });
  const fresh = (await next.rpc("get_state")).sessionFile;
  assert.notEqual(fresh, other);
  assert.deepEqual(await mobile.rpc("switch_session", { sessionPath: fresh }), { cancelled: true });

  // Preload must stop even the initial missing-newline repair before -e runs.
  writeFileSync(file, header);
  const preload = { NODE_OPTIONS: `--import=${extension.href}` };
  const blocked = launch(file, preload);
  assert.deepEqual(await blocked.closed, [75, null], blocked.stderr);
  assert.equal(readFileSync(file, "utf8"), header);
  mobile.child.kill("SIGKILL");
  assert.deepEqual(await mobile.closed, [null, "SIGKILL"]);
  const recovered = launch(file, { ...preload, ...phone });
  assert.equal((await recovered.rpc("get_state")).sessionFile, file);
  assert.match(recovered.stderr, /^PI_REMOTE_LOCK_READY$/m);

  const bad = launch(other, { ...phone, PI_REMOTE_LOCK_DIR: file });
  assert.deepEqual(await bad.closed, [74, null], bad.stderr);
  assert.match(bad.stderr, /PI_REMOTE_LOCK_ERROR/);
});
