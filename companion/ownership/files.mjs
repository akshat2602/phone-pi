import { closeSync, constants, fstatSync, lstatSync, openSync, readSync, realpathSync } from "node:fs";
import { basename, dirname, isAbsolute, join } from "node:path";
import { StringDecoder } from "node:string_decoder";

// Pi doesn't create a new session (or even its directory) until a turn is saved.
export function canonical(path) {
  if (!lstatSync(path, { throwIfNoEntry: false })) return join(canonical(dirname(path)), basename(path));
  return realpathSync(path);
}

export function matchesProject(cwd, project) {
  if (typeof cwd !== "string" || !isAbsolute(cwd)) return false;
  try {
    return realpathSync(cwd) === project;
  } catch {
    return false;
  }
}

// Never use SessionManager.open for validation: it can repair or migrate the file.
export function readHeader(file) {
  const fd = openSync(file, constants.O_RDONLY | constants.O_NOFOLLOW | constants.O_NONBLOCK);
  try {
    const stat = fstatSync(fd);
    if (!stat.isFile() || stat.nlink !== 1) throw new Error("Expected a regular session file.");
    const chunk = Buffer.allocUnsafe(4096);
    const decoder = new StringDecoder("utf8");
    let pending = "";
    // Pi skips malformed/blank lines and scans at most 1 MiB for the first entry.
    const limit = Math.min(stat.size, 1024 * 1024);
    for (let scanned = 0; scanned < limit;) {
      const n = readSync(fd, chunk);
      if (!n) break;
      scanned += n;
      const lines = (pending + decoder.write(chunk.subarray(0, n))).split("\n");
      if (scanned < stat.size) pending = lines.pop();
      for (const line of lines) {
        let header;
        try { header = JSON.parse(line); } catch { continue; }
        if (!header) continue;
        if (header.type === "session" && typeof header.id === "string" && header.id) return header;
        return null;
      }
    }
    return null;
  } finally {
    closeSync(fd);
  }
}
