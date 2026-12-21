import assert from 'node:assert/strict';
import {spawnSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import {closeSync,existsSync,mkdirSync,mkdtempSync,openSync,readFileSync,rmSync,statSync,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import test from 'node:test';
import {SessionManager} from '@earendil-works/pi-coding-agent';
import {fixture} from './fixture.mjs';
import {startPi} from './process.ts';
import {images} from './transfer.ts';
import {tree} from './tree.ts';

const image = {type:'image',mimeType:'image/png',
  data:'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII='};
const text = text=>({type:'text',text});

test('guarded offline Pi: inspect, fork a sibling, navigate in place and resume without sending', {timeout:30000}, async t=>{
  const dir = mkdtempSync(join(tmpdir(),'pi-tree-'));
  const folder = join(dir,'sessions');
  const cwd = process.cwd(), lockDir = process.env.PI_REMOTE_LOCK_DIR;
  process.env.PI_REMOTE_LOCK_DIR = join(dir,'locks');
  process.chdir(dir);
  const children = [];
  const server = await fixture(dir);
  let requests = 0;
  server.on('request',()=>requests++);
  t.after(async()=>{
    await Promise.all(children.map(c=>c.close()));
    server.close();
    process.chdir(cwd);
    if (lockDir === undefined) delete process.env.PI_REMOTE_LOCK_DIR;
    else process.env.PI_REMOTE_LOCK_DIR = lockDir;
    rmSync(dir,{recursive:true,force:true});
  });
  mkdirSync(folder);
  const source = SessionManager.inMemory(dir);
  const user = content=>source.appendMessage({role:'user',content,timestamp:Date.now()});
  const assistant = content=>source.appendMessage({role:'assistant',timestamp:Date.now(),
    provider:'local',model:'fixture',api:'openai-completions',content,stopReason:'stop'});
  const first = user('First');
  const hidden = assistant([{type:'toolCall',name:'read',id:'call',arguments:{}}]);
  source.appendMessage({role:'toolResult',toolCallId:'call',toolName:'read',content:[text('Private tool result')]});
  const answer = assistant([text('Answer')]);
  source.appendLabelChange(answer,'Keep');
  const edit = user([text('Edit\u2028'),image,text('this')]);
  const old = assistant([text('Earlier')]);
  source.branch(answer);
  const other = user('Different');
  const tip = assistant([text('Active')]);
  source.appendCustomEntry('hidden',{});
  const session = {id:source.getSessionId(),file:join(folder,'source.jsonl'),messages:[],status:'idle'};
  writeFileSync(session.file,[source.getHeader(),...source.getEntries()].map(e=>JSON.stringify(e)+'\n').join(''));
  function start({id,file}) {
    const child = startPi({cwd:dir,dir,folder,id,file,demo:true},()=>{});
    children.push(child);
    return child;
  }
  async function open(target) {
    const child = start(target);
    await child.ready;
    child.verify(await child.rpc('get_state'));
    return child;
  }
  let pi = await open(session);
  const call = (action,entryId)=>tree(action,{entryId},session,pi.rpc,dir,true);
  const before = readFileSync(session.file,'utf8');
  const snapshot = await call('tree');
  assert.equal(snapshot.tip,tip);
  assert.deepEqual(snapshot.nodes.map(n=>[n.id,n.parent,n.text]),[
    [first,null,'First'],[answer,first,'Answer'],[edit,answer,'Edit\u2028this'],[old,edit,'Earlier'],
    [other,answer,'Different'],[tip,other,'Active'],
  ]);
  const ids = snapshot.nodes[2].images;
  assert.deepEqual(images(dir,ids),[image]);
  await assert.rejects(call('fork',answer),/user message/);
  await assert.rejects(call('branch',hidden),/no longer available/);
  await assert.rejects(call('branch','unknown'),/no longer available/);
  session.status = 'running';
  await assert.rejects(call('branch',first),/finish/);
  session.status = 'idle';

  const fork = await call('fork',edit);
  assert.notEqual(fork.id,session.id);
  assert.equal(fork.draft,'Edit\u2028this');
  assert.deepEqual(fork.images,ids);
  assert.equal(statSync(fork.file).nlink,1);
  assert.equal(statSync(fork.file).mode & 0o777,0o600);
  assert.equal(JSON.parse(readFileSync(fork.file,'utf8').split('\n')[0]).parentSession,session.file);
  const peer = await open(fork);
  const copy = await peer.rpc('get_entries');
  assert.deepEqual(copy.entries.filter(e=>e.type==='message').map(e=>e.id),
    source.getBranch(answer).filter(e=>e.type==='message').map(e=>e.id));
  assert.ok(copy.entries.some(e=>e.type==='label' && e.targetId===answer && e.label==='Keep'));
  const empty = await call('fork',first);
  assert.equal(empty.draft,'First');
  assert.deepEqual((await (await open(empty)).rpc('get_messages')).messages.filter(m=>m.role==='user'),[]);
  pi.verify(await pi.rpc('get_state'));
  assert.equal(readFileSync(session.file,'utf8'),before);
  for (const target of [session,fork]) {
    const contender = start(target);
    await assert.rejects(contender.ready,/Active in terminal/);
    assert.equal((await contender.exited).code,75);
  }

  const chat = session.messages;
  assert.deepEqual(await call('branch',edit),{id:session.id,draft:'Edit\u2028this',images:ids});
  assert.equal(session.messages,chat);
  assert.deepEqual(session.messages.map(m=>m.entryId),[first,answer]);
  assert.ok(readFileSync(session.file,'utf8').startsWith(before));
  assert.equal((await pi.close()).code,0);
  pi = await open(session);
  assert.deepEqual(await call('tree'),{...snapshot,tip:answer});
  assert.deepEqual((await pi.rpc('get_messages')).messages.filter(m=>m.role==='user').map(m=>m.content),['First']);
  assert.deepEqual(await call('branch',old),{id:session.id});
  assert.deepEqual(session.messages.map(m=>m.entryId),[first,answer,edit,old]);
  assert.deepEqual(await call('branch',first),{id:session.id,draft:'First'});
  assert.deepEqual(session.messages,[]);
  assert.deepEqual(await call('tree'),{...snapshot,tip:null});
  assert.equal(requests,0);

  // Force a deterministic destination to exercise lock contention and no-clobber.
  t.mock.method(SessionManager.prototype,'getHeader',()=>({timestamp:'test',id:'collision'}));
  const file = join(folder,'test_collision.jsonl');
  const key = createHash('sha256').update(file).digest('hex');
  const fd = openSync(join(dir,'locks',key),'wx');
  try {
    assert.equal(spawnSync('/usr/bin/flock',['-n','3'],{stdio:['ignore','ignore','ignore',fd]}).status,0);
    await assert.rejects(call('fork',edit),/reserve/);
    assert.ok(!existsSync(file));
  } finally {
    closeSync(fd);
  }
  writeFileSync(file,'untouched');
  await assert.rejects(call('fork',edit),/reserve/);
  assert.equal(readFileSync(file,'utf8'),'untouched');
});

test('branch fails closed on a missing command or a handled command without a fresh checkpoint', async()=>{
  const entry = {id:'a',parentId:null,type:'message',message:{role:'user',content:'Keep'}};
  const session = {status:'idle',messages:[{entryId:'a'}]};
  const commands = [];
  let sent = 0;
  async function rpc(type,fields) {
    if (type==='get_commands') return {commands};
    if (type==='prompt') { sent++; return {disposition:'handled'}; }
    assert.equal(type,'get_entries');
    return {entries:fields?.since ? [] : [entry],leafId:'a'};
  }
  const branch = ()=>tree('branch',{entryId:'a'},session,rpc,'',true);
  await assert.rejects(branch(),/unavailable/);
  assert.equal(sent,0);
  commands.push({name:'private',source:'extension',sourceInfo:{path:join(import.meta.dirname,'branch.ts')}});
  for (const key of ['permission','pending']) {
    session[key] = {};
    await assert.rejects(branch(),/finish/);
    delete session[key];
  }
  assert.equal(sent,0);
  await assert.rejects(branch(),/confirm/);
  assert.equal(sent,1);
  assert.deepEqual(session.messages,[{entryId:'a'}]);
});
