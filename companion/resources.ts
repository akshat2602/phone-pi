import {constants} from 'node:fs';
import {open, opendir, realpath} from 'node:fs/promises';
import {basename, join, relative, resolve} from 'node:path';
import {estimateTokens, getAgentDir, stripFrontmatter} from '@earendil-works/pi-coding-agent';
import {branchCommand} from './branch.ts';

type Session = {status: string, pending?: unknown, permission?: unknown, messages?: {timestamp?: number}[]};
type Rpc = (type: string, fields?: object) => Promise<any>;
type Command = {name: string, description?: string, source: string, sourceInfo?: {path?: string}};

// These controls belong to the companion, not to invocable Pi commands.
const extensions = [
  {group: 'Extensions', name: 'shell-guard', control: 'guard', description: 'Check which host actions need permission.'},
  {group: 'Extensions', name: 'test-status', control: 'tests', description: 'Show a live test summary in the conversation.'},
];

const controls = [
  ['tree', 'Explore branches and fork a session.'],
  ['session', 'Inspect context, usage, and cost.'],
  ['compact', 'Summarize older context.'],
  ['model', 'Choose a model and thinking level.'],
].map(([name, description]) => ({group: 'Commands', name, description}));

async function projectPaths(dir: string) {
  const paths: string[] = [];
  const cwd = process.cwd();
  const privateDir = resolve(dir);
  let budget = 192 * 1024;

  // Keep the parent fd pinned: even a directory renamed to a symlink mid-walk
  // must not turn a completion request into a listing outside the project.
  async function visit(path: string, prefix: string, depth: number) {
    const fd = await open(path, constants.O_DIRECTORY | constants.O_NOFOLLOW);
    try {
      const parent = `/proc/self/fd/${fd.fd}`;
      for await (const entry of await opendir(parent)) {
        if (budget <= 0 || paths.length >= 3000) break;
        const name = entry.name;
        if (name.startsWith('.') || name === 'node_modules' || /[\p{Cc}\p{Cf}]/u.test(name)) continue;
        if (!entry.isDirectory() && !entry.isFile()) continue;
        if (join(cwd, prefix, name) === privateDir) continue;
        const value = prefix + name + (entry.isDirectory() ? '/' : '');
        budget -= Buffer.byteLength(JSON.stringify(value)) + 1;
        if (budget < 0) break;
        paths.push(value);
        if (entry.isDirectory() && depth < 16) {
          await visit(join(parent, name), value, depth + 1).catch(error => {
            if (!['EACCES', 'ENOENT', 'ENOTDIR', 'ELOOP'].includes(error.code)) throw error;
          });
        }
      }
    } finally {
      await fd.close();
    }
  }
  if (cwd !== privateDir) await visit(cwd, '', 0);
  return paths.sort();
}

async function templateText(path: string, limit: number) {
  const fd = await open(path, constants.O_NOFOLLOW | constants.O_NONBLOCK);
  try {
    const stat = await fd.stat();
    if (!stat.isFile() || stat.size > limit || await realpath(`/proc/self/fd/${fd.fd}`) !== path) return;
    const {buffer, bytesRead} = await fd.read(Buffer.alloc(stat.size));
    if (bytesRead === stat.size) return stripFrontmatter(buffer.toString('utf8')).trim();
  } finally {
    await fd.close();
  }
}

async function library(commands: Command[], dir: string, demo: boolean) {
  const agent = resolve(demo ? dir : getAgentDir());
  const project = resolve('.pi');
  const resources: {group: string, name: string, description: string, path?: string, text?: string}[] = [];
  let budget = 192 * 1024;
  for (const command of commands) {
    const group = command.source === 'skill' ? 'Skills' : command.source === 'prompt' ? 'Templates'
      : command.source === 'extension' ? 'Extensions' : undefined;
    if (!group || (group === 'Extensions' && command.name === branchCommand)) continue;
    const name = group === 'Skills' ? command.name.replace(/^skill:/, '') : command.name;
    if (!name || /[\s/\p{Cc}\p{Cf}]/u.test(name)) continue;
    const file = command.sourceInfo?.path;
    const root = file?.startsWith(agent + '/') ? agent : !demo && file?.startsWith(project + '/') ? project : undefined;
    const item: typeof resources[number] = {group, name, description: command.description ?? ''};
    if (file && root && resolve(file) === file) {
      item.path = root === project ? relative(process.cwd(), file) : relative(agent, file);
      // Only read installed prompt files, never a path supplied by the phone.
      if (group === 'Templates' && file === join(root, 'prompts', `${name}.md`) && budget > 0) {
        const text = await templateText(file, Math.min(budget, 32 * 1024)).catch(() => undefined);
        if (text) {
          item.text = text;
          budget -= Buffer.byteLength(text);
        }
      }
    } else if (file && !demo) item.path = basename(file);
    resources.push(item);
  }
  return [...resources, ...extensions, ...controls];
}

async function usage(session: Session, rpc: Rpc, after?: number) {
  const [stats, {messages}] = await Promise.all([rpc('get_session_stats'), rpc('get_messages')]);
  const {input, output, cacheRead, cacheWrite} = stats.tokens;
  const context = stats.contextUsage;
  // The selected branch retains prior turns even when Pi replaces them with a summary.
  let first = session.messages?.[0]?.timestamp, last = session.messages?.at(-1)?.timestamp;
  let conversation = 0, results = 0, instructions = 0;
  for (const message of messages) {
    const tokens = estimateTokens(message);
    if (message.role === 'system') instructions = tokens; // Only the latest system message applies.
    else if (message.role === 'toolResult' || message.role === 'bashExecution') results += tokens;
    else conversation += tokens;
    if (Number.isFinite(message.timestamp)) {
      first = Math.min(first ?? message.timestamp, message.timestamp);
      last = Math.max(last ?? message.timestamp, message.timestamp);
    }
  }
  const total = conversation + results + instructions;
  const used = context?.tokens ?? after ?? total;
  // Pi reports the overall token count, not its split. Fit its per-message
  // estimates to that count so the meter and available space always agree.
  if (total) {
    conversation = Math.round(conversation * used / total);
    results = Math.min(used - conversation, Math.round(results * used / total));
    instructions = used - conversation - results;
  }
  return {
    input, output, cacheRead, cacheWrite, cost: stats.cost, tools: stats.toolCalls,
    ...(first !== undefined && last !== undefined && {duration: last - first}),
    ...(context?.contextWindow && {window: context.contextWindow}),
    used, conversation, results, instructions, estimated: context?.tokens == null,
  };
}

export async function resources(action: string, _body: object, session: Session, rpc: Rpc, dir: string, demo: boolean) {
  switch (action) {
    case 'paths': return {paths: await projectPaths(dir)};
    case 'resources': return {resources: await library((await rpc('get_commands')).commands, dir, demo)};
    case 'usage': return usage(session, rpc);
    case 'compact': {
      const idle = () => session.status === 'idle' && !session.pending && !session.permission;
      if (!idle()) throw Error('Wait for Pi to finish before compacting.');
      // Pi's compact RPC implicitly aborts active work. Check both sides
      // immediately before sending, including queued prompts and auto-compaction.
      const state = await rpc('get_state');
      if (!idle() || state.isStreaming || state.isCompacting || state.pendingMessageCount)
        throw Error('Wait for Pi to finish before compacting.');
      const result = await rpc('compact');
      return usage(session, rpc, result.estimatedTokensAfter);
    }
    default: throw Error('Unknown resource action.');
  }
}
