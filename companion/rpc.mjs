import {spawn} from 'node:child_process';
import {createInterface} from 'node:readline';
import {randomUUID} from 'node:crypto';
import {homedir} from 'node:os';
import {join,resolve} from 'node:path';
import {readdirSync,openSync,readSync,closeSync,existsSync} from 'node:fs';

function message(m){
  if(!['assistant','user'].includes(m.role))return;
  const text=typeof m.content==='string'?m.content:m.content.filter(c=>c.type==='text').map(c=>c.text).join('');
  if(text)return {role:m.role,text:text.slice(-12000)};
}

// Pi supplies data, never executable UI or arbitrary Android actions.
function proposal(p){
  if(!p||!['button','session'].includes(p.kind)||![p.title,p.label,p.prompt].every(x=>typeof x==='string'&&x.trim())||
    p.title.length>100||p.label.length>32||p.prompt.length>2000||p.prompt.trimStart().startsWith('/'))return;
  const surfaceId=randomUUID();
  const components=[
    {id:'root',component:'Column',children:['title','open']},
    {id:'title',component:'Text',text:p.title},
    {id:'open',component:'Button',child:'label',action:{event:{name:'preview'}}},
    {id:'label',component:'Text',text:p.label}
  ];
  const card=[
    {version:'v0.9',createSurface:{surfaceId,catalogId:'https://a2ui.org/specification/v0_9/catalogs/basic/catalog.json'}},
    {version:'v0.9',updateComponents:{surfaceId,components}}
  ];
  return {id:surfaceId,kind:p.kind,title:p.title,prompt:p.prompt,card};
}

export function workspace(dir,demo,changed){
  const sessions=new Map();
  const children=new Map();
  const folder=join(dir,'sessions');
  function add(title,id=randomUUID(),file){
    const session={id,title,status:'released',messages:[],file};
    sessions.set(id,session);
    return session;
  }
  for(const file of readdirSync(folder).sort()){
    const id=file.match(/_([a-f0-9-]{36})\.jsonl$/i)?.[1];
    if(id)add(`Session ${id.slice(0,6)}`,id,join(folder,file));
  }
  // A path can be supplied only by the PC operator, never by the phone.
  if(!demo&&process.env.PI_REMOTE_SESSION){
    const path=resolve(process.env.PI_REMOTE_SESSION);
    const fd=openSync(path,'r');
    const buf=Buffer.alloc(16384);
    let header;
    try{header=JSON.parse(buf.toString('utf8',0,readSync(fd,buf)).split('\n')[0])}
    finally{closeSync(fd)}
    if(header.type!=='session'||typeof header.id!=='string'||header.cwd!==process.cwd())
      throw Error('Run in the selected Pi session’s working directory.');
    add('Terminal session',header.id,path);
  }
  function open(s,prompt){
    if(s.file&&!existsSync(s.file)){
      s.error='Session file unavailable on the PC';changed();return;
    }
    const args=['--mode','rpc','--offline','--no-extensions','--no-mcp','--no-approve',
      '--no-builtin-tools','--no-skills','--no-prompt-templates','--no-context-files',
      '-e',join(import.meta.dirname,'ownership/index.mjs'),'-e',join(import.meta.dirname,'phone.ts'),
      '--session-dir',folder,...(s.file?['--session',s.file]:['--session-id',s.id])];
    if(demo)args.push('--agent-dir',dir,'--model','local/fixture');
    const env=demo?{
      HOME:dir,PATH:process.env.PATH,TMPDIR:process.env.TMPDIR,
      PI_REMOTE_LOCK_DIR:process.env.PI_REMOTE_LOCK_DIR??join(homedir(),'.local/state/pi-remote/locks')
    }:process.env;
    const preload=`--import=${new URL('./ownership/index.mjs',import.meta.url).href}`;
    const child=spawn('pi',args,{env:{...env,NODE_OPTIONS:preload,PI_REMOTE_OWNER:'phone'}});
    children.set(s.id,child);
    s.status='opening';s.error='';
    const timeout=setTimeout(()=>{s.error='Pi did not start';child.kill()},15000);
    const write=obj=>child.stdin.write(JSON.stringify(obj)+'\n');
    child.send=write;
    child.on('error',()=>{s.error='Cannot start Pi. Check PATH.'});
    child.stdin.on('error',()=>child.kill());
    child.on('close',code=>{
      clearTimeout(timeout);
      children.delete(s.id);
      if(code===75)s.error='Active in terminal. Close Pi there, then reopen here.';
      if(!s.error&&s.status!=='closing')s.error='Session unavailable. Check terminal ownership and Pi on the PC.';
      // Pi creates a session file only once there is a conversation to keep.
      if(s.status==='closing'&&s.file&&!existsSync(s.file)&&!s.messages.length)sessions.delete(s.id);
      s.status='released';s.partial='';s.messages=[];s.proposal=null;
      changed();
    });
    createInterface({input:child.stdout}).on('line',line=>{
      let event;
      try{event=JSON.parse(line)}catch{return}
      const {type,command,data}=event;
      if(type==='response'&&!event.success){
        s.error=event.error||'Pi rejected the request';
        if(s.status==='opening')child.kill();
        else s.status='idle';
      }else if(type==='response'&&command==='get_state'){
        if(data.sessionId!==s.id){s.error='Unexpected session ID';child.kill();return}
        if(!data.sessionFile){child.kill();return}
        s.file=data.sessionFile;
        write({type:'get_messages'});
      }else if(type==='response'&&command==='get_messages'){
        clearTimeout(timeout);
        s.messages=data.messages.map(message).filter(Boolean).slice(-50);
        if(s.messages.length)s.title=s.messages.find(m=>m.role==='user')?.text.slice(0,44)||s.title;
        s.status='idle';
        if(prompt)send(s,prompt);
      }else if(type==='message_update'&&event.assistantMessageEvent?.type==='text_delta'){
        s.partial=((s.partial||'')+event.assistantMessageEvent.delta).slice(-12000);
      }else if(type==='message_end'){
        const m=message(event.message);
        if(m)s.messages=[...s.messages.slice(-49),m];
        if(event.message.role==='assistant')s.partial='';
        if(event.message.stopReason==='error')s.error=event.message.errorMessage||'Model failed';
      }else if(type==='tool_execution_end'&&event.toolName==='phone_control'&&!event.isError){
        s.proposal=proposal(event.result?.details);
      }else if(type==='agent_settled'){
        s.status='idle';s.partial='';
      }else if(type==='extension_ui_request'&&['confirm','input','select','editor'].includes(event.method)){
        write({type:'extension_ui_response',id:event.id,cancelled:true});
      }else return;
      changed();
    });
    createInterface({input:child.stderr}).on('line',line=>{
      if(line==='PI_REMOTE_LOCK_READY')write({type:'get_state'});
      else if(!line.startsWith('Warning: No project session found'))console.error(line);
    });
    changed();
  }
  function send(s,text){
    s.status='running';s.error='';
    children.get(s.id).send({type:'prompt',message:text});
    changed();
  }
  function command(path,body){
    const s=sessions.get(body.id);
    if(path==='/new'){
      const created=add('New session');
      open(created);
      return {id:created.id};
    }
    if(!s)return;
    if(path==='/open'&&s.status==='released')open(s);
    else if(path==='/stop'&&s.status==='running')children.get(s.id).send({type:'abort'});
    else if(s.status!=='idle')return;
    else if(path==='/release'){
      s.status='closing';children.get(s.id).stdin.end();changed();
    }else if(path==='/prompt'&&typeof body.text==='string'&&body.text.trim()&&body.text.length<=4000&&!body.text.trimStart().startsWith('/')){
      if(!s.messages.length)s.title=body.text.trim().slice(0,44);
      send(s,body.text);
    }else if(path==='/launch'&&s.proposal?.kind==='session'&&s.proposal.id===body.request){
      const p=s.proposal;
      s.proposal=null;
      const peer=add(p.title);
      open(peer,p.prompt);
      return {id:peer.id};
    }else return;
    return {id:s.id};
  }
  return {
    command,
    list:()=>Array.from(sessions.values(),({file,...session})=>session).reverse(),
    close:()=>{for(const child of children.values())child.stdin.end()}
  };
}
