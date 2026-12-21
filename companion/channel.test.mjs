import {test} from 'node:test';
import assert from 'node:assert/strict';
import {EventEmitter,once} from 'node:events';
import {randomUUID} from 'node:crypto';
import {mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import {connect} from './channel.ts';
import {images} from './transfer.ts';

test('recovery, request identity, bounded streaming and workspace privacy',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pi-channel-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const chat={id:'a',status:'idle',messages:Array.from({length:50},()=>({text:'x'.repeat(500)})),partial:''};
  let calls=0;
  const work={directory:'~/Projects/repo',list:()=>[chat],command:()=>({n:++calls})};
  function client(){
    const ws=new EventEmitter();
    ws.readyState=1;
    ws.send=s=>ws.emit('out',JSON.parse(s));
    ws.close=code=>assert.fail(`closed ${code}`);
    const notify=connect(ws,work,{dir,demo:true,host:'test',project:'repo'});
    async function send(msg){
      const out=once(ws,'out');
      ws.emit('message',Buffer.from(JSON.stringify(msg)));
      return (await out)[0];
    }
    return {send,notify,ws};
  }
  const {send}=client();
  const state=await send({type:'sync'});
  assert.equal(state.directory,'~/Projects/repo');
  assert.equal(state.dir,undefined);
  assert.equal(state.chat,null);
  assert.equal(state.sessions[0].messages,undefined);
  const requestId=randomUUID();
  const message={type:'command',requestId,action:'prompt',body:{text:'hello'}};
  assert.equal((await send(message)).status,'ok');
  const second=client();
  const received=[];
  second.ws.on('out',x=>received.push(x));
  await second.send({type:'sync',selected:'a',pending:[requestId]});
  if(received.length===1)await once(second.ws,'out');
  assert.deepEqual(received.find(m=>m.type==='ack').result,{n:1});
  assert.equal((await second.send(message)).result.n,1);
  assert.equal((await second.send({...message,body:{text:'changed'}})).status,'error');
  assert.equal(calls,1);
  const db=new DatabaseSync(join(dir,'requests.sqlite'));
  db.exec('UPDATE requests SET result=NULL');
  db.close();
  assert.equal((await second.send(message)).status,'unknown');
  assert.equal(calls,1);
  let bytes=0;
  for(let i=0;i<100;i++){
    chat.partial+='y'.repeat(20);
    second.notify();
    const [patch]=await once(second.ws,'out');
    assert.equal(patch.delta,'y'.repeat(20));
    bytes+=Buffer.byteLength(JSON.stringify(patch));
  }
  t.diagnostic(`${bytes} bytes for 100 JSON patches, 2000 bytes of new text`);
  assert.ok(bytes<15000);
  assert.throws(()=>images(dir,['../paired']),/Invalid/);
});

test('a replacement socket gets the final persisted ack without another sync or dispatch',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pi-reconnect-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const hold=Promise.withResolvers();
  let calls=0;
  const work={list:()=>[],command:()=>{calls++;return hold.promise}};
  const requestId=randomUUID();
  function client(){
    const ws=new EventEmitter();
    const replies=[];
    ws.readyState=1;
    ws.send=raw=>{
      const frame=JSON.parse(raw);
      if(frame.type==='ack')replies.push(frame);
    };
    ws.close=code=>assert.fail(`closed ${code}`);
    connect(ws,work,{dir,demo:true,host:'test',project:'repo'});
    return {ws,replies,receive:msg=>ws.listeners('message')[0](Buffer.from(JSON.stringify(msg)))};
  }
  const first=client();
  await first.receive({type:'sync'});
  const command=first.receive({type:'command',requestId,action:'prompt',body:{text:'/inspect'}});
  first.ws.readyState=3;
  first.ws.emit('close');
  const next=client();
  await next.receive({type:'sync',pending:[requestId]});
  // Finish Pi's command while the replacement socket is reconciling it.
  work.refresh=()=>{queueMicrotask(()=>hold.resolve({disposition:'handled'}))};
  await next.receive({type:'sync',pending:[requestId]});
  await command;
  assert.deepEqual(next.replies.map(m=>m.status),['pending','pending','ok']);
  const db=new DatabaseSync(join(dir,'requests.sqlite'),{readOnly:true});
  const {result}=db.prepare('SELECT result FROM requests WHERE id=?').get(requestId);
  db.close();
  assert.deepEqual(next.replies.slice(2),[{type:'ack',requestId,...JSON.parse(result)}]);
  assert.equal(calls,1);
});

test('an unfinished action and failed discovery cannot block other results',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pi-pending-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const ws=new EventEmitter();
  ws.readyState=1;
  const messages=[];
  ws.send=s=>messages.push(JSON.parse(s));
  ws.close=code=>assert.fail(`closed ${code}`);
  const hold=Promise.withResolvers();
  connect(ws,{
    refresh:async()=>{throw Error('unavailable')},list:()=>[],
    command:async path=>{
      if (path==='/compact') return hold.promise;
      throw Object.assign(Error('Pi exited'),{code:'PI_OUTCOME_UNKNOWN'});
    }
  },{dir,demo:true,host:'test',project:'repo'});
  const receive=msg=>ws.listeners('message')[0](Buffer.from(JSON.stringify(msg)));
  await receive({type:'sync'});
  assert.match(messages[0].discoveryError,/refresh/);
  const [first,second]=[randomUUID(),randomUUID()];
  const outstanding=receive({type:'command',requestId:first,action:'compact',body:{}});
  await receive({type:'command',requestId:second,action:'prompt',body:{}});
  messages.length=0;
  await receive({type:'sync',pending:[first,second]});
  assert.equal(messages.find(m=>m.requestId===first).status,'pending');
  assert.equal(messages.find(m=>m.requestId===second).status,'unknown');
  hold.resolve({id:'a'});
  await outstanding;
  assert.equal(messages.filter(m=>m.requestId===first && m.status==='ok').length,1);
});

test('large chat writes preserve command and recovery acks under backpressure',async t=>{
  const dir=mkdtempSync(join(tmpdir(),'pi-slow-'));
  t.after(()=>rmSync(dir,{recursive:true,force:true}));
  const chat={id:'a',status:'idle',messages:[],partial:''};
  const ws=new EventEmitter();
  ws.readyState=1;
  ws.bufferedAmount=0;
  const frames=[],writes=[];
  ws.send=(json,done)=>{
    frames.push(JSON.parse(json));
    const bytes=Buffer.byteLength(json);
    ws.bufferedAmount+=bytes;
    writes.push(()=>{ws.bufferedAmount-=bytes;done?.()});
  };
  ws.close=code=>{ws.readyState=2;ws.closeCode=code};
  const drain=()=>{while(writes.length)writes.shift()()};
  let calls=0;
  connect(ws,{
    list:()=>[chat],
    command:()=>{
      chat.messages.push({text:'x'.repeat(4*1024*1024)});
      return {n:++calls};
    }
  },{dir,demo:true,host:'test',project:'repo'});
  const receive=msg=>ws.listeners('message')[0](Buffer.from(JSON.stringify(msg)));
  await receive({type:'sync',selected:'a'});
  drain();
  frames.length=0;
  const requestId=randomUUID();
  const ack={type:'ack',requestId,status:'ok',result:{n:1}};
  await receive({type:'command',requestId,action:'prompt',body:{id:'a',text:'hello'}});
  drain();
  assert.deepEqual(frames.map(m=>m.type),['patch','ack']);
  assert.deepEqual(frames[1],ack);
  frames.length=0;
  await receive({type:'sync',selected:'a',pending:[requestId]});
  await receive({type:'sync',selected:'a'});
  await receive({type:'sync'});
  assert.equal(frames.length,1);
  drain();
  assert.deepEqual(frames.map(m=>m.type),['state','state','ack']);
  assert.equal(frames[1].chat,null);
  assert.deepEqual(frames[2],ack);
  assert.equal(calls,1);
  assert.equal(ws.closeCode,undefined);
});

test('a stalled socket cannot accumulate unbounded acknowledgments',async()=>{
  const ws=new EventEmitter();
  ws.readyState=1;
  ws.send=()=>{ws.bufferedAmount=5*1024*1024};
  ws.close=code=>{ws.readyState=2;ws.closeCode=code};
  connect(ws,{list:()=>[],command:()=>({})},{dir:'',demo:true,host:'test',project:'repo'});
  const receive=msg=>ws.listeners('message')[0](Buffer.from(JSON.stringify(msg)));
  await receive({type:'sync'});
  const query=()=>receive({type:'command',requestId:randomUUID(),action:'models',body:{}});
  for(let i=0;i<128;i++)await query();
  assert.equal(ws.closeCode,undefined);
  await query();
  assert.equal(ws.closeCode,1013);
});
