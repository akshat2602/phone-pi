import {test} from 'node:test';
import assert from 'node:assert/strict';
import {existsSync,mkdirSync,mkdtempSync,realpathSync,rmSync,symlinkSync,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {pathToFileURL} from 'node:url';
import {runToolCall} from '@earendil-works/pi-agent-core';
import {createAgentSession,DefaultResourceLoader,SessionManager,SettingsManager,VERSION} from '@earendil-works/pi-coding-agent';

async function isolated(t,{shellCommandPrefix,tools=['read','grep','find','ls','bash'],noTools}={}) {
  assert.equal(VERSION,'1.10.0');
  const root = realpathSync(mkdtempSync(join(tmpdir(),'pi-gate-')));
  const cwd = join(root,'project');
  const agentDir = join(root,'agent');
  mkdirSync(cwd);
  mkdirSync(agentDir);
  const oldCwd = process.cwd();
  const env = {HOME:root,XDG_CONFIG_HOME:root,PI_OFFLINE:'1',PI_CODING_AGENT_DIR:agentDir,PI_REMOTE_EXPECT_CWD:cwd};
  const saved = Object.fromEntries(Object.keys(env).map(key=>[key,process.env[key]]));
  Object.assign(process.env,env);
  process.chdir(cwd);
  t.after(()=>{
    process.chdir(oldCwd);
    for (const [key,value] of Object.entries(saved)) {
      if (value===undefined) delete process.env[key];
      else process.env[key]=value;
    }
    rmSync(root,{recursive:true,force:true});
  });

  const settingsPath = join(agentDir,'settings.json');
  writeFileSync(settingsPath,JSON.stringify({shellCommandPrefix}));
  // Match the live CLI's --no-approve behavior and use its real extension loader.
  const settingsManager = SettingsManager.create(cwd,agentDir,{projectTrusted:false});
  const resourceLoader = new DefaultResourceLoader({
    cwd,agentDir,settingsManager,noExtensions:true,noSkills:true,noContextFiles:true,
    additionalExtensionPaths:[join(import.meta.dirname,'gate.ts')],
  });
  await resourceLoader.reload();
  assert.deepEqual(resourceLoader.getExtensions().errors,[]);
  const {session} = await createAgentSession({
    cwd,agentDir,settingsManager,resourceLoader,tools:noTools?undefined:tools,noTools,
    sessionManager:SessionManager.inMemory(cwd),
  });
  t.after(()=>session.dispose());
  const prompts = [];
  let allow = false;
  const errors = [];
  await session.bindExtensions({
    mode:'rpc',
    onError:error=>errors.push(error),
    uiContext:{confirm:async (title,message)=>{prompts.push({title,message});return allow}},
  });
  assert.deepEqual(errors,[]);
  let seq = 0;
  async function call(name,args) {
    const tools = session.agent.state.tools;
    const result = await runToolCall({id:`test-${++seq}`,type:'toolCall',name,arguments:args},{
      tools,context:{tools,messages:[]},assistantMessage:{role:'assistant',content:[]},
      beforeToolCall:session.agent.beforeToolCall,
    });
    return {error:result.isError,text:result.result.content[0]?.text};
  }
  return {root,cwd,settingsPath,session,prompts,allow:()=>{allow=true},call};
}

test('read tools deny outside paths and only search inside the selected project',async t=>{
  const {root,cwd,prompts,call} = await isolated(t);
  const outside = join(root,'project-other');
  mkdirSync(outside);
  writeFileSync(join(outside,'outside.txt'),'MARKER other');
  mkdirSync('src');
  writeFileSync('src/inside.txt','MARKER project');
  writeFileSync('src/with\u00a0space.txt','literal filename');
  symlinkSync(outside,'linked-dir');
  symlinkSync(join(outside,'outside.txt'),'linked-file');
  symlinkSync('src','inside-link');

  for (const tool of ['read','grep','find','ls']) {
    const target = tool==='read' ? '/outside.txt' : '';
    for (const path of [`${outside}${target}`,`~/project-other${target}`,`../project-other${target}`,
      `@${outside}${target}`,pathToFileURL(`${outside}${target}`).href,`linked-dir${target}`]) {
      const {error,text} = await call(tool,{path,pattern:tool==='find'?'*.txt':'MARKER'});
      assert.equal(error,true,`${tool}: ${path}`);
      assert.match(text,/limited to existing paths inside the selected project/);
    }
  }
  assert.equal((await call('read',{path:'linked-file'})).error,true);
  for (const path of ['src/inside.txt',join(cwd,'src/inside.txt'),'inside-link/inside.txt']) {
    assert.deepEqual(await call('read',{path}),{error:false,text:'MARKER project'});
  }
  // Pi preserves a literal Unicode-space filename when it comes from a file URL.
  assert.equal((await call('read',{path:pathToFileURL(join(cwd,'src/with\u00a0space.txt')).href})).text,'literal filename');
  const ls = await call('ls',{});
  assert.equal(ls.error,false);
  assert.match(ls.text,/^src\/$/m);
  assert.match(ls.text,/^linked-dir$/m);
  const grep = await call('grep',{pattern:'MARKER'});
  assert.equal(grep.error,false);
  assert.match(grep.text,/MARKER project/);
  assert.doesNotMatch(grep.text,/MARKER other/);
  const find = await call('find',{pattern:'*.txt'});
  assert.equal(find.error,false);
  assert.match(find.text,/src\/inside.txt/);
  assert.doesNotMatch(find.text,/outside\.txt/);
  assert.deepEqual(prompts,[]);
});

test('plain bash keeps one exact approval and config prefixes are blocked on reload',async t=>{
  const {session,settingsPath,prompts,allow,call} = await isolated(t);
  const command = 'printf approved > approval-marker';
  assert.deepEqual(await call('bash',{command}),{error:true,text:'Denied on the phone'});
  assert.equal(existsSync('approval-marker'),false);
  allow();
  assert.equal((await call('bash',{command})).error,false);
  assert.equal(existsSync('approval-marker'),true);
  const dialog = {title:'Allow bash once?',message:command};
  assert.deepEqual(prompts,[dialog,dialog]);

  writeFileSync(settingsPath,JSON.stringify({shellCommandPrefix:'printf prefix > prefix-marker'}));
  await session.reload();
  const blocked = await call('bash',{command:'printf unexpected > blocked-marker'});
  assert.equal(blocked.error,true);
  assert.match(blocked.text,/shellCommandPrefix/);
  assert.equal(existsSync('prefix-marker'),false);
  assert.equal(existsSync('blocked-marker'),false);
  assert.deepEqual(prompts,[dialog,dialog]);
});

test('global prefix is blocked on startup',async t=>{
  const {call,prompts} = await isolated(t,{shellCommandPrefix:'printf prefix > prefix-marker'});
  assert.match((await call('bash',{command:':'})).text,/shellCommandPrefix/);
  assert.equal(existsSync('prefix-marker'),false);
  assert.deepEqual(prompts,[]);
});

test('ls replacement does not enable built-ins under --no-builtin-tools',async t=>{
  const {session} = await isolated(t,{noTools:'builtin'});
  assert.deepEqual(session.getActiveToolNames(),[]);
});
