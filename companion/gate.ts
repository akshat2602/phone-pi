import {lstatSync,realpathSync,statSync} from 'node:fs';
import {lstat,readdir} from 'node:fs/promises';
import {homedir} from 'node:os';
import {isAbsolute,join,relative,resolve,sep} from 'node:path';
import {fileURLToPath,pathToFileURL} from 'node:url';
import {createLsToolDefinition,type ExtensionAPI} from '@earendil-works/pi-coding-agent';

function inside(project:string,target:string) {
  const rel = relative(project,target);
  return !isAbsolute(rel) && rel!=='..' && !rel.startsWith(`..${sep}`);
}

function projectPath(project:string,tool:string,path:unknown) {
  if (path===undefined && tool!=='read') path='.';
  if (typeof path!=='string' || (!path && tool==='read')) return;
  // Match Pi 1.10's POSIX tool path normalization before checking containment.
  let normalized = path.replace(/[\u00A0\u2000-\u200A\u202F\u205F\u3000]/g,' ').replace(/^@/,'');
  if (normalized==='~' || normalized.startsWith('~/')) normalized=join(homedir(),normalized.slice(2));
  else if (normalized.startsWith('file://')) normalized=fileURLToPath(normalized);
  const requested = resolve(project,normalized);
  if (!inside(project,requested)) return;
  // shortcut: validation and tool I/O are separate; hostile local renames need a filesystem sandbox.
  const target = realpathSync(requested);
  if (!inside(project,target)) return;
  const info = statSync(target);
  if (tool==='read' ? info.isFile() : info.isDirectory() || (tool==='grep' && info.isFile())) {
    // A file URL keeps the verified path literal when Pi normalizes it again.
    return pathToFileURL(target).href;
  }
}

// --no-approve concerns project trust, not individual tool calls.
export default function gate(pi:ExtensionAPI) {
  let project:string|undefined;
  let bashHasPrefix = false;
  // Each child owns exactly one identity. The companion opens forks separately.
  pi.on('session_before_switch',()=>({cancel:true}));
  pi.on('session_before_fork',()=>({cancel:true}));
  pi.on('tool_call',async ({toolName,input},ctx)=>{
    if (!project || ctx.cwd!==project) return {block:true,reason:'Pi Remote could not verify the selected project'};
    if (['read','grep','find','ls'].includes(toolName)) {
      try {
        // Pi 1.10's grep and find invoke rg and fd without following directory symlinks.
        const path = projectPath(project,toolName,input.path);
        if (path) {
          input.path = path;
          return;
        }
      } catch {}
      return {block:true,reason:`${toolName} is limited to existing paths inside the selected project`};
    }
    if (toolName==='phone_control') return;
    if (toolName==='bash' && bashHasPrefix) {
      return {block:true,reason:'Bash is unavailable on the phone while shellCommandPrefix is configured'};
    }
    const action = ['bash','powershell'].includes(toolName) && 'command' in input && typeof input.command==='string'
      ? input.command : JSON.stringify(input,null,2);
    const allowed = await ctx.ui.confirm(`Allow ${toolName} once?`,action,
      {signal:ctx.signal,timeout:120000}).catch(()=>false);
    if (!allowed) return {block:true,reason:'Denied on the phone'};
  });
  pi.on('session_start',(_event,ctx)=>{
    const cwd = realpathSync(process.cwd());
    if (ctx.cwd!==cwd || (process.env.PI_REMOTE_EXPECT_CWD ?? cwd)!==cwd) return;
    // Pi captures the effective settings when building the bash tool, including on reload.
    bashHasPrefix = !!pi.getSettings().shellCommandPrefix;
    if (pi.getAllTools().some(tool=>tool.name==='ls' && tool.sourceInfo?.source==='builtin')) {
      // The stock ls stats child symlinks; list the link without inspecting its target.
      pi.registerTool({...createLsToolDefinition(cwd,{operations:{
        exists:path=>!!lstatSync(path,{throwIfNoEntry:false}),
        stat:lstat,
        readdir,
      }}),defaultActive:false});
    }
    project = cwd;
    process.stderr.write('PI_REMOTE_GUARD_READY\n');
  });
}
