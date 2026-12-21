// Real Pi RPC processes, a scripted loopback provider, and a simulated phone controller.
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import {createServer} from 'node:http';
import {createInterface} from 'node:readline';
import {mkdtempSync,writeFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

const dir=mkdtempSync(join(tmpdir(),'pi-controller-'));
const launch={action:'session.start',requestId:'r1',prompt:'Check how the theme is restored.'};
const replies=[
  ['Ask another session to check theme restore.',JSON.stringify(launch)],
  [launch.prompt,'The header reads local storage before checking for a browser.'],
  ['Which file?', 'src/components/Header.tsx'],
  ['Reply from Theme review: src/components/Header.tsx','I received the file name.']
];
const server=createServer(async(req,res)=>{
  let body='';
  for await(const chunk of req)body+=chunk;
  const {messages}=JSON.parse(body);
  const content=messages.at(-1).content;
  const text=typeof content==='string'?content:content[0].text;
  const answer=replies.find(([prompt])=>prompt===text)?.[1];
  if(!answer){res.writeHead(400).end('Unexpected prompt');return}
  res.writeHead(200,{'Content-Type':'text/event-stream'});
  for(const delta of [{role:'assistant',content:answer},{}]){
    const data={id:'local',object:'chat.completion.chunk',model:'fixture',created:1,
      choices:[{index:0,delta,finish_reason:delta.content?null:'stop'}]};
    res.write(`data: ${JSON.stringify(data)}\n\n`);
  }
  res.end('data: [DONE]\n\n');
});
const children=[];
function start(name){
  const child=spawn('pi',['--mode','rpc','--offline','--no-tools','--no-extensions','--no-mcp',
    '--no-approve','--no-context-files','--no-skills','--no-prompt-templates','--agent-dir',dir,
    '--session-dir',join(dir,'sessions'),'--model','local/fixture','--name',name],
    {cwd:dir,env:{PATH:process.env.PATH,HOME:dir},stdio:['pipe','pipe','inherit']});
  children.push(child);
  const lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  async function rpc(type,fields={}){
    child.stdin.write(JSON.stringify({type,...fields})+'\n');
    for(;;){
      const {done,value}=await lines.next();
      assert.ok(!done,'Pi closed unexpectedly');
      const msg=JSON.parse(value);
      if(msg.type==='response'){
        assert.equal(msg.success,true,msg.error);
        if(type!=='prompt')return msg.data;
      }
      if(msg.type==='message_end'&&msg.message.role==='assistant'){
        assert.equal(msg.message.stopReason,'stop',msg.message.errorMessage);
        return msg.message.content.find(part=>part.type==='text').text;
      }
    }
  }
  return {rpc,send:message=>rpc('prompt',{message})};
}
const timeout=setTimeout(()=>children.forEach(c=>c.kill()),20000);
try{
  await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
  const local={api:'openai-completions',baseUrl:`http://127.0.0.1:${server.address().port}/v1`,
    apiKey:'fixture',models:[{id:'fixture',name:'Fixture',reasoning:false}]};
  writeFileSync(join(dir,'models.json'),JSON.stringify({providers:{local}}));
  const origin=start('Dashboard');
  const request=JSON.parse(await origin.send(replies[0][0]));
  // Fixed fixture approval only. A production controller must never parse chat text as authority.
  assert.deepEqual(request,launch);
  const peer=start('Theme review');
  assert.equal(await peer.send(request.prompt),replies[1][1]);
  const reply=await peer.send('Which file?');
  assert.equal(await origin.send(`Reply from Theme review: ${reply}`),replies[3][1]);
  const [a,b]=await Promise.all([origin.rpc('get_state'),peer.rpc('get_state')]);
  assert.ok(a.sessionId&&b.sessionId&&a.sessionId!==b.sessionId);
  assert.notEqual(a.sessionFile,b.sessionFile);
  for(const [session,expected] of [[origin,[0,3]],[peer,[1,2]]]){
    const {messages}=await session.rpc('get_messages');
    const turns=messages.filter(m=>m.role!=='system');
    assert.deepEqual(turns.map(m=>m.role),['user','assistant','user','assistant']);
    assert.deepEqual(turns.map(m=>typeof m.content==='string'?m.content:m.content[0].text),
      expected.flatMap(i=>replies[i]));
  }
  console.log('Separate sessions: launch prompt, follow-up, routed reply and independent histories passed');
}finally{
  clearTimeout(timeout);
  await Promise.all(children.map(c=>new Promise(resolve=>{
    if(c.exitCode!==null||c.signalCode)return resolve();
    c.once('exit',resolve);
    c.kill();
  })));
  server.close();
  rmSync(dir,{recursive:true,force:true});
}
