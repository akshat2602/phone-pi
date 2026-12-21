import { lstatSync, mkdtempDisposableSync, readdirSync, realpathSync, symlinkSync } from "node:fs";
import { homedir, tmpdir } from "node:os";
import { basename, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { SessionManager, SettingsManager } from "@earendil-works/pi-coding-agent";
import { canonical, matchesProject } from "./ownership/files.mjs";

export function sessionFolder(cwd: string, dir: string, demo: boolean): string {
  if (demo) {
    const folder = join(canonical(resolve(dir)), "sessions");
    if (canonical(folder) !== folder) throw new Error("Demo sessions must stay in private project storage.");
    return folder;
  }
  const project = realpathSync(cwd);
  let folder = process.env.PI_REMOTE_SESSION_DIR || process.env.PI_CODING_AGENT_SESSION_DIR
    || SettingsManager.create(project).getSessionDir() || SessionManager.create(project).getSessionDir();
  if (folder === "~" || folder.startsWith("~/")) folder = join(homedir(), folder.slice(1));
  if (folder.startsWith("file://")) folder = fileURLToPath(folder);
  return canonical(resolve(project, folder));
}

function regular(file: string) {
  const stat = lstatSync(file, { throwIfNoEntry: false });
  return stat?.isFile() && stat.nlink === 1;
}

async function list(project: string, folder: string) {
  if (!lstatSync(folder, { throwIfNoEntry: false })) return [];
  const files = readdirSync(folder).filter(name => name.endsWith(".jsonl"));
  const safe = files.filter(name => regular(join(folder, name)));
  if (safe.length !== files.length) {
    // Pi follows every *.jsonl, including pipes and links outside the store.
    using view = mkdtempDisposableSync(join(tmpdir(), "pi-remote-list-"));
    for (const name of safe) symlinkSync(join(folder, name), join(view.path, name));
    return await SessionManager.listAll(view.path);
  }
  // For custom stores list() compares cwd strings before we can resolve symlinks.
  // With an explicit directory listAll reads just that directory, never other stores.
  return folder === SessionManager.create(project).getSessionDir()
    ? SessionManager.list(project, folder) : SessionManager.listAll(folder);
}

export async function discover(cwd: string, dir: string, demo: boolean) {
  const project = realpathSync(cwd);
  const folder = sessionFolder(project, dir, demo);
  const entries = (await list(project, folder)).filter(info =>
    typeof info.id === "string" && info.id && !info.id.includes("\0") && matchesProject(info.cwd, project));
  if (canonical(folder) !== folder) throw new Error("Session directory changed during discovery.");
  const seen = new Set<string>(), duplicates = new Set<string>();
  for (const { id } of entries) {
    if (seen.has(id)) duplicates.add(id);
    seen.add(id);
  }
  const sessions = entries.flatMap(info => {
    const file = join(folder, basename(info.path));
    if (duplicates.has(info.id) || !regular(file)) return [];
    const title = (info.name || info.firstMessage).replace(/\s+/g, " ").trim().slice(0, 80);
    return [{ file, id: info.id, title: title || "New session", updated: info.modified.getTime(), count: info.messageCount }];
  });
  return { folder, sessions };
}
