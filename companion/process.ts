import {spawn} from 'node:child_process';
import {randomUUID} from 'node:crypto';
import {homedir} from 'node:os';
import {dirname,join} from 'node:path';
import type {Readable} from 'node:stream';

// U+2028 and U+2029 inside a JSON string are payload, not record boundaries.
function lines(stream:Readable, receive:(line:string)=>void) {
  let tail = '';
  stream.setEncoding('utf8').on('data',(chunk:string)=>{
    const parts = chunk.split('\n');
    parts[0] = tail+parts[0];
    tail = parts.pop()!;
    for (const line of parts) receive(line);
  });
}

type Options = {cwd:string,dir:string,demo:boolean,folder:string,id:string,file?:string};
type Request = PromiseWithResolvers<unknown> & {command:string,timer:NodeJS.Timeout};

// Prompt preflight can itself compact or run an extension command. Its
// disposition, not completion of the resulting agent run, ends this deadline.
function deadline(command:string) {
  if (command==='compact' || command==='prompt') return 30*60_000;
  if (command==='abort' || command==='set_model') return 3*60_000;
  return 30_000;
}

export function startPi({cwd,dir,demo,folder,id,file}:Options, event:(value:object)=>void) {
  const args = ['--mode','rpc','--offline','--no-mcp','--no-approve',
    '-e',join(import.meta.dirname,'gate.ts'),'-e',join(import.meta.dirname,'ownership/index.mjs'),
    '-e',join(import.meta.dirname,'phone.ts'),'-e',join(import.meta.dirname,'branch.ts'),
    '--session-dir',folder,...(file?['--session',file]:['--session-id',id])];
  if (demo) args.push('--no-extensions','--no-builtin-tools','--no-skills','--no-prompt-templates','--no-context-files',
    '--agent-dir',dir,'--model','local/fixture');
  const env = demo ? {HOME:dir,PATH:process.env.PATH,TMPDIR:process.env.TMPDIR,
    PI_REMOTE_LOCK_DIR:process.env.PI_REMOTE_LOCK_DIR??join(homedir(),'.local/state/pi-remote/locks')
  } : process.env;
  const child = spawn('pi',args,{cwd,env:{...env,
    NODE_OPTIONS:`--import=${new URL('./ownership/index.mjs',import.meta.url).href}`,
    PI_REMOTE_OWNER:'phone',PI_REMOTE_EXPECT_CWD:cwd,PI_REMOTE_EXPECT_ID:id}});
  const pending = new Map<string,Request>();
  const ready = Promise.withResolvers<void>();
  const exited = Promise.withResolvers<{code:number|null,error:Error}>();
  let failure:Error|undefined;
  let force:NodeJS.Timeout|undefined,closing:NodeJS.Timeout|undefined;
  function lost(reason:string) {
    for (const request of pending.values()) {
      clearTimeout(request.timer);
      request.reject(Object.assign(Error(`${reason} Outcome unknown. Check session history before retrying.`),
        {code:'PI_OUTCOME_UNKNOWN'}));
    }
    pending.clear();
  }
  function fail(message:string) {
    if (failure) return;
    failure = Error(message);
    lost(message);
    if (child.kill()) force = setTimeout(()=>child.kill('SIGKILL'),5000);
  }
  const timeout = setTimeout(()=>fail('Pi did not start'),30000);
  let locked = false, guarded = false;
  lines(child.stderr,line=>{
    if (line==='PI_REMOTE_LOCK_READY') locked = true;
    if (line==='PI_REMOTE_GUARD_READY') guarded = true;
    if (locked && guarded) ready.resolve();
  });
  lines(child.stdout,line=>{
    let data;
    try {data=JSON.parse(line)} catch {return fail('Invalid Pi RPC output')}
    if (!data || typeof data.type!=='string') return fail('Invalid Pi RPC event');
    if (data.type!=='response') {
      try {event(data)} catch {fail('Invalid Pi RPC event')}
      return;
    }
    const request = pending.get(data.id);
    if (!request) return;
    if (request.command!==data.command || typeof data.success!=='boolean') return fail('Unexpected Pi RPC response');
    pending.delete(data.id);
    clearTimeout(request.timer);
    if (data.success) request.resolve(data.data);
    else request.reject(Error(data.error||'Pi rejected the request'));
  });
  child.on('error',()=>fail('Cannot start Pi. Check PATH.'));
  child.stdin.on('error',()=>fail('Lost connection to Pi'));
  child.once('close',code=>{
    clearTimeout(timeout);
    clearTimeout(closing);
    clearTimeout(force);
    if (code===75) failure = Error('Active in terminal. Close Pi there, then reopen here.');
    if (code===74) failure = Error('Session file or ownership changed. Refresh the workspace.');
    failure ??= Error('Pi exited.');
    ready.reject(failure);
    lost(failure.message);
    exited.resolve({code,error:failure});
  });
  function write(value:object) {
    if (failure || !child.stdin.writable) throw failure??Error('Pi is closing');
    child.stdin.write(JSON.stringify(value)+'\n');
  }
  function rpc(command:string,fields:object={}) {
    const id = randomUUID();
    const request = Promise.withResolvers<unknown>();
    write({...fields,type:command,id});
    const timer = setTimeout(()=>fail(`Pi timed out on ${command}.`),deadline(command));
    pending.set(id,{...request,command,timer});
    return request.promise;
  }
  function verify(state:{sessionId:string,sessionFile?:string}) {
    if (state.sessionId!==id || !state.sessionFile || dirname(state.sessionFile)!==folder ||
        (file ? state.sessionFile!==file : !state.sessionFile.endsWith(`_${id}.jsonl`))) {
      fail('Unexpected Pi session identity');
      throw failure;
    }
    file = state.sessionFile;
    clearTimeout(timeout);
  }
  function respond(id:string,confirmed?:boolean) {
    write({type:'extension_ui_response',id,...(confirmed===undefined?{cancelled:true}:{confirmed})});
  }
  function close() {
    if (child.stdin.writable) {
      child.stdin.end();
      closing = setTimeout(()=>fail('Timed out closing Pi.'),30_000);
    }
    return exited.promise;
  }
  return {ready:ready.promise,exited:exited.promise,rpc,verify,respond,close,fail};
}
