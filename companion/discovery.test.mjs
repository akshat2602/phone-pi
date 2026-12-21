import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { existsSync, linkSync, mkdirSync, mkdtempSync, readFileSync, rmSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { pathToFileURL } from "node:url";
import { discover, sessionFolder } from "./discovery.ts";

function fixture(t) {
  const home = mkdtempSync(join(tmpdir(), "pi-discovery-"));
  const cwd = join(home, "project"), dir = join(home, "private"), agent = join(home, "agent");
  for (const folder of [join(cwd, ".pi"), dir, agent]) mkdirSync(folder, { recursive: true });
  const vars = ["HOME", "PI_CODING_AGENT_DIR", "PI_CODING_AGENT_SESSION_DIR", "PI_REMOTE_SESSION_DIR"];
  const before = { ...process.env };
  process.env.HOME = home;
  process.env.PI_CODING_AGENT_DIR = agent;
  delete process.env.PI_CODING_AGENT_SESSION_DIR;
  delete process.env.PI_REMOTE_SESSION_DIR;
  t.after(() => {
    for (const key of vars) {
      if (before[key] === undefined) delete process.env[key];
      else process.env[key] = before[key];
    }
    rmSync(home, { recursive: true, force: true });
  });
  return { home, cwd, dir, agent };
}

test("Pi directory precedence, canonical project, and separate demo store", async t => {
  const { home, cwd, dir, agent } = fixture(t);
  const folder = () => sessionFolder(cwd, dir, false);
  const encoded = `--${cwd.slice(1).replaceAll("/", "-")}--`;
  assert.equal(folder(), join(agent, "sessions", encoded));
  assert.deepEqual(await discover(cwd, dir, false), { folder: folder(), sessions: [] });
  assert.ok(!existsSync(folder()), "reading a missing store should not create it");
  mkdirSync(folder(), { recursive: true });
  for (const [id, project] of [["local", cwd], ["foreign", home]]) {
    writeFileSync(join(folder(), id + ".jsonl"), JSON.stringify({ type: "session", id, cwd: project }));
  }
  assert.deepEqual((await discover(cwd, dir, false)).sessions.map(s => s.id), ["local"]);
  writeFileSync(join(agent, "settings.json"), JSON.stringify({ sessionDir: "~/global" }));
  assert.equal(folder(), join(home, "global"));
  writeFileSync(join(cwd, ".pi/settings.json"), JSON.stringify({ sessionDir: "local" }));
  assert.equal(folder(), join(cwd, "local"));
  process.env.PI_CODING_AGENT_SESSION_DIR = pathToFileURL(join(home, "env dir")).href;
  assert.equal(folder(), join(home, "env dir"));
  process.env.PI_REMOTE_SESSION_DIR = "~/explicit";
  assert.equal(folder(), join(home, "explicit"));
  assert.equal(sessionFolder(cwd, dir, true), join(dir, "sessions"));
  symlinkSync(agent, join(dir, "sessions"));
  assert.throws(() => sessionFolder(cwd, dir, true), /private project/);
});

test("read-only SDK summaries omit duplicate IDs, other projects, unsafe files and history", async t => {
  const { home, cwd, dir } = fixture(t);
  const folder = join(home, "store");
  mkdirSync(folder);
  process.env.PI_CODING_AGENT_SESSION_DIR = folder;
  const alias = join(home, "project-alias");
  symlinkSync(cwd, alias);
  const header = (id, project = cwd) => ({ type: "session", version: 3, id, cwd: project, timestamp: "2025-01-01T00:00:00Z" });
  const timestamp = Date.parse("2025-02-01T00:00:00Z");
  const message = (role, content) => ({ type: "message", message: { role, content, timestamp } });
  function save(name, ...entries) {
    const file = join(folder, name + ".jsonl");
    writeFileSync(file, entries.map(e => JSON.stringify(e)).join("\n"));
    return file;
  }
  const file = save("not-a-uuid", header("real", alias), message("user", "First\n request"),
    message("assistant", "secret history"), { type: "session_info", name: " Named session " });
  const original = readFileSync(file);
  save("other", header("wrong", home));
  save("missing", header("unknown", join(home, "deleted")));
  save("broken", header(null));
  save("duplicate", header("reused"));
  save("second", header("reused"));
  const empty = save("empty", header("new"));
  const expected = [
    { file, id: "real", title: "Named session", updated: timestamp, count: 2 },
    { file: empty, id: "new", title: "(no messages)", updated: Date.parse("2025-01-01T00:00:00Z"), count: 0 },
  ];
  assert.deepEqual(await discover(cwd, dir, false), { folder, sessions: expected });
  const outside = join(home, "outside.jsonl");
  writeFileSync(outside, JSON.stringify(header("escaped")));
  symlinkSync(outside, join(folder, "link.jsonl"));
  linkSync(outside, join(folder, "hardlink.jsonl"));
  execFileSync("mkfifo", [join(folder, "pipe.jsonl")]);
  assert.deepEqual(await discover(alias, dir, false), { folder, sessions: expected });
  assert.deepEqual(readFileSync(file), original);
  assert.deepEqual((await discover(cwd, dir, true)).sessions, []);
  mkdirSync(join(dir, "sessions"));
  writeFileSync(join(dir, "sessions/demo.jsonl"), [header("demo"), message("user", "First\n request")].map(e => JSON.stringify(e)).join("\n"));
  const demo = await discover(cwd, dir, true);
  assert.equal(demo.sessions.length, 1);
  assert.equal(demo.sessions[0].title, "First request");
});
