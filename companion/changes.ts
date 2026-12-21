import { execFile } from "node:child_process";
import { constants } from "node:fs";
import { copyFile, mkdir, mkdtemp, open, readdir, readlink, realpath, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { delimiter, isAbsolute, join, relative } from "node:path";
import { promisify } from "node:util";

type Change = { path: string; start: number; lines: string[] };
type GitError = Error & { code?: number | string; stderr?: string };
const run = promisify(execFile);
const maxBytes = 2 * 1024 * 1024;
const hunk = /^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@/;
const filename = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });

async function git(cwd: string, args: string[], extra: NodeJS.ProcessEnv = {}) {
  // Use the caller's PATH, but never resolve Git relative to the selected project.
  const PATH = (process.env.PATH ?? "").split(delimiter).filter(isAbsolute).join(delimiter) || "/usr/bin:/bin";
  const env = {
    PATH, LC_ALL: "C", GIT_OPTIONAL_LOCKS: "0", GIT_NO_LAZY_FETCH: "1",
    GIT_NO_REPLACE_OBJECTS: "1", GIT_TERMINAL_PROMPT: "0", GIT_CONFIG_NOSYSTEM: "1",
    GIT_CONFIG_GLOBAL: "/dev/null", GIT_ATTR_NOSYSTEM: "1", ...extra,
  };
  return (await run("git", [
    "--no-pager", "--literal-pathspecs", "-c", "core.fsmonitor=false", "-c", "core.quotePath=false", ...args,
  ], { cwd, env, encoding: "buffer", timeout: 8_000, maxBuffer: maxBytes })).stdout;
}

function unquote(name: string) {
  if (!name.startsWith('"')) return name;
  const escaped: Record<string, string> = { a: "\x07", b: "\b", t: "\t", n: "\n", v: "\v", f: "\f", r: "\r" };
  return name.slice(1, -1).replace(/\\([0-7]{3}|.)/g, (_, char: string) =>
    char.length === 3 ? String.fromCharCode(parseInt(char, 8)) : escaped[char] ?? char);
}

function parsePatch(patch: Buffer, prefix: string) {
  const files = new Map<string, Change>();
  let file: Change | undefined;
  let inHunk = false;
  // Split only on LF. Decode names separately so an invalid path can't look like another file.
  for (const line of patch.toString("latin1").split("\n")) {
    if (line.startsWith("diff --git ")) {
      // With renames disabled, the a/ and b/ header names have equal length, even when quoted.
      const names = line.slice("diff --git ".length);
      const path = filename.decode(Buffer.from(unquote(names.slice((names.length + 1) / 2)).slice(2), "latin1"));
      if (!path.startsWith(prefix)) throw new Error("Git patch left the selected project");
      const local = path.slice(prefix.length);
      file = files.get(local) ?? { path: local, start: 1, lines: [] };
      files.set(local, file);
      inHunk = false;
    } else if (file) {
      const match = hunk.exec(line);
      if (match) {
        if (!file.lines.length) file.start = Math.max(1, Number(match[1]));
        file.lines.push(Buffer.from(line, "latin1").toString("utf8"));
        inHunk = true;
      } else if (inHunk && /^[+ -]/.test(line)) file.lines.push(Buffer.from(line, "latin1").toString("utf8"));
    }
  }
  return files;
}

function gitPathListEntry(path: string) {
  return `"${path.replace(/[\x01-\x1f\x7f\\"]/g, char =>
    `\\${char.charCodeAt(0).toString(8).padStart(3, "0")}`)}"`;
}

async function readUntracked(root: string, path: string, budget: number) {
  const parts = path.split("/");
  if (parts.some(part => !part || part === "." || part === ".." || part === ".git")) return null;
  const dirs = [];
  try {
    // Resolve each component relative to a pinned directory; never follow a worktree symlink.
    let parent = root;
    for (const part of ["", ...parts.slice(0, -1)]) {
      const dir = await open(part ? `${parent}/${part}` : parent, constants.O_DIRECTORY | constants.O_NOFOLLOW);
      dirs.push(dir);
      parent = `/proc/self/fd/${dir.fd}`;
    }
    const leaf = `${parent}/${parts.at(-1)}`;
    try {
      const fd = await open(leaf, constants.O_NOFOLLOW | constants.O_NONBLOCK);
      try {
        const info = await fd.stat();
        if (!info.isFile()) return null;
        if (info.size > budget) throw new Error("Git changes exceed the review size limit");
        const data = Buffer.alloc(info.size + 1);
        let offset = 0;
        while (offset < data.length) {
          const { bytesRead } = await fd.read(data, offset, data.length - offset, offset);
          if (!bytesRead) break;
          offset += bytesRead;
        }
        if (offset > info.size) throw new Error("File changed while reading Git changes");
        return data.subarray(0, offset);
      } finally { await fd.close(); }
    } catch (error) {
      if ((error as NodeJS.ErrnoException).code === "ELOOP") return await readlink(leaf, { encoding: "buffer" });
      throw error;
    }
  } catch (error) {
    if (["ENOENT", "ENOTDIR", "ENXIO"].includes((error as NodeJS.ErrnoException).code ?? "")) return null;
    throw error;
  } finally {
    for (const dir of dirs.reverse()) await dir.close();
  }
}

export async function changes(cwd: string): Promise<{ files: Change[]; branch?: string }> {
  const selected = await realpath(cwd);
  const line = (data: Buffer) => data.toString("utf8").replace(/\n$/, "");
  const project = (args: string[], extra?: NodeJS.ProcessEnv) => git(selected, args, extra).then(line);
  let root: string;
  try {
    root = await realpath(await project(["rev-parse", "--show-toplevel"]));
  } catch (error) {
    if (/not a git repository|must be run in a work tree/.test(String((error as GitError).stderr))) return { files: [] };
    throw error;
  }
  const scope = relative(root, selected);
  if (scope === ".." || scope.startsWith("../") || isAbsolute(scope)) throw new Error("Selected project is outside the Git worktree");
  const prefix = scope ? `${scope}/` : "";
  const home = process.env.HOME ?? "";
  const xdg = process.env.XDG_CONFIG_HOME || (home ? join(home, ".config") : "");
  const configEnv = { HOME: home, XDG_CONFIG_HOME: xdg, GIT_CONFIG_NOSYSTEM: "0", GIT_CONFIG_GLOBAL: undefined };
  const [gitDir, index, objects, exclude, format, head, globalExclude, branch] = await Promise.all([
    project(["rev-parse", "--absolute-git-dir"]),
    ...["index", "objects", "info/exclude"].map(path => project(["rev-parse", "--path-format=absolute", "--git-path", path])),
    project(["rev-parse", "--show-object-format"]),
    project(["rev-parse", "--verify", "--quiet", "HEAD"]).catch((error: GitError) => {
      if (error.code === 1) return "";
      throw error;
    }),
    project(["config", "--path", "--get", "core.excludesFile"], configEnv).catch((error: GitError) => {
      if (error.code === 1) return xdg ? join(xdg, "git", "ignore") : "";
      throw error;
    }),
    project(["branch", "--show-current"]).catch(() => ""),
  ]);

  const tempRoot = await realpath(tmpdir());
  const tempFromRepo = relative(root, tempRoot);
  if (!(tempFromRepo === ".." || tempFromRepo.startsWith("../"))) throw new Error("Git review needs a temporary directory outside the project");
  const scratch = await mkdtemp(join(tempRoot, "pi-changes-"));
  try {
    // Real config can run clean filters, and even read-only Git can freshen a split index.
    // Diff with private metadata and a read-only alternate object store instead.
    await git(scratch, ["init", "--bare", "--quiet", "--template=", `--object-format=${format}`]);
    const copyIfPresent = (src: string, dest: string) => copyFile(src, dest).catch((error: NodeJS.ErrnoException) => {
      if (error.code !== "ENOENT") throw error;
    });
    await mkdir(join(scratch, "info"), { recursive: true });
    await copyIfPresent(index, join(scratch, "index"));
    await copyIfPresent(exclude, join(scratch, "info", "exclude"));
    for (const name of await readdir(gitDir)) {
      if (/^sharedindex\.[0-9a-f]+$/.test(name)) await copyIfPresent(join(gitDir, name), join(scratch, name));
    }
    const isolated = (...args: string[]) => git(root, [
      `--git-dir=${scratch}`, `--work-tree=${root}`,
      ...(globalExclude ? ["-c", `core.excludesFile=${isAbsolute(globalExclude) ? globalExclude : join(root, globalExclude)}`] : []),
      ...args,
    ], { GIT_ALTERNATE_OBJECT_DIRECTORIES: gitPathListEntry(objects) });
    const base = head || line(await isolated("hash-object", "-t", "tree", "/dev/null"));
    const [patch, others] = await Promise.all([
      isolated("diff", "--patch", "--no-color", "--no-ext-diff", "--no-textconv", "--no-renames",
        "--ignore-submodules=all", "--src-prefix=a/", "--dst-prefix=b/", base, "--", scope || "."),
      isolated("ls-files", "-z", "--others", "--exclude-standard", "--", scope || "."),
    ]);
    const files = parsePatch(patch, prefix);
    let budget = maxBytes - patch.length - others.length;
    if (budget < 0) throw new Error("Git changes exceed the review size limit");
    let end: number;
    for (let offset = 0; (end = others.indexOf(0, offset)) !== -1; offset = end + 1) {
      const path = filename.decode(others.subarray(offset, end));
      if (!path.startsWith(prefix)) throw new Error("Git path left the selected project");
      const local = path.slice(prefix.length);
      const data = await readUntracked(selected, local, budget);
      if (!data) continue;
      budget -= data.length;
      if (budget < 0) throw new Error("Git changes exceed the review size limit");
      const contents = data.toString("utf8").replace(/\n$/, "");
      const lines = !data.length || data.includes(0) ? [] : contents.split("\n").map(text => `+${text}`);
      const tracked = files.get(local);
      if (!tracked) files.set(local, { path: local, start: 1, lines });
      else if (lines.length) {
        tracked.lines.push(`@@ -0,0 +1,${lines.length} @@`);
        for (const line of lines) tracked.lines.push(line);
      }
    }
    const result = { files: [...files.values()], ...(branch ? { branch } : {}) };
    if (Buffer.byteLength(JSON.stringify(result)) > maxBytes) throw new Error("Git changes exceed the review size limit");
    return result;
  } finally {
    await rm(scratch, { recursive: true, force: true });
  }
}
