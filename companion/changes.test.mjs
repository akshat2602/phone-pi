import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdir, mkdtemp, readFile, readdir, rm, stat, symlink, utimes, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { changes } from "./changes.ts";

async function fixture(t, init = true) {
  const temp = await mkdtemp(join(tmpdir(), "pi-changes-test-"));
  t.after(() => rm(temp, { recursive: true, force: true }));
  const cwd = join(temp, "project");
  await mkdir(cwd);
  const git = (...args) => execFileSync("git", [
    "-c", "user.name=Review", "-c", "user.email=review@example.test", ...args,
  ], { cwd, encoding: "utf8", env: { ...process.env, GIT_CONFIG_GLOBAL: "/dev/null", GIT_CONFIG_NOSYSTEM: "1" } });
  if (init) git("init", "--quiet", "--template=", "--initial-branch=review/start");
  const write = (path, data) => writeFile(join(cwd, path), data);
  return { temp, cwd, git, write, diff: () => changes(cwd) };
}

test("changes reads staged, unstaged and untracked patches with real hunk coordinates", async t => {
  const { git, write, diff, cwd } = await fixture(t);
  const filename = "line\nname 'é'.txt";
  const original = Array.from({ length: 24 }, (_, i) => `line ${i + 1}`);
  await write(filename, original.join("\n") + "\n");
  await write("deleted", "gone\n");
  await write("recreated", "before\n");
  await write("staged", "old\n");
  await write(".gitignore", "*.ignored\n");
  git("add", ".");
  git("commit", "-qm", "base");
  await write(filename, original.map((line, i) => [4, 21].includes(i) ? `${line} changed` : line).join("\n") + "\n");
  await write("staged", "staged\n");
  git("add", "staged");
  await write("staged", "staged then edited\n");
  await rm(join(cwd, "deleted"));
  git("rm", "--", "recreated");
  await write("recreated", "after\n");
  await write("-untracked name", "one\n\ntwo");
  await write("image.bin", Buffer.from([0, 2, 5]));
  await write("private.ignored", "excluded value");

  const result = new Map((await diff()).files.map(file => [file.path, file]));
  assert.deepEqual([...result.keys()].sort(), ["-untracked name", "deleted", "image.bin", filename, "recreated", "staged"].sort());
  assert.deepEqual(result.get(filename), {
    path: filename, start: 2,
    lines: [
      "@@ -2,7 +2,7 @@ line 1", " line 2", " line 3", " line 4", "-line 5", "+line 5 changed", " line 6", " line 7", " line 8",
      "@@ -19,6 +19,6 @@ line 18", " line 19", " line 20", " line 21", "-line 22", "+line 22 changed", " line 23", " line 24",
    ],
  });
  assert.deepEqual(result.get("deleted"), { path: "deleted", start: 1, lines: ["@@ -1 +0,0 @@", "-gone"] });
  assert.deepEqual(result.get("recreated").lines, ["@@ -1 +0,0 @@", "-before", "@@ -0,0 +1,1 @@", "+after"]);
  assert.deepEqual(result.get("staged").lines, ["@@ -1 +1 @@", "-old", "+staged then edited"]);
  assert.deepEqual(result.get("-untracked name").lines, ["+one", "+", "+two"]);
  assert.deepEqual(result.get("image.bin").lines, []);
});

test("changes does not run repository filters or touch a split index, and only reads the selected folder", async t => {
  const { cwd, git, temp, write } = await fixture(t);
  await mkdir(join(cwd, ".git", "info"));
  await mkdir(join(cwd, "selected"));
  await write(".git/info/exclude", "exclude-me\n");
  await write(".gitattributes", "selected/live filter=review diff=review\n");
  await write("selected/live", "original\n");
  await write("outside", "unchanged\n");
  git("add", ".");
  git("commit", "-qm", "base");
  git("update-index", "--split-index");
  const marker = join(temp, "filter-ran");
  git("config", "filter.review.clean", `touch '${marker}'; cat`);
  git("config", "diff.review.textconv", `touch '${marker}'; cat`);
  git("config", "diff.external", `touch '${marker}'`);
  git("config", "core.fsmonitor", `touch '${marker}'`);
  const index = join(cwd, ".git", "index");
  const indexBefore = await readFile(index);
  const sharedIndex = (await readdir(join(cwd, ".git"))).find(name => name.startsWith("sharedindex."));
  const sharedPath = join(cwd, ".git", sharedIndex);
  await utimes(sharedPath, 1, 1);
  const sharedBefore = (await stat(sharedPath)).mtimeMs;
  await write("selected/live", "edited\n");
  await write("selected/exclude-me", "excluded\n");
  await write("outside", "unrelated\n");
  const secret = join(temp, "outside-secret");
  await writeFile(secret, "not part of the working tree");
  await symlink(secret, join(cwd, "selected", "link"));
  assert.deepEqual(await changes(join(cwd, "selected")), {
    branch: "review/start",
    files: [
      { path: "live", start: 1, lines: ["@@ -1 +1 @@", "-original", "+edited"] },
      { path: "link", start: 1, lines: [`+${secret}`] },
    ],
  });
  await assert.rejects(stat(marker), { code: "ENOENT" });
  assert.equal((await stat(sharedPath)).mtimeMs, sharedBefore);
  assert.deepEqual(await readFile(index), indexBefore);
});

test("changes supports an unborn branch and returns an empty list outside Git", async t => {
  const outside = await fixture(t, false);
  assert.deepEqual(await outside.diff(), { files: [] });
  const { git, write, diff } = await fixture(t);
  assert.deepEqual(await diff(), { files: [], branch: "review/start" });
  await write("fresh", "first\n");
  git("add", "fresh");
  await write("fresh", "first\nnext\n");
  assert.deepEqual(await diff(), {
    branch: "review/start",
    files: [{ path: "fresh", start: 1, lines: ["@@ -0,0 +1,2 @@", "+first", "+next"] }],
  });
});

test("changes omits the branch with a detached HEAD but still reviews files", async t => {
  const { git, write, diff } = await fixture(t);
  git("commit", "--allow-empty", "-qm", "base");
  git("checkout", "--quiet", "--detach");
  await write("fresh", "first\n");
  assert.deepEqual(await diff(), { files: [{ path: "fresh", start: 1, lines: ["+first"] }] });
});
