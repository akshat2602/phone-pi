import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync,readdirSync} from 'node:fs';
import {execFileSync,spawn} from 'node:child_process';
import {once} from 'node:events';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {createInterface} from 'node:readline';
import {fileURLToPath} from 'node:url';
import {companion} from './server.mjs';

test('one phone, reconnect, real Pi tool calls and separate histories',{timeout:35000},async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pi-remote-test-'));
  const cwd=process.cwd(),lockDir=process.env.PI_REMOTE_LOCK_DIR;
  let app,now=0;
  t.after(()=>{
    app?.close();
    process.chdir(cwd);
    if(lockDir===undefined)delete process.env.PI_REMOTE_LOCK_DIR;
    else process.env.PI_REMOTE_LOCK_DIR=lockDir;
    rmSync(dir,{force:true,recursive:true});
  });
  process.chdir(dir);
  process.env.PI_REMOTE_LOCK_DIR=join(dir,'locks');
  app=await companion({dir,port:0,now:()=>now});
  let token;
  const request=(path,body)=>fetch(`http://127.0.0.1:${app.port}${path}`,{
    headers:{'Content-Type':'application/json',Authorization:`Bearer ${token}`},
    method:body?'POST':'GET',body:JSON.stringify(body)
  });
  assert.equal((await request('/state')).status,403);
  now=120001;
  assert.equal((await request('/pair',{code:app.code})).status,403);
  app.close();
  app=await companion({dir,port:0});
  const code=app.code;
  const pair=()=>request('/pair',{code});
  const race=await Promise.all([pair(),pair()]);
  assert.deepEqual(race.map(r=>r.status).sort(),[200,403]);
  token=(await race.find(r=>r.ok).json()).token;
  assert.equal((await request('/state')).status,200);
  await assert.rejects(companion({dir,port:0,demo:false}).then(live=>live.close()),/unpair/);
  execFileSync(process.execPath,[fileURLToPath(new URL('./server.mjs',import.meta.url)),'--unpair'],{
    env:{HOME:dir,PI_REMOTE_HOME:dir}
  });
  assert.equal((await request('/state')).status,403);
  assert.equal((await request('/new',{})).status,403);
  assert.equal((await pair()).status,403);
  app.close();
  app=await companion({dir,port:0});
  const api=async(path,body)=>{
    const r=await request(path,body);
    const data=await r.json();
    assert.equal(r.status,200,JSON.stringify(data));
    return data;
  };
  const paired=await api('/pair',{code:app.code});
  assert.equal((await request('/state')).status,403);
  token=paired.token;
  let revision='';
  async function until(id,ready,allowError=false){
    for(;;){
      const data=await api('/state?since='+revision);
      revision=data.revision;
      const s=data.sessions.find(s=>s.id===id);
      if(s?.error&&!allowError)assert.fail(s.error);
      if(ready(s))return s;
    }
  }
  const idle=s=>s.status==='idle';
  const empty=await api('/new',{});
  await until(empty.id,idle);
  await api('/release',empty);
  await until(empty.id,s=>!s);
  assert.equal((await request('/open',empty)).status,409);
  const {id}=await api('/new',{});
  await until(id,idle);
  await api('/prompt',{id,text:'Add a review button'});
  assert.equal((await request('/prompt',{id,text:'duplicate'})).status,409);
  await until(id,s=>s.partial);
  const button=(await until(id,idle)).proposal;
  assert.equal(button.kind,'button');
  assert.equal(button.card[1].updateComponents.components[2].action.event.name,'preview');
  await api('/prompt',{id,text:'Start another session'});
  const {proposal:launch,messages}=await until(id,idle);
  const body={id,request:launch.id};
  const peer=await api('/launch',body);
  assert.equal((await request('/launch',body)).status,409);
  assert.notEqual(peer.id,id);
  assert.equal((await until(peer.id,idle)).messages[0].text,launch.prompt);
  const session=readdirSync(dir,{recursive:true}).find(p=>p.endsWith(`_${id}.jsonl`));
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
  await api('/release',{id});
  await until(id,s=>s.status==='released');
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
  assert.equal(state.data?.sessionId,id);
  await api('/open',{id});
  const denied=await until(id,s=>s.status==='released',true);
  assert.match(denied.error,/Active in terminal/);
  assert.deepEqual(denied.messages,[]);
  assert.equal((await request('/prompt',{id,text:'interfere'})).status,409);
  terminal.stdin.end();
  assert.deepEqual(await closed,[0,null]);
  await api('/open',{id});
  const resumed=await until(id,idle);
  assert.deepEqual(resumed.messages,messages);
  assert.equal(resumed.messages[0].text,'Add a review button');
  assert.equal(resumed.messages.some(m=>m.text===launch.prompt),false);
  await api('/release',{id});
  await until(id,s=>s.status==='released');
  await api('/release',{id:peer.id});
  await until(peer.id,s=>s.status==='released');
  app.close();
  app=await companion({dir,port:0});
  assert.equal(app.code,null);
  assert.equal((await api('/state')).sessions.length,2);
});
