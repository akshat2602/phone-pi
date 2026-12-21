import {randomUUID} from 'node:crypto';
import {execFileSync} from 'node:child_process';
import {mkdirSync,mkdtempSync,rmSync,writeFileSync} from 'node:fs';
import {join} from 'node:path';
import {fixture} from '../companion/fixture.mjs';

async function approve(req,res){
  let body='',last;
  try{
    for await(const chunk of req)body+=chunk;
    last=JSON.parse(body).messages.at(-1);
  }catch{return res.writeHead(400).end()}
  const done=last?.role==='tool';
  res.writeHead(200,{'Content-Type':'text/event-stream'});
  const send=(delta,finish_reason=null)=>res.write('data: '+JSON.stringify({
    id:'fixture',object:'chat.completion.chunk',created:1,model:'fixture',choices:[{index:0,delta,finish_reason}]
  })+'\n\n');
  send({role:'assistant'});
  // Leave this local stream open until the interruption test kills its RPC child.
  if(last?.role==='user'&&JSON.stringify(last.content).includes('Hold for queue test')){
    send({content:'Waiting for a follow-up'});
    return;
  }
  send(done?{content:'Finished'}:{tool_calls:[{index:0,id:randomUUID(),type:'function',
    function:{name:'bash',arguments:JSON.stringify({command:"printf 'approved\\n'"})}}]});
  send({},done?'stop':'tool_calls');
  res.end('data: [DONE]\n\n');
}

// The QA server runs one workspace per process. Mutate the native environment
// so os.homedir() and os.tmpdir() agree with Pi's child environment.
function environment(values){
  for(const key of Object.keys(process.env))delete process.env[key];
  Object.assign(process.env,values);
}

export async function workspace(state,_demo,changed){
  const cwd=process.cwd(),env={...process.env};
  const root=mkdtempSync('/tmp/opencode/pi-approval-');
  const dir=join(root,'agent'),project=join(root,'orbit-web');
  const sessions=join(dir,'sessions'),extensions=join(dir,'extensions');
  let model,work,closing;
  async function close(){
    try{await work?.close()}
    finally{
      model?.close();
      model?.closeAllConnections();
      process.chdir(cwd);
      environment(env);
      rmSync(root,{recursive:true,force:true});
    }
  }
  try{
    mkdirSync(project);
    mkdirSync(sessions,{recursive:true});
    mkdirSync(extensions);
    process.chdir(project);
    environment({
      HOME:root,TMPDIR:root,PATH:`${join(import.meta.dirname,'../companion/node_modules/.bin')}:/usr/bin:/bin`,
      PI_CODING_AGENT_DIR:dir,PI_REMOTE_SESSION_DIR:sessions,PI_REMOTE_LOCK_DIR:join(root,'locks'),
      GIT_CEILING_DIRECTORIES:root,GIT_CONFIG_NOSYSTEM:'1',JITI_FS_CACHE:'false',NODE_DISABLE_COMPILE_CACHE:'1'
    });
    execFileSync('git',['init','--quiet','--template=','--initial-branch=review-fixture']);
    mkdirSync('src');
    writeFileSync('src/theme.ts','export const theme = "dark";\n');
    mkdirSync(join(dir,'skills/verify'),{recursive:true});
    writeFileSync(join(dir,'skills/verify/SKILL.md'),'---\nname: verify\ndescription: Check the theme\n---\nReview contrast.');
    mkdirSync(join(dir,'prompts'));
    writeFileSync(join(dir,'prompts/check.md'),'---\ndescription: Check changes\n---\nCheck contrast before shipping.\n');
    model=await fixture(dir);
    model.removeAllListeners('request').on('request',approve);
    writeFileSync(join(dir,'settings.json'),JSON.stringify({defaultProvider:'local',defaultModel:'fixture'}));
    writeFileSync(join(extensions,'inspect.ts'),`export default pi=>pi.registerCommand('inspect',{
      handler:async(_,ctx)=>{await ctx.ui.confirm('Inspect?', 'Check project status')}
    })`);
    const {workspace}=await import('../companion/rpc.mjs');
    // Use the transport's private upload store and the isolated Pi home above.
    work=workspace(state,false,changed);
    return {...work,close:()=>closing??=close(),command(path,body,commitPending){
      if(path==='/model'&&(body.provider!=='local'||body.modelId!=='fixture'))return;
      return work.command(path,body,commitPending);
    }};
  }catch(error){
    await close();
    throw error;
  }
}
