import {spawnSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import {closeSync,constants,linkSync,lstatSync,mkdirSync,mkdtempDisposableSync,openSync,realpathSync,writeFileSync} from 'node:fs';
import {homedir} from 'node:os';
import {dirname,isAbsolute,join} from 'node:path';
import {buildSessionProjection,SessionManager,type RpcResponse,type SessionEntry,type SessionMessageEntry} from '@earendil-works/pi-coding-agent';
import {branchCommand,checkpoint} from './branch.ts';
import {sessionFolder} from './discovery.ts';
import {matchesProject,readHeader} from './ownership/files.mjs';
import {images} from './transfer.ts';

type Session = {id:string,title?:string,file?:string,status:string,messages:{entryId?:string,images?:string[]}[],
  pending?:unknown,permission?:unknown};
type Rpc = <T extends 'get_entries'|'get_commands'|'prompt'>(type:T,fields?:object)=>
  Promise<Extract<RpcResponse,{command:T,success:true}>['data']>;

// Terminal histories contain the bytes, not a phone upload ID. Cache them once.
export function attachment(dir:string,data:string) {
  if (typeof data !== 'string' || Buffer.byteLength(data,'base64') > 8*1024*1024) return;
  const bytes = Buffer.from(data,'base64');
  if (bytes.toString('hex',0,8) !== '89504e470d0a1a0a' && bytes.toString('hex',0,3) !== 'ffd8ff' &&
      !(bytes.toString('latin1',0,4) === 'RIFF' && bytes.toString('latin1',8,12) === 'WEBP')) return;
  const id = createHash('sha256').update(bytes).digest('hex').slice(0,36);
  const folder = join(dir,'images');
  try {
    mkdirSync(folder,{recursive:true,mode:0o700});
    if (realpathSync(folder)!==folder) throw Error('Unsafe image directory');
    writeFileSync(join(folder,id),bytes,{flag:'wx',mode:0o600});
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code !== 'EEXIST') throw Error('Could not save this attachment.');
  }
  return id;
}

function visible(message:SessionMessageEntry['message'],dir:string,known?:string[]) {
  const {role} = message;
  if (role !== 'user' && role !== 'assistant') return;
  const content = message.content;
  const parts = Array.isArray(content) ? content : [];
  const text = typeof content === 'string' ? content : parts.map(p=>p.type==='text' ? p.text : '').join('');
  const photos = parts.flatMap(p=>p.type==='image' ? [p.data] : []);
  if (!text && !photos.length) return;
  if (!photos.length) return {role,text};
  const ids = known?.length === photos.length ? known : photos.map(data=>attachment(dir,data)).filter(id=>id!==undefined);
  return {role,text,images:ids};
}

function publish(file:string,contents:string) {
  // Match ownership/index.mjs: flock the canonical destination, not a temporary inode.
  const locks = process.env.PI_REMOTE_LOCK_DIR ?? join(homedir(),'.local/state/pi-remote/locks');
  const info = lstatSync(locks);
  if (!isAbsolute(locks) || !info.isDirectory() || info.uid !== process.getuid() || (info.mode & 0o022))
    throw Error('Unsafe ownership directory.');
  const key = createHash('sha256').update(file).digest('hex');
  const fd = openSync(join(locks,key),constants.O_CREAT|constants.O_RDWR|constants.O_NOFOLLOW,0o600);
  try {
    const result = spawnSync('/usr/bin/flock',['-n','3'],{stdio:['ignore','ignore','ignore',fd]});
    if (result.status !== 0) throw Error('Could not reserve the new session.');
    using stage = mkdtempDisposableSync(join(dirname(file),'.fork-'));
    const temp = join(stage.path,'session');
    writeFileSync(temp,contents,{flag:'wx',mode:0o600,flush:true});
    linkSync(temp,file); // Atomic publication without replacing an existing file.
  } finally {
    closeSync(fd);
  }
}

function fork(session:Session,entries:SessionEntry[],parent:string|null,dir:string,demo:boolean) {
  const cwd = process.cwd();
  const folder = sessionFolder(cwd,dir,demo);
  if (!session.file || dirname(session.file) !== folder) throw Error('Unexpected session location.');
  let source;
  try { source = readHeader(session.file); }
  catch { throw Error('Session unavailable. Refresh the workspace.'); }
  if (source.id !== session.id || !matchesProject(source.cwd,cwd)) throw Error('Session identity changed.');
  // Never use RPC fork: Pi would tear down the source writer and switch its lock.
  const copy = SessionManager.inMemory(cwd,undefined,[source,...entries]);
  if (parent === null) copy.newSession();
  else copy.createBranchedSession(parent);
  copy.appendSessionInfo(`Fork · ${session.title || 'New session'}`.slice(0,80));
  const header = {...copy.getHeader()!,parentSession:session.file};
  const file = join(folder,`${header.timestamp.replace(/[:.]/g,'-')}_${header.id}.jsonl`);
  try {
    publish(file,[header,...copy.getEntries()].map(entry=>JSON.stringify(entry)+'\n').join(''));
  } catch {
    throw Error('Could not reserve or save the new session.');
  }
  return {id:header.id,file};
}

export async function tree(action:string,body:{entryId?:unknown},session:Session,rpc:Rpc,dir:string,demo:boolean) {
  const {entries,leafId} = await rpc('get_entries');
  const known = new Map(session.messages.map(m=>[m.entryId,m.images]));
  const nearest = new Map<string,string|null>();
  const nodes = [];
  for (const entry of entries) {
    const {id,parentId} = entry;
    if (!id || nearest.has(id) || (parentId !== null && !nearest.has(parentId))) throw Error('Invalid session tree.');
    const parent = parentId === null ? null : nearest.get(parentId)!;
    const message = entry.type === 'message' && (action === 'tree' || id === body.entryId)
      && visible(entry.message,dir,known.get(id));
    if (message) nodes.push({id,parent,...message});
    nearest.set(id,message ? id : parent);
  }
  if (action === 'tree') return {nodes,tip:leafId === null ? null : nearest.get(leafId)};
  const node = nodes.find(n=>n.id === body.entryId);
  if (!node) throw Error('Message no longer available.');
  const entry = entries.find(e=>e.id === node.id)!;
  const user = node.role === 'user';
  if (node.images) images(dir,node.images);
  const draft = user ? {draft:node.text,...(node.images && {images:node.images})} : {};
  if (action === 'fork') {
    if (!user) throw Error('Only a user message can be forked.');
    return {...fork(session,entries,entry.parentId,dir,demo),...draft};
  }
  if (action !== 'branch') throw Error('Unknown tree action.');
  // Without the trusted command Pi would send this string to the provider.
  const {commands} = await rpc('get_commands');
  if (!commands.some(c=>c.name === branchCommand && c.source === 'extension' &&
      c.sourceInfo?.path === join(import.meta.dirname,'branch.ts'))) throw Error('Branch command unavailable.');
  if (session.status !== 'idle' || session.pending || session.permission)
    throw Error('Wait for the run to finish before branching.');
  const reply = await rpc('prompt',{message:`/${branchCommand} ${node.id}`});
  // RPC reports "handled" even on extension errors. Require a fresh checkpoint.
  const change = await rpc('get_entries',{since:entries.at(-1)!.id});
  const marker = change.entries.at(-1);
  if (reply.disposition !== 'handled' || marker?.type !== 'custom' || marker.customType !== checkpoint ||
      marker.id !== change.leafId || marker.data !== node.id || marker.parentId !== (user ? entry.parentId : node.id))
    throw Error('Pi could not confirm the selected branch. Refresh the session.');
  const projection = buildSessionProjection([...entries,...change.entries],change.leafId);
  const chat = projection.entries.flatMap(({sourceEntry,messages})=>messages.flatMap(message=>{
    const item = visible(message,dir,known.get(sourceEntry.id));
    return item ? [{entryId:sourceEntry.id,timestamp:message.timestamp,...item}] : [];
  }));
  session.messages.length = 0;
  for (const item of chat) session.messages.push(item);
  return {id:session.id,...draft};
}
