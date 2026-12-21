import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdirSync,mkdtempSync,rmSync,readdirSync,readFileSync,existsSync,statSync,copyFileSync,symlinkSync,linkSync,writeFileSync} from 'node:fs';
import childProcess,{execFileSync,spawn} from 'node:child_process';
import {createHash,randomUUID,X509Certificate} from 'node:crypto';
import {request} from 'node:https';
import {buffer} from 'node:stream/consumers';
import {on,once} from 'node:events';
import os,{tmpdir} from 'node:os';
import {syncBuiltinESMExports} from 'node:module';
import {join,basename,dirname} from 'node:path';
import {createInterface} from 'node:readline';
import {fileURLToPath} from 'node:url';
import WebSocket from 'ws';
import {companion} from './server.mjs';
import {changes} from './changes.ts';

function isolated(t){
  const dir=mkdtempSync(join(tmpdir(),'pi-remote-test-'));
  const cwd=process.cwd(),lockDir=process.env.PI_REMOTE_LOCK_DIR;
  t.after(()=>{
    process.chdir(cwd);
    if(lockDir===undefined)delete process.env.PI_REMOTE_LOCK_DIR;
    else process.env.PI_REMOTE_LOCK_DIR=lockDir;
    rmSync(dir,{force:true,recursive:true});
  });
  const project=join(dir,'project');
  mkdirSync(project,{mode:0o700});
  process.chdir(project);
  process.env.PI_REMOTE_LOCK_DIR=join(dir,'locks');
  return join(dir,'state');
}

function client({ip,port,qr},{ca,code}=qr){
  const cert=new X509Certificate(Buffer.from(ca,'base64'));
  assert.equal(cert.ca,true);
  const options={ca:cert.toString(),agent:false};
  function send(method,path,body,token,extra={}){
    const headers={...extra};
    if(token)headers.Authorization=`Bearer ${token}`;
    return new Promise((resolve,reject)=>{
      const req=request({host:ip,port,path,method,...options,headers},res=>{
        buffer(res).then(body=>resolve({status:res.statusCode,headers:res.headers,body}),reject);
      });
      req.on('error',reject);
      req.end(Buffer.isBuffer(body)?body:JSON.stringify(body));
    });
  }
  async function post(path,body,token,extra={}){
    const result=await send('POST',path,body,token,{'Content-Type':'application/json',...extra});
    return {status:result.status,body:JSON.parse(result.body)};
  }
  const get=(path,token,extra)=>send('GET',path,undefined,token,extra);
  async function open(token,path='/ws',extra={}){
    const ws=new WebSocket(`wss://${ip}:${port}${path}`,{...options,...extra,
      headers:token?{Authorization:`Bearer ${token}`}:{}});
    await once(ws,'open');
    return ws;
  }
  return {post,get,open,pair:()=>post('/pair',{v:1,code})};
}

test('private state cannot be created in the selected project, including via aliases',async t=>{
  const dir=isolated(t);
  const cwd=process.cwd();
  mkdirSync(dir,{mode:0o700});
  symlinkSync(cwd,join(dir,'alias'));
  const inside=/outside the selected project/;
  for(const options of [{demo:false},{demo:true},{demo:true,usb:true}]){
    for(const path of [cwd,'.state',join(dir,'alias'),join(dir,'alias','new','state')]){
      await assert.rejects(companion({dir:path,...options}),inside);
    }
  }
  symlinkSync(cwd,join(dir,'demo'));
  await assert.rejects(companion({dir,usb:true}),inside);
  assert.deepEqual(readdirSync(cwd),[]);
  assert.equal(existsSync(join(dir,'ca.pem')),false);
  rmSync(join(dir,'demo'));
  symlinkSync(join(cwd,'key'),join(dir,'ca.pem'));
  await assert.rejects(companion({dir,usb:true}),/without links/);
});

test('Git review excludes private state even with a common worktree and untracked files',{timeout:10000},async t=>{
  isolated(t);
  const cwd=process.cwd(),dir=dirname(cwd);
  const git=(...args)=>execFileSync('git',args,{cwd:dir,
    env:{HOME:dir,PATH:process.env.PATH,GIT_CONFIG_NOSYSTEM:'1',GIT_CONFIG_GLOBAL:'/dev/null'}});
  git('init','--quiet','--template=');
  const createWorkspace=()=>({list:()=>[],command:()=>changes(cwd),close(){}});
  const app=await companion({dir,usb:true,port:0,createWorkspace});
  t.after(()=>app.close());
  const log=t.mock.method(console,'log',()=>{});
  app.showQR();
  log.mock.restore();
  git('add','--intent-to-add','ca.pem');
  writeFileSync('untracked.txt','review me');
  symlinkSync('../ca.pem','key-link');
  symlinkSync('../qr.json','qr-link');
  git('add',join(basename(cwd),'key-link'));
  const review=await changes(cwd);
  assert.deepEqual(review.files.map(f=>f.path).sort(),['key-link','qr-link','untracked.txt']);
  assert.equal(review.files.find(f=>f.path==='untracked.txt').lines[0],'+review me');
  assert.equal(JSON.stringify(review).includes('PRIVATE KEY'),false);
  assert.equal(JSON.stringify(review).includes(app.code),false);
  const {token}=(await client(app).pair()).body;
  const ws=await client(app).open(token);
  const api=channel(ws);
  await api.sync();
  assert.deepEqual(await api.command('changes'),review);
  const closed=once(ws,'close');
  linkSync(join(dir,'ca.pem'),'untracked-key');
  ws.send(JSON.stringify({type:'command',action:'changes',requestId:randomUUID(),body:{}}));
  assert.equal((await closed)[0],4003);
});

test('production refuses a LAN address or an IP absent from tailscale0',async t=>{
  const dir=isolated(t);
  let ip='192.168.1.10';
  t.mock.method(childProcess,'execFileSync',(file,args)=>{
    assert.equal(file,'tailscale');
    assert.deepEqual(args,['ip','-4']);
    return ip;
  });
  t.mock.method(os,'networkInterfaces',()=>({
    tailscale0:[{address:'192.168.1.10'}],eth0:[{address:'100.64.0.1'}]
  }));
  syncBuiltinESMExports();
  try{
    await assert.rejects(companion({dir,demo:false}),/tailscale0/);
    ip='100.64.0.1';
    await assert.rejects(companion({dir,demo:true}),/tailscale0/);
  }finally{
    t.mock.restoreAll();
    syncBuiltinESMExports();
  }
});

test('pinned image downloads accept only authenticated, bounded project images',async t=>{
  const dir=isolated(t);
  let folder;
  const app=await companion({dir,usb:true,port:0,createWorkspace(project){
    folder=join(project,'images');
    return {list:()=>[],close(){}};
  }});
  t.after(()=>app.close());
  const {pair,get,post}=client(app);
  const {token}=(await pair()).body;
  const png=Buffer.from('89504e470d0a1a0a','hex');
  const {id}=(await post('/files',png,token,{'Content-Type':'image/png'})).body;
  const path=`/files/${id}`;
  assert.equal((await get(path)).status,403);
  assert.equal((await get(path,token,{Origin:'https://example.org'})).status,403);
  const image=await get(path,token);
  assert.equal(image.status,200);
  assert.equal(image.headers['content-type'],'image/png');
  assert.equal(image.headers['cache-control'],'no-store');
  assert.deepEqual(image.body,png);
  const history=createHash('sha256').update(png).digest('hex').slice(0,36);
  const file=join(folder,history);
  writeFileSync(file,png);
  assert.deepEqual((await get(`/files/${history}`,token)).body,png);
  for(const key of [`${id}?v=1`,`../images/${id}`,randomUUID(),'-'.repeat(36)])
    assert.equal((await get(`/files/${key}`,token)).status,404);
  writeFileSync(file,'not an image');
  assert.equal((await get(`/files/${history}`,token)).status,404);
  writeFileSync(file,Buffer.concat([png,Buffer.alloc(8*1024*1024)]));
  assert.equal((await get(`/files/${history}`,token)).status,404);
  rmSync(file);
  symlinkSync(join(folder,id),file);
  assert.equal((await get(`/files/${history}`,token)).status,404);
  rmSync(file);
  linkSync(join(folder,id),file);
  assert.equal((await get(path,token)).status,404);
  rmSync(folder,{recursive:true});
  writeFileSync(join(dir,id),png);
  symlinkSync(dir,folder);
  assert.equal((await get(path,token)).status,404);
});

test('pinned TLS, one pairing slot, expiry, authenticated files and immediate WSS revocation',{timeout:15000},async t=>{
  const dir=isolated(t);
  let app,now=0,notify;
  const sessions=[];
  function createWorkspace(_project,demo,changed){
    assert.equal(demo,true);
    notify=changed;
    return {list:()=>sessions,close(){}};
  }
  const start=()=>companion({dir,usb:true,port:0,now:()=>now,createWorkspace});
  t.after(()=>app?.close());
  app=await start();
  const first=app.qr;
  assert.equal(first.ip,'127.0.0.1');
  assert.equal(first.v,1);
  assert.equal(first.demo,true);
  assert.match(first.code,/^[\w-]{43}$/);
  assert.equal(statSync(join(dir,'ca.pem')).mode&0o777,0o600);
  const wrong=await companion({dir:join(dir,'other'),usb:true,port:0,createWorkspace});
  await wrong.close();
  await assert.rejects(client(app,wrong.qr).pair(),/certificate|issuer/i);
  await assert.rejects(client(app).open(null,'/ws',{servername:'localhost'}),{code:'ERR_TLS_CERT_ALTNAME_INVALID'});
  now=120000;
  assert.equal((await client(app).pair()).status,403);
  await app.close();
  app=await start();
  assert.equal(app.qr.ca,first.ca);
  assert.notEqual(app.code,first.code);
  const log=t.mock.method(console,'log',()=>{});
  app.showQR();
  log.mock.restore();
  const file=join(dir,'qr.json');
  assert.equal(statSync(file).mode&0o777,0o600);
  const raw=readFileSync(file,'utf8');
  assert.deepEqual(JSON.parse(raw),app.qr);
  const digits=String(createHash('sha256').update(raw).digest().readUInt32BE()%1000000).padStart(6,'0');
  assert.equal(log.mock.calls.at(-1).arguments[0],`Confirm ${digits.slice(0,3)} ${digits.slice(3)}`);
  const {pair,post,open}=client(app);
  assert.equal((await post('/pair',{v:1,code:first.code})).status,403);
  assert.equal((await post('/pair',{v:2,code:app.code})).status,403);
  assert.equal((await post('/pair',{v:1,code:app.code},null,{Origin:'https://example.org'})).status,403);
  assert.equal((await post('/pair',Buffer.from('!'))).status,400);
  assert.equal((await post('/pair',{code:'x'.repeat(17000)})).status,413);
  const race=await Promise.all([pair(),pair()]);
  assert.deepEqual(race.map(r=>r.status).sort(),[200,403]);
  const {token,...paired}=race.find(r=>r.status===200).body;
  assert.deepEqual(paired,{v:1,host:app.qr.host,demo:true});
  assert.match(token,/^[\w-]{43}$/);
  assert.equal(existsSync(file),false);
  const phone=join(dir,'paired');
  assert.equal(statSync(phone).mode&0o777,0o600);
  assert.equal(readFileSync(phone,'utf8').includes(token),false);
  assert.equal((await pair()).status,403);
  await assert.rejects(companion({dir,port:0,demo:false}),/unpair/);
  await assert.rejects(companion({dir,port:0,demo:false,usb:true}),/Loopback/);
  await assert.rejects(open(null),/403/);
  await assert.rejects(open(first.code),/403/);
  await assert.rejects(open(token,'/ws?token='+token),/403/);
  await assert.rejects(open(token,'/ws',{origin:'https://example.org'}),/403/);
  assert.equal((await post('/new',{},token)).status,403);
  const upload=token=>post('/files',Buffer.from('89504e470d0a1a0a','hex'),token,{'Content-Type':'image/png'});
  assert.equal((await upload()).status,403);
  assert.equal((await upload(token)).status,200);
  const ws=await open(token);
  const second=await open(token);
  const clients=[channel(ws),channel(second)];
  await Promise.all(clients.map(c=>c.sync()));
  sessions.push({id:'test',title:'Example',status:'released'});
  notify();
  await Promise.all(clients.map(c=>c.until('test',s=>s?.title==='Example')));
  const closed=once(ws,'close');
  const secondClosed=once(second,'close');
  execFileSync(process.execPath,[fileURLToPath(new URL('./server.mjs',import.meta.url)),'--unpair'],{
    env:{HOME:dir,PI_REMOTE_HOME:dir,PATH:process.env.PATH}
  });
  assert.equal((await closed)[0],4003);
  assert.equal((await secondClosed)[0],4003);
  await assert.rejects(open(token),/403/);
  assert.equal((await upload(token)).status,403);
  assert.equal((await pair()).status,403);
  await app.close();
  app=await start();
  assert.equal((await client(app).pair()).status,200);
  await assert.rejects(client(app).open(token),/403/);
  await app.close();
  app=null;
  copyFileSync(join(dir,'other','ca.pem'),join(dir,'ca.pem'));
  await assert.rejects(start(),/unpair/);
});

// Consume the same ordered snapshots, patches and acks as the phone.
function channel(ws){
  const messages=on(ws,'message',{close:['close']});
  const send=message=>ws.send(JSON.stringify(message));
  let state;
  async function next(){
    const received=await messages.next();
    assert.ok(!received.done,'Unexpected WSS close');
    const msg=JSON.parse(received.value[0]);
    if(msg.type==='ack')return msg;
    assert.equal(msg.revision,(state?.revision??0)+1);
    if(msg.type==='state')state=msg;
    else{
      assert.equal(msg.type,'patch');
      assert.equal(msg.id,state.chat.id);
      state.revision=msg.revision;
      if(msg.sessions)state.sessions=msg.sessions;
      Object.assign(state.chat,msg.fields);
      if(msg.append)state.chat.messages.push(...msg.append);
      if(msg.delta)state.chat.partial=(state.chat.partial??'')+msg.delta;
    }
    return msg;
  }
  async function ack(requestId){
    for(;;){
      const msg=await next();
      if(msg.type==='ack'&&msg.requestId===requestId)return msg;
    }
  }
  async function command(action,body={},status='ok',requestId=randomUUID()){
    send({type:'command',action,body,requestId});
    const msg=await ack(requestId);
    assert.equal(msg.status,status,JSON.stringify(msg));
    return msg.result;
  }
  async function sync(selected=null,pending=[]){
    send({type:'sync',selected,pending});
    while((await next()).type!=='state'){}
    return state;
  }
  async function until(id,ready,allowError=false){
    for(;;){
      const s=state.chat?.id===id?state.chat:state.sessions.find(s=>s.id===id);
      if(s?.error&&!allowError)assert.fail(s.error);
      if(ready(s))return s;
      await next();
    }
  }
  return {command,sync,until,ack};
}

test('real Pi tools, resync during a turn, terminal contention and separate histories',{timeout:45000},async t=>{
  const dir=isolated(t);
  const start=()=>companion({dir,usb:true,port:0});
  let app=await start();
  t.after(()=>app.close());
  const qr=app.qr;
  const {token}=(await client(app).pair()).body;
  let ws=await client(app).open(token);
  let api=channel(ws);
  const home=await api.sync();
  assert.equal(home.project,basename(process.cwd()));
  assert.equal(home.host,qr.host);
  assert.deepEqual(home.sessions,[]);
  const idle=s=>s?.status==='idle';
  const empty=await api.command('new');
  await api.until(empty.id,idle);
  await api.command('release',empty);
  await api.until(empty.id,s=>!s);
  await api.command('open',empty,'error');
  const {id}=await api.command('new');
  await api.sync(id);
  await api.until(id,idle);
  const requestId=randomUUID();
  const prompt={id,text:'Add a review button'};
  await api.command('prompt',prompt,'ok',requestId);
  await api.command('prompt',{id,text:'duplicate'},'error');
  await api.until(id,s=>s?.partial);
  ws.terminate();
  ws=await client(app).open(token);
  api=channel(ws);
  await api.sync(id,[requestId]);
  assert.equal((await api.ack(requestId)).status,'ok');
  await api.command('prompt',prompt,'ok',requestId);
  await api.command('prompt',{id,text:'changed'},'error',requestId);
  const first=await api.until(id,idle);
  assert.equal(first.messages.filter(m=>m.role==='user').length,1);
  assert.equal(first.proposal.kind,'button');
  assert.equal(first.proposal.card[1].updateComponents.components[2].action.event.name,'preview');
  await api.command('prompt',{id,text:'Start another session'});
  const {proposal:launch,messages}=await api.until(id,idle);
  const body={id,request:launch.id};
  const peer=await api.command('launch',body);
  await api.command('launch',body,'error');
  assert.notEqual(peer.id,id);
  await api.sync(peer.id);
  assert.equal((await api.until(peer.id,idle)).messages[0].text,launch.prompt);
  const session=readdirSync(dir,{recursive:true}).find(p=>p.endsWith('.jsonl')&&readFileSync(join(dir,p),'utf8').includes(prompt.text));
  assert.ok(session);
  const ext=new URL('./ownership/index.mjs',import.meta.url);
  function launchTerminal(){
    const child=spawn('pi',['--mode','rpc','--offline','--no-extensions','--no-mcp',
      '-e',fileURLToPath(ext),'--session',join(dir,session)],{
      env:{HOME:dir,TMPDIR:dir,PATH:process.env.PATH,PI_REMOTE_LOCK_DIR:process.env.PI_REMOTE_LOCK_DIR,
        NODE_OPTIONS:`--import=${ext.href}`,OPENAI_API_KEY:'unused'}
    });
    const closed=once(child,'close');
    t.after(()=>{child.kill();return closed});
    return {child,closed};
  }
  assert.deepEqual(await launchTerminal().closed,[75,null]);
  await api.command('release',{id});
  await api.until(id,s=>s?.status==='released');
  const {child:terminal,closed}=launchTerminal();
  const lines=createInterface({input:terminal.stdout})[Symbol.asyncIterator]();
  terminal.stdin.write('{"type":"get_state"}\n');
  let state;
  do{
    const line=await lines.next();
    assert.ok(!line.done,'Terminal exited before get_state');
    state=JSON.parse(line.value);
  }while(state.type==='extension_ui_request');
  assert.equal(state.command,'get_state');
  assert.equal(state.data?.sessionId,JSON.parse(readFileSync(join(dir,session),'utf8').split('\n')[0]).id);
  await api.sync(id);
  await api.command('open',{id});
  const denied=await api.until(id,s=>s?.status==='released',true);
  assert.match(denied.error,/Active in terminal/);
  assert.equal(denied.messages,undefined);
  await api.command('prompt',{id,text:'interfere'},'error');
  terminal.stdin.end();
  assert.deepEqual(await closed,[0,null]);
  await api.command('open',{id});
  const resumed=await api.until(id,idle);
  assert.deepEqual(resumed.messages.map(m=>m.text),messages.map(m=>m.text));
  assert.equal(resumed.messages[0].text,prompt.text);
  assert.equal(resumed.messages.some(m=>m.text===launch.prompt),false);
  await api.command('release',{id});
  await api.until(id,s=>s?.status==='released');
  await api.command('release',{id:peer.id});
  await api.until(peer.id,s=>s?.status==='released');
  ws.terminate();
  await app.close();
  app=await start();
  assert.equal(app.qr,null);
  ws=await client(app,qr).open(token);
  api=channel(ws);
  const restored=await api.sync(null,[requestId]);
  assert.equal(restored.sessions.length,2);
  assert.equal((await api.ack(requestId)).status,'ok');
  ws.terminate();
});
