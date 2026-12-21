import assert from 'node:assert/strict';
import {randomUUID} from 'node:crypto';
import {EventEmitter,once} from 'node:events';
import {mkdirSync,mkdtempSync,readFileSync,readdirSync,rmSync,watch,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import test from 'node:test';
import {SessionManager} from '@earendil-works/pi-coding-agent';
import {branchCommand} from './branch.ts';
import {connect} from './channel.ts';
import {fixture} from './fixture.mjs';
import {startPi} from './process.ts';
import {workspace} from './rpc.mjs';
import {images} from './transfer.ts';

const png='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';

async function isolated(t,demo=true){
  const root=mkdtempSync(join(tmpdir(),'pi-rpc-'));
  const cwd=process.cwd(),env=process.env;
  const dir=join(root,'private'),folder=join(dir,'sessions');
  mkdirSync(folder,{recursive:true});
  process.chdir(root);
  process.env={PATH:env.PATH,HOME:root,TMPDIR:root,PI_CODING_AGENT_DIR:dir,
    PI_REMOTE_LOCK_DIR:join(root,'locks'),PI_REMOTE_SESSION_DIR:folder};
  const server=await fixture(dir);
  const changes=new EventEmitter();
  const start=()=>workspace(dir,demo,()=>changes.emit('change'));
  let work=start();
  t.after(async()=>{
    await work.close();
    server.close();
    server.closeAllConnections();
    process.chdir(cwd);
    process.env=env;
    rmSync(root,{recursive:true,force:true});
  });
  const current=id=>work.list().find(s=>!id||s.id===id);
  const send=(action,fields={})=>work.command('/'+action,{id:current()?.id,...fields});
  async function until(ready,id){
    while(!ready(current(id))){
      if(current(id)?.error)assert.fail(current(id).error);
      await once(changes,'change');
    }
    return current(id);
  }
  const idle=id=>until(s=>s?.status==='idle',id);
  async function restart(){
    await work.close();
    work=start();
    await work.refresh();
  }
  const phone=ws=>connect(ws,work,{dir,host:'test',project:'test',demo});
  return {dir,folder,server,current,send,until,idle,restart,phone,refresh:()=>work.refresh()};
}

test('Pi RPC: LF framing, steer/queue, stop, attachments and durable workspace flags',{timeout:30000},async t=>{
  const {dir,folder,current,send,until,idle,restart,refresh}=await isolated(t);
  const {id}=await send('new');
  assert.equal((await idle()).model,'Fixture');
  const {models,levels}=await send('models');
  assert.deepEqual(models,[{id:'fixture',provider:'local',name:'Fixture'}]);
  assert.deepEqual(await send('model',{modelId:'fixture',provider:'local'}),{id});
  assert.deepEqual(await send('thinking',{level:levels[0]}),{id});
  assert.equal(current().thinking,levels[0]);
  assert.equal(await send('thinking',{level:'invalid'}),undefined);
  assert.equal(await send('prompt',{text:`/${branchCommand} forged`}),undefined);
  assert.ok(!(await send('resources')).resources.some(r=>r.name===branchCommand));
  await assert.rejects(send('prompt',{text:'x',images:['../secret']}),/Invalid image/);
  const image=randomUUID();
  mkdirSync(join(dir,'images'));
  writeFileSync(join(dir,'images',image),Buffer.from(png,'base64'));
  const text='First 🚀\u2028second\u2029third';
  assert.equal((await send('prompt',{text,images:[image]})).disposition,'started');
  await until(s=>s.partial);
  assert.equal(current().messages[0].text,text);
  assert.equal(current().title,'First 🚀 second third');
  assert.equal(await send('prompt',{text:'unrouted'}),undefined);
  assert.equal(await send('release'),undefined);
  assert.deepEqual(await send('model',{modelId:'fixture',provider:'local'}),{id});
  assert.equal(current().provider,'local');
  assert.equal(current().modelId,'fixture');
  assert.deepEqual(await send('thinking',{level:levels[0]}),{id});
  assert.equal(current().status,'running');
  assert.equal((await send('prompt',{text:'recall',mode:'steer',images:[image]})).disposition,'queued');
  assert.equal(await send('model',{modelId:'fixture',provider:'local'}),undefined);
  const pending=current().pending;
  assert.deepEqual(pending.images,[image]);
  assert.equal(await send('cancelPending',{pendingId:'stale'}),undefined);
  assert.equal(await send('prompt',{text:'second',mode:'followUp'}),undefined);
  assert.deepEqual((await send('cancelPending',{pendingId:pending.id})).pending,pending);
  assert.equal(current().pending,null);
  assert.equal((await send('prompt',{text:'deliver',mode:'followUp',images:[image]})).disposition,'queued');
  await refresh();
  const {messages}=await idle();
  assert.ok(messages.every(m=>m.entryId&&m.timestamp));
  assert.deepEqual(messages.filter(m=>m.role==='user').map(m=>m.text),[text,'deliver']);
  assert.deepEqual(messages[0].images,[image]);
  assert.deepEqual(messages.find(m=>m.text==='deliver').images,[image]);
  assert.equal(current().pending,null);
  assert.doesNotMatch(JSON.stringify(current()),/jsonl|baseUrl|iVBORw0/);
  await send('prompt',{text:'interrupt'});
  await until(s=>s.partial);
  await send('prompt',{text:'keep draft',mode:'steer'});
  assert.equal((await send('stop')).pending.text,'keep draft');
  assert.equal(current().status,'idle');
  assert.equal(current().stopped,true);
  assert.equal(current().pending,null);
  await send('pin',{value:true});
  await send('archive',{value:true});
  assert.ok(!current().pinned&&current().archived);
  await send('pin',{value:true}); // Undo archive of a pinned session.
  assert.ok(current().pinned&&!current().archived);
  await send('release');
  assert.equal(current().status,'released');
  assert.deepEqual(current().messages,[]);
  await restart();
  assert.equal(current().id,id);
  assert.ok(current().pinned&&!current().archived);
  await send('open');
  assert.deepEqual((await idle()).messages[0],messages[0]);
  assert.equal(current().stopped,true);
  assert.equal(current().pending,null);
  await send('release');
  const file=join(folder,readdirSync(folder)[0]);
  const swapped=JSON.stringify({type:'session',id:randomUUID(),cwd:process.cwd(),version:3});
  writeFileSync(file,swapped);
  await send('open');
  const stale=await until(s=>s.status==='released');
  assert.match(stale.error,/changed/);
  assert.equal(readFileSync(file,'utf8'),swapped);
});

test('an interrupted Pi queue survives exit, failed stop and workspace restart without replay',{timeout:20000},async t=>{
  const {dir,current,send,until,idle,restart}=await isolated(t,false);
  const pidFile=join(dir,'child-pid');
  writeFileSync(join(dir,'settings.json'),JSON.stringify({defaultProvider:'local',defaultModel:'fixture'}));
  mkdirSync(join(dir,'extensions'));
  writeFileSync(join(dir,'extensions/control.ts'),`import {writeFileSync} from 'node:fs';
    export default pi=>{
      pi.on('session_start',()=>writeFileSync(${JSON.stringify(pidFile)},String(process.pid)));
      pi.on('agent_settled',event=>{if(event.aborted)process.exit(11)});
    }`);
  const image=randomUUID();
  mkdirSync(join(dir,'images'));
  writeFileSync(join(dir,'images',image),Buffer.from(png,'base64'));
  const {id}=await send('new');
  await idle(id);
  const original='Repeated prompt';
  await send('prompt',{id,text:original});
  await until(s=>s.partial,id);
  assert.equal((await send('prompt',{id,text:original,mode:'followUp',images:[image]})).disposition,'queued');
  const queued=current(id).pending;
  process.kill(Number(readFileSync(pidFile,'utf8')),'SIGKILL');
  await until(s=>s.status==='released',id);
  await restart();
  await send('open',{id});
  const reopened=await idle(id);
  assert.deepEqual(reopened.messages.filter(m=>m.role==='user').map(m=>m.text),[original]);
  assert.deepEqual(reopened.pending,{...queued,interrupted:true});
  assert.equal(await send('prompt',{id,text:'Do not replay'}),undefined);
  assert.equal(await send('cancelPending',{id,pendingId:randomUUID(),recall:true}),undefined);
  assert.deepEqual(await send('cancelPending',{id,pendingId:queued.id,recall:true}),{id,pending:reopened.pending});

  await send('prompt',{id,text:'Run to stop'});
  await until(s=>s.partial,id);
  assert.equal((await send('prompt',{id,text:'Keep draft',mode:'steer',images:[image]})).disposition,'queued');
  const stopping=current(id).pending;
  await assert.rejects(send('stop',{id}),{code:'PI_OUTCOME_UNKNOWN'});
  await until(s=>s.status==='released',id);
  await send('open',{id});
  const afterStop=await idle(id);
  assert.deepEqual(afterStop.pending,{...stopping,interrupted:true});
  assert.deepEqual(afterStop.messages.filter(m=>m.role==='user').map(m=>m.text),[original,'Run to stop']);
  assert.deepEqual(await send('cancelPending',{id,pendingId:stopping.id,recall:false}),{id,pending:afterStop.pending});
  await restart();
  await send('open',{id});
  assert.equal((await idle(id)).pending,null);
});

test('recall and stop keep text and images when the WSS result write fails',{timeout:20000},async t=>{
  const {dir,send,until,idle,restart,phone}=await isolated(t);
  const image=randomUUID();
  mkdirSync(join(dir,'images'));
  writeFileSync(join(dir,'images',image),Buffer.from(png,'base64'));
  const {id}=await send('new');
  await idle(id);
  function client(){
    const ws=new EventEmitter();
    const frames=[];
    ws.readyState=1;
    ws.send=raw=>frames.push(JSON.parse(raw));
    ws.close=code=>{ws.readyState=3;ws.closeCode=code;ws.emit('close')};
    phone(ws);
    const receive=msg=>ws.listeners('message')[0](Buffer.from(JSON.stringify(msg)));
    return {ws,frames,receive};
  }
  for(const action of ['cancelPending','stop']){
    await send('prompt',{id,text:'Run for '+action});
    await until(s=>s.partial,id);
    await send('prompt',{id,text:'Draft for '+action,mode:'followUp',images:[image]});
    const pending=(await until(s=>s.pending,id)).pending;
    const requestId=randomUUID();
    const first=client();
    await first.receive({type:'sync',selected:id,pending:[requestId]});
    first.frames.length=0;
    using db=new DatabaseSync(join(dir,'requests.sqlite'));
    db.exec(`CREATE TRIGGER fail_ack BEFORE UPDATE OF result ON requests WHEN NEW.id='${requestId}'
             BEGIN SELECT RAISE(ABORT,'forced acknowledgment write failure'); END`);
    const request={type:'command',requestId,action,body:{id,pendingId:pending.id,recall:true}};
    await first.receive(request);
    assert.equal(first.ws.closeCode,1011);
    assert.ok(!first.frames.some(frame=>frame.type==='ack'));
    assert.equal(db.prepare('SELECT result FROM requests WHERE id=?').get(requestId).result,null);
    db.exec('DROP TRIGGER fail_ack');

    await restart();
    await send('open',{id});
    const recovered={...pending,interrupted:true};
    assert.deepEqual((await idle(id)).pending,recovered);
    const second=client();
    await second.receive({type:'sync',selected:id,pending:[requestId]});
    assert.equal(second.frames.find(frame=>frame.requestId===requestId).status,'unknown');
    const retry=randomUUID();
    await second.receive({...request,requestId:retry,action:'cancelPending'});
    const ack={type:'ack',requestId:retry,status:'ok',result:{id,pending:recovered}};
    assert.deepEqual(second.frames.find(frame=>frame.requestId===retry),ack);
    assert.equal((await idle(id)).pending,null);
    const third=client();
    await third.receive({type:'sync',selected:id,pending:[retry]});
    assert.deepEqual(third.frames.find(frame=>frame.requestId===retry),ack);
    await restart();
    await send('open',{id});
    assert.equal((await idle(id)).pending,null);
  }
});

test('recall does not restore a message already pulled into the next turn',{timeout:15000},async t=>{
  const {dir,send,until,idle}=await isolated(t,false);
  const boundary=join(dir,'next-turn');
  writeFileSync(join(dir,'settings.json'),JSON.stringify({defaultProvider:'local',defaultModel:'fixture'}));
  mkdirSync(join(dir,'extensions'));
  writeFileSync(join(dir,'extensions/control.ts'),`import {writeFileSync} from 'node:fs';
    import {setTimeout as delay} from 'node:timers/promises';
    export default pi=>pi.on('turn_start',async event=>{
      if(event.turnIndex!==1)return;
      // Agent core has drained its queue, but Pi has not announced the user message yet.
      writeFileSync(${JSON.stringify(boundary)},'');
      await delay(700);
    });`);
  const watcher=watch(dir);
  t.after(()=>watcher.close());
  const reached=new Promise(resolve=>watcher.on('change',(_,file)=>{if(file==='next-turn')resolve()}));
  const {id}=await send('new');
  await idle(id);
  await send('prompt',{id,text:'First turn'});
  await until(s=>s.partial,id);
  assert.equal((await send('prompt',{id,text:'Already pulled',mode:'followUp'})).disposition,'queued');
  const pending=(await until(s=>s.pending,id)).pending;
  await reached;
  assert.equal(await send('cancelPending',{id,pendingId:pending.id,recall:true}),undefined);
  const settled=await idle(id);
  assert.equal(settled.pending,null);
  assert.deepEqual(settled.messages.filter(m=>m.role==='user').map(m=>m.text),['First turn','Already pulled']);
});

test('original terminal images get stable download IDs, never inline bytes or paths',{timeout:15000},async t=>{
  const {dir,folder,send,idle,refresh}=await isolated(t);
  const image={type:'image',mimeType:'image/png',data:png};
  const header={type:'session',version:3,cwd:process.cwd(),id:randomUUID(),timestamp:new Date().toISOString()};
  const entry={type:'message',id:'photo',parentId:null,timestamp:header.timestamp,message:{
    role:'user',content:[image,{...image,data:'bm90LWFuLWltYWdl'}],timestamp:Date.now()}};
  writeFileSync(join(folder,'terminal.jsonl'),JSON.stringify(header)+'\n'+JSON.stringify(entry)+'\n');
  await refresh();
  await send('open');
  const session=await idle();
  const ids=session.messages[0].images;
  assert.deepEqual(images(dir,ids),[image]);
  assert.doesNotMatch(JSON.stringify(session),/jsonl|iVBOR|bm90L/);
  assert.deepEqual((await send('tree')).nodes[0].images,ids);
  await send('release');
  await send('open');
  assert.deepEqual((await idle()).messages[0].images,ids);
  assert.deepEqual(readdirSync(join(dir,'images')),ids);
});

test('cancelCompact targets only the matching manual compaction, never another run',{timeout:15000},async t=>{
  const {dir,folder,server,send,current,idle,refresh,until}=await isolated(t);
  writeFileSync(join(dir,'settings.json'),JSON.stringify({compaction:{keepRecentTokens:16}}));
  const source=SessionManager.inMemory(process.cwd());
  for(const content of ['Another session with a review button','Current request. '.repeat(30)])
    source.appendMessage({role:'user',content,timestamp:Date.now()});
  const file=join(folder,'source.jsonl');
  writeFileSync(file,[source.getHeader(),...source.getEntries()].map(e=>JSON.stringify(e)+'\n').join(''));
  await refresh();
  await send('open');
  await idle();
  const operation=randomUUID();
  assert.equal(await send('compact',{operation:'bad'}),undefined);
  const requested=once(server,'request');
  const compact=send('compact',{operation});
  await Promise.race([requested,compact.then(()=>assert.fail('Pi did not request a summary'))]);
  assert.equal(await send('cancelCompact',{operation:randomUUID()}),undefined);
  assert.equal(await send('cancelCompact',{operation,id:randomUUID()}),undefined);
  assert.equal(await send('prompt',{text:'racing prompt'}),undefined);
  assert.deepEqual(await send('cancelCompact',{operation}),{id:current().id});
  assert.deepEqual(await compact,{cancelled:true});
  assert.doesNotMatch(readFileSync(file,'utf8'),/"type":"compaction"/);
  assert.equal(await send('cancelCompact',{operation}),undefined);
  assert.ok((await send('compact')).used>0);
  assert.match(readFileSync(file,'utf8'),/"type":"compaction"/);
  await send('prompt',{text:'Another turn'});
  await until(s=>s.partial);
  assert.equal(await send('cancelCompact',{operation}),undefined);
  assert.equal(current().status,'running');
  await send('stop');
});

test('production tool gate: isolated Pi and loopback model, exact single-use allow/deny',{timeout:20000},async t=>{
  const {dir,server,current,send,until,idle}=await isolated(t,false);
  writeFileSync(join(dir,'settings.json'),JSON.stringify({defaultProvider:'local',defaultModel:'fixture'}));
  const models=JSON.parse(readFileSync(join(dir,'models.json')));
  models.providers.local.models.push({id:'second',name:'Second',reasoning:true});
  writeFileSync(join(dir,'models.json'),JSON.stringify(models));
  for(const [folder,name] of [[join(dir,'extensions'),'inspect'],['.pi/extensions','project']]){
    mkdirSync(folder,{recursive:true});
    writeFileSync(join(folder,'tools.ts'),`export default pi=>pi.registerCommand('${name}',{
      handler:async(_,ctx)=>{await ctx.ui.confirm('Inspect?', 'Check project status')}
    })`);
  }
  const command="printf 'approved\\n'";
  server.removeAllListeners('request');
  server.on('request',async(req,res)=>{
    let input='';
    for await(const chunk of req)input+=chunk;
    const done=JSON.parse(input).messages.at(-1).role==='tool';
    res.writeHead(200,{'Content-Type':'text/event-stream'});
    const chunk=(delta,finish_reason=null)=>res.write('data: '+JSON.stringify({
      id:'fixture',object:'chat.completion.chunk',created:1,model:'fixture',choices:[{index:0,delta,finish_reason}]
    })+'\n\n');
    chunk({role:'assistant'});
    if(!done)chunk({content:'Checking'});
    chunk(done?{content:'Finished'}:{tool_calls:[{index:0,id:randomUUID(),type:'function',
      function:{name:'bash',arguments:JSON.stringify({command})}}]});
    chunk({},done?'stop':'tool_calls');
    res.end('data: [DONE]\n\n');
  });
  const {id}=await send('new');
  assert.equal((await idle()).model,'Fixture');
  assert.equal(await send('prompt',{text:'/project'}),undefined);
  const handled=send('prompt',{text:'/inspect'});
  const {permission}=await until(s=>s.permission);
  assert.equal(permission.message,'Check project status');
  await send('permission',{request:permission.id,allow:false});
  assert.equal((await handled).disposition,'handled');
  assert.equal(current().status,'idle');
  await send('model',{provider:'local',modelId:'second'});
  assert.equal(current().model,'Second');
  await send('thinking',{level:'high'});
  assert.equal(current().thinking,'high');
  for(const allow of [false,true]){
    await send('prompt',{text:'test permission'});
    const {permission}=await until(s=>s.permission);
    assert.equal(permission.message,command);
    assert.equal(current().status,'running');
    assert.equal(await send('permission',{request:'wrong',allow:true}),undefined);
    assert.equal(await send('permission',{request:permission.id,allow:'yes'}),undefined);
    assert.deepEqual(await send('permission',{request:permission.id,allow}),{id});
    assert.equal(await send('permission',{request:permission.id,allow:true}),undefined);
    const {tools,toolsAfter,messages}=await idle();
    assert.equal(toolsAfter,messages.length-1);
    assert.equal(messages[toolsAfter-1].text,'Checking');
    assert.equal(messages[toolsAfter].text,'Finished');
    assert.equal(tools[0].name,'bash');
    assert.equal(tools[0].error,!allow);
    assert.match(tools[0].detail,allow?/\napproved/:/Denied on the phone/);
  }
  const {toolsAfter,previousTools}=current();
  assert.equal(previousTools.length,1);
  assert.match(previousTools[0].detail,/Denied on the phone/);
  assert.equal(current().messages[previousTools[0].after].text,'Finished');
  assert.deepEqual((await send('usage')).toolCounts,{bash:2});
  await send('release');
  await send('open');
  assert.equal((await idle()).toolsAfter,toolsAfter);
  assert.deepEqual(current().previousTools,previousTools);
  assert.deepEqual((await send('usage')).toolCounts,{bash:2});
});

test('running sessions can fork finalized prompts, but in-place branching requires idle',{timeout:20000},async t=>{
  const {current,send,idle,until}=await isolated(t);
  const {id}=await send('new');
  await idle(id);
  await send('prompt',{id,text:'First'});
  const streaming=await until(s=>s.partial&&s.messages[0]?.entryId,id);
  const entryId=streaming.messages[0].entryId;
  assert.equal(await send('branch',{id,entryId}),undefined);
  const fork=await send('fork',{id,entryId});
  assert.equal(current(id).status,'running');
  assert.notEqual(fork.id,id);
  assert.equal(fork.draft,'First');
  assert.ok(!('file' in fork));
  assert.deepEqual((await idle(fork.id)).messages,[]);
  assert.equal(current(fork.id).title,'Fork · First');
  assert.equal((await idle(id)).messages[0].text,'First');
  assert.deepEqual(await send('branch',{id,entryId}),{id,draft:'First'});
  assert.deepEqual(current(id).messages,[]);
  await send('prompt',{id,text:'Revised'});
  assert.deepEqual((await idle(id)).messages.filter(m=>m.role==='user').map(m=>m.text),['Revised']);
  assert.deepEqual(current(fork.id).messages,[]);
});

test('post-dispatch exit and deadline are unknown, explicit RPC rejection is not',{timeout:15000},async t=>{
  const {dir,folder}=await isolated(t,false);
  mkdirSync(join(dir,'extensions'));
  writeFileSync(join(dir,'extensions/control.ts'),`export default pi=>{
    pi.registerCommand('disconnect',{handler:async()=>process.exit(11)});
    pi.registerCommand('hang',{handler:()=>new Promise(()=>{})});
  }`);
  async function open(){
    const child=startPi({cwd:process.cwd(),dir,folder,id:randomUUID(),demo:false},()=>{});
    t.after(()=>child.close());
    await child.ready;
    child.verify(await child.rpc('get_state'));
    return child;
  }
  const unknown={code:'PI_OUTCOME_UNKNOWN'};
  const first=await open();
  await assert.rejects(first.rpc('set_model',{provider:'missing',modelId:'nope'}),
    error=>/Model not found/.test(error.message)&&error.code===undefined);
  await assert.rejects(first.rpc('prompt',{message:'/disconnect'}),unknown);
  assert.equal((await first.exited).code,11);
  const second=await open();
  t.mock.timers.enable({apis:['setTimeout']});
  const prompt=assert.rejects(second.rpc('prompt',{message:'/hang'}),unknown);
  t.mock.timers.tick(31_000);
  // A later, faster request must resolve independently of the pending prompt.
  second.verify(await second.rpc('get_state'));
  t.mock.timers.tick(30*60_000);
  await prompt;
  t.mock.timers.tick(5000);
  t.mock.timers.reset();
  await second.exited;
});
