import {spawnSync} from 'node:child_process';
import {createHash,randomUUID} from 'node:crypto';
import {existsSync,realpathSync} from 'node:fs';
import {homedir} from 'node:os';
import {dirname,join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import {isDeepStrictEqual} from 'node:util';
import {branchCommand} from './branch.ts';
import {discover,sessionFolder} from './discovery.ts';
import {extra} from './extra.ts';
import {startPi} from './process.ts';
import {images} from './transfer.ts';
import {attachment} from './tree.ts';

const uuid=/^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i;

function text(content){
  if(typeof content==='string')return content;
  return Array.isArray(content)?content.filter(c=>c.type==='text').map(c=>c.text).join(''):'';
}

function clearTools(s){
  s.tools=[];
  delete s.toolsAfter;
}

function archiveTools(s){
  if(!s.tools.length)return;
  // Bound snapshot size: each tool can carry 24,000 characters of evidence.
  s.previousTools=[...(s.previousTools??[]),...s.tools.map(item=>({...item,after:s.toolsAfter}))].slice(-40);
  clearTools(s);
}

function tool(s,io,id,name,args,result,error,partial=false){
  if(args){
    const title=args.command||args.path||args.pattern||args.title||name;
    const item={name,title:String(title).slice(0,200),detail:JSON.stringify(args,null,2).slice(0,12000)};
    io.calls.set(id,{item,input:item.detail});
    if(!s.tools.length)s.toolsAfter=s.messages.length;
    s.tools.push(item);
  }else{
    const call=io.calls.get(id);
    if(!call)return;
    call.item.detail=call.input+'\n'+text(result?.content).slice(0,12000);
    if(!partial){
      call.item.error=!!error;
      io.calls.delete(id);
    }
  }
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
  const cwd=realpathSync(process.cwd());
  const home=homedir();
  const directory=cwd.startsWith(home+'/')?'~'+cwd.slice(home.length):undefined;
  const sessions=new Map(),children=new Map();
  const db=new DatabaseSync(join(dir,'workspace.sqlite'));
  db.exec(`CREATE TABLE IF NOT EXISTS flags(id TEXT PRIMARY KEY,pinned INTEGER,archived INTEGER);
           CREATE TABLE IF NOT EXISTS uploads(digest TEXT PRIMARY KEY,id TEXT);
           CREATE TABLE IF NOT EXISTS pending_prompts(id TEXT PRIMARY KEY,payload TEXT NOT NULL)`);
  const flags=db.prepare('SELECT * FROM flags WHERE id=?');
  const save=db.prepare('INSERT OR REPLACE INTO flags VALUES(?,?,?)');
  const lookup=db.prepare('SELECT id FROM uploads WHERE digest=?');
  const remember=db.prepare('INSERT OR REPLACE INTO uploads VALUES(?,?)');
  const savePending=db.prepare('INSERT INTO pending_prompts VALUES(?,?)');
  const loadPending=db.prepare('SELECT payload FROM pending_prompts WHERE id=?');
  const deletePending=db.prepare('DELETE FROM pending_prompts WHERE id=?');
  let closed=false,refreshing;

  function add({id=randomUUID(),title='New session',updated=Date.now(),count=0,file}={}){
    const row=flags.get(id);
    const s={id,title,updated,count,file,directory,pinned:!!row?.pinned,archived:!!row?.archived,
      status:'released',messages:[],partial:'',tools:[]};
    sessions.set(id,s);
    return s;
  }
  async function scan(){
    const released=new Set([...sessions.values()].filter(s=>s.status==='released'));
    const found=await discover(cwd,dir,demo);
    if(closed)return;
    for(const item of found.sessions){
      const s=sessions.get(item.id);
      if(!s)add(item);
      else if(s.status==='released'&&released.delete(s))Object.assign(s,item);
    }
    for(const s of released)if(s.status==='released'&&sessions.get(s.id)===s)sessions.delete(s.id);
  }
  function refresh(){
    return refreshing??=scan().finally(()=>{refreshing=null});
  }

  function message(m,entryId,uploads){
    if(!['assistant','user'].includes(m.role))return;
    const body=text(m.content);
    const parts=Array.isArray(m.content)?m.content.filter(c=>c.type==='image'):[];
    if(!body&&!parts.length)return;
    const result={role:m.role,text:body,timestamp:m.timestamp,entryId};
    if(parts.length){
      // Match the images Pi actually persisted, after its resize/normalization.
      result.images=parts.slice(0,4).map(({data},i)=>{
        if(typeof data!=='string')return;
        const digest=createHash('sha256').update(data).digest('hex');
        const known=uploads?.[i]??lookup.get(digest)?.id;
        if(known&&existsSync(join(dir,'images',known))){
          if(uploads?.[i])remember.run(digest,known);
          return known;
        }
        return attachment(dir,data);
      }).filter(Boolean);
      if(!body&&!result.images.length)result.text='[Image]';
    }
    return result;
  }
  function finishPending(s,io,commit){
    if(commit)commit();
    else deletePending.run(s.id);
    io.queued=null;
    s.pending=null;
  }
  function returnPending(s,io,pending,commitPending){
    const result={id:s.id,pending};
    try{
      finishPending(s,io,commitPending&&(()=>commitPending(result)));
    }catch(cause){
      if(children.get(s.id)===io)interruptPending(s,io);
      throw Object.assign(Error('Could not record the recovered draft.',{cause}),{code:'PI_OUTCOME_UNKNOWN'});
    }
    return result;
  }
  function interruptPending(s,io){
    io.queued=null;
    s.pending={...s.pending,interrupted:true};
  }
  function confirmDelivery(s,io,queue){
    if(queue.delivered&&queue.disposition&&!queue.clearing&&!queue.uncertain)finishPending(s,io);
  }
  function lane(pending){
    return pending.mode==='steer'?'steering':'followUp';
  }
  // Pi assigns IDs just after message_end. Reconcile the new entries in order
  // so finalized user messages can be forked while the answer still streams.
  async function history(s,io,reset=false){
    const {entries,leafId}=await io.rpc('get_entries',reset?{}:{since:io.cursor});
    if(children.get(s.id)!==io)return;
    const byId=new Map(entries.map(e=>[e.id,e]));
    const path=[];
    for(let e=byId.get(leafId);e;e=byId.get(e.parentId)){
      byId.delete(e.id);
      if(e.type==='message')path.push(e);
    }
    if(reset){
      io.saved=0;
      io.toolCounts=Object.create(null);
      s.messages=[];
      clearTools(s);
      delete s.previousTools;
      s.stopped=false;
      io.calls.clear();
    }
    // Pi's session totals include all branches, even after compaction.
    for(const {type,message} of entries){
      if(type!=='message'||message.role!=='assistant'||!Array.isArray(message.content))continue;
      for(const part of message.content)if(part.type==='toolCall'&&part.name){
        io.toolCounts[part.name]=(io.toolCounts[part.name]??0)+1;
      }
    }
    for(const {message:m,id} of path.reverse()){
      if(m.role==='user'||m.role==='assistant')s.stopped=m.stopReason==='aborted';
      const chat=message(m,id);
      if(chat)s.messages[io.saved++]=chat;
      if(!reset)continue;
      if(m.role==='user')archiveTools(s);
      if(m.role==='assistant'&&Array.isArray(m.content)){
        for(const call of m.content)if(call.type==='toolCall')tool(s,io,call.id,call.name,call.arguments);
      }else if(m.role==='toolResult')tool(s,io,m.toolCallId,m.toolName,null,m,m.isError);
    }
    io.cursor=entries.at(-1)?.id??(reset?undefined:io.cursor);
    s.count=(reset?0:s.count)+entries.filter(e=>e.type==='message').length;
    const queue=io.queued;
    if(queue?.finalized&&entries.some(e=>e.type==='message'&&isDeepStrictEqual(e.message,queue.finalized))){
      // Pi publishes message_end before appending to the session. Wait for the indexed entry.
      queue.delivered=true;
      confirmDelivery(s,io,queue);
    }
  }
  async function state(s,io){
    const data=await io.rpc('get_state');
    io.verify(data);
    s.file=data.sessionFile;
    s.model=data.model?.name||data.model?.id||'';
    s.modelId=data.model?.id;
    s.provider=data.model?.provider;
    s.thinking=data.thinkingLevel;
    io.named=!!data.sessionName;
    if(io.named)s.title=data.sessionName;
  }
  function answer(s,io,allow){
    const {id}=s.permission;
    clearTimeout(io.expiry);
    s.permission=null;
    io.respond(id,allow);
    changed();
  }
  function event(s,io,e){
    if(e.reason==='manual'&&io.compact?.dispatched){
      if(e.type==='compaction_start')io.compact.started.resolve();
      if(e.type==='compaction_end'){
        io.compact.ended=true;
        io.compact.aborted=e.aborted;
      }
      return;
    }
    if(e.type==='extension_ui_request'){
      if(e.method==='confirm'&&s.status==='running'&&!s.permission&&!io.stopping){
        const branch=spawnSync('git',['branch','--show-current'],{cwd,encoding:'utf8',timeout:1000});
        s.permission={id:e.id,title:e.title,message:e.message,branch:branch.stdout?.trim()||undefined};
        if(e.timeout)io.expiry=setTimeout(()=>{
          if(s.permission?.id===e.id){s.permission=null;changed()}
        },e.timeout);
      }else if(['confirm','input','select','editor'].includes(e.method))io.respond(e.id);
      else return;
    }else if(s.status==='opening'||s.status==='closing')return;
    else if(e.type==='agent_start'){
      io.active=true;
      s.status='running';
    }else if(e.type==='message_start'&&e.message.role==='assistant'){
      io.turn=e;
    }else if(e.type==='turn_end'){
      io.turn=null;
    }else if(e.type==='message_update'&&e.assistantMessageEvent?.type==='text_delta'){
      s.partial+=e.assistantMessageEvent.delta;
    }else if(e.type==='message_end'){
      const m=e.message;
      let uploads;
      if(m.role==='user'){
        archiveTools(s);
        uploads=io.uploads;
        io.uploads=null;
        const queue=io.queued;
        if(queue?.dequeued&&!queue.observed&&!queue.uncertain){
          queue.observed=true;
          const body=text(m.content);
          // Pi can append image normalization hints to the text at delivery.
          if(body===queue.text||(queue.pending.images?.length&&body.startsWith(queue.text+'\n\n'))){
            queue.finalized=m;
            uploads=queue.pending.images;
          }
        }
      }
      const chat=message(m,undefined,uploads);
      if(m.role==='user'){
        if(!io.named&&!s.messages.length&&chat?.text)s.title=chat.text.replace(/\s+/g,' ').trim().slice(0,80);
        io.indexing=io.indexing.then(()=>history(s,io));
        io.indexing.then(changed,()=>io.fail('Unable to read Pi history.'));
      }
      if(chat)s.messages.push(chat);
      if(m.role==='assistant'){
        s.partial='';
        s.stopped=m.stopReason==='aborted';
      }
      if(m.stopReason==='error')s.error=m.errorMessage||'Model failed';
    }else if(e.type==='tool_execution_start'){
      tool(s,io,e.toolCallId,e.toolName,e.args);
      s.activity=`Running ${e.toolName}`;
    }else if(e.type==='tool_execution_update'){
      tool(s,io,e.toolCallId,e.toolName,null,e.partialResult,false,true);
    }else if(e.type==='tool_execution_end'){
      tool(s,io,e.toolCallId,e.toolName,null,e.result,e.isError);
      const active=io.calls.values().next().value;
      s.activity=active?`Running ${active.item.name}`:null;
      if(e.toolName==='phone_control'&&!e.isError)s.proposal=proposal(e.result?.details);
    }else if(e.type==='queue_update'){
      const size=e.steering.length+e.followUp.length;
      const queue=io.queued;
      if(queue){
        const active=e[lane(queue.pending)];
        if(size===1&&!io.queueSize&&active.length===1&&queue.text===undefined)queue.text=active[0];
        else if(size&&(size!==1||active[0]!==queue.text||queue.dequeued))queue.uncertain=true;
        // Both clear_queue and starting a queued turn emit this update.
        if(!size&&io.queueSize&&queue.text!==undefined)queue.dequeued=true;
      }
      io.queueSize=size;
    }else if(e.type==='agent_settled'){
      io.active=false;
      io.turn=null;
      s.activity=null;
      clearTimeout(io.expiry);
      s.permission=null;
      s.partial='';
      io.settling=io.indexing.then(()=>history(s,io)).then(()=>{
        if(children.get(s.id)!==io||s.status==='closing')return;
        if(!io.active){
          s.status='idle';
          if(io.queued?.disposition&&!io.queued.cleared&&!io.queued.clearing&&!io.queueSize)interruptPending(s,io);
        }
        s.updated=Date.now();
        io.settling=null;
        io.waitingForSettle?.resolve();
        io.waitingForSettle=null;
        changed();
      }).catch(()=>io.fail('Unable to refresh Pi history. Reopen the session.'));
    }else return;
    changed();
  }
  function open(s,prompt){
    if(closed)return;
    const folder=sessionFolder(cwd,dir,demo);
    if(s.file&&dirname(s.file)!==folder)throw Error('Session store changed. Refresh the workspace.');
    const io=startPi({cwd,dir,demo,folder,id:s.id,file:s.file},e=>event(s,io,e));
    io.calls=new Map();
    io.indexing=Promise.resolve();
    io.queueSize=0;
    children.set(s.id,io);
    s.status='opening';
    s.error='';
    changed();
    io.exited.then(({code,error})=>{
      clearTimeout(io.expiry);
      io.waitingForSettle?.reject(Object.assign(Error(error.message),{code:'PI_OUTCOME_UNKNOWN'}));
      children.delete(s.id);
      if(s.status!=='closing'||code!==0)s.error=error.message;
      else if(!existsSync(s.file)&&!s.messages.length)sessions.delete(s.id);
      clearTools(s);
      delete s.previousTools;
      Object.assign(s,{status:'released',messages:[],partial:'',permission:null,pending:null,proposal:null});
      changed();
    });
    io.ready.then(async()=>{
      await state(s,io);
      await history(s,io,true);
      if(closed||children.get(s.id)!==io)return;
      const saved=loadPending.get(s.id);
      s.pending=saved?{...JSON.parse(saved.payload),interrupted:true}:null;
      s.status='idle';
      if(prompt)await command('/prompt',{id:s.id,text:prompt});
      changed();
    }).catch(error=>{
      if(s.status==='opening')io.fail(error.message);
      else if(s.status==='idle'){s.error=error.message;changed()}
    });
    return {id:s.id};
  }
  async function send(s,io,body){
    const {text,mode}=body;
    if(typeof text!=='string'||text.length>64000||(!text.trim()&&!body.images?.length)||
        (mode!==undefined&&!['steer','followUp'].includes(mode))||s.pending||s.permission)return;
    if(text.startsWith('/')){
      const name=text.slice(1).split(' ')[0];
      if(name===branchCommand)return;
      const {commands}=await io.rpc('get_commands');
      const command=commands.find(c=>c.name===name);
      if(!command||command.sourceInfo?.path===join(import.meta.dirname,'branch.ts'))return;
      // Pi executes extension commands immediately, even with streamingBehavior.
      if(command.source==='extension'&&s.status==='running')return;
    }
    const busy=s.status==='running';
    // Only queue once Pi has written a session we can rediscover after a restart.
    if(io.settling||s.permission||(busy&&(!mode||io.queueSize||!existsSync(s.file))))return;
    const parts=images(dir,body.images??[]);
    let queue;
    if(!busy){
      s.status='running';
      s.started=Date.now();
      s.stopped=false;
      io.calls.clear();
      io.uploads=body.images;
      s.error='';
    }else{
      const pending={id:randomUUID(),text,mode,images:body.images};
      savePending.run(s.id,JSON.stringify(pending));
      queue=io.queued={pending};
      s.pending=pending;
    }
    changed();
    try{
      const {disposition}=await io.rpc('prompt',{message:text,images:parts,streamingBehavior:mode});
      if(disposition==='handled'&&!busy&&!io.active)s.status='idle';
      if(queue&&io.queued===queue){
        queue.disposition=disposition;
        if(disposition==='handled')finishPending(s,io);
        else{
          if(disposition==='started'){
            // The old run can settle during Pi's preflight, making this a new turn.
            if(queue.text!==undefined)queue.uncertain=true;
            else{
              queue.text=text;
              queue.dequeued=true;
            }
          }
          confirmDelivery(s,io,queue);
        }
      }
      return {id:s.id,disposition};
    }catch(error){
      if(!busy&&!io.active&&s.status==='running')s.status='idle';
      if(queue&&io.queued===queue){
        if(error.code!=='PI_OUTCOME_UNKNOWN'&&queue.text===undefined&&!queue.uncertain)finishPending(s,io);
        else if(!io.queueSize)interruptPending(s,io);
      }
      throw error;
    }finally{
      changed();
    }
  }
  async function clearQueue(s,io){
    const queue=io.queued;
    if(!queue||!io.queueSize)return;
    const turn=io.turn;
    queue.clearing=true;
    try{
      const cleared=await io.rpc('clear_queue');
      const removed=cleared[lane(queue.pending)];
      if(!queue.uncertain&&queue.text!==undefined&&removed.includes(queue.text)){
        // Between turns Pi may have pulled the message already, even if clear_queue lists it.
        queue.cleared=true;
        queue.clearInTurn=!!turn&&turn===io.turn;
        return queue;
      }
    }catch(error){
      queue.uncertain=true;
      throw error;
    }finally{
      queue.clearing=false;
      if(io.queued===queue){
        confirmDelivery(s,io,queue);
        if(io.queued===queue&&!queue.cleared&&!io.queueSize&&s.status==='idle')interruptPending(s,io);
      }
    }
  }
  function withCounts(usage,io){
    const counts=io.toolCounts;
    if(usage.tools&&Object.values(counts).reduce((sum,n)=>sum+n,0)===usage.tools)
      usage.toolCounts={...counts};
    return usage;
  }
  async function command(path,body,commitPending){
    if(closed)return;
    if(path==='/new')return open(add());
    const {id}=body;
    const s=sessions.get(id);
    if(!s)return;
    if(path==='/pin'||path==='/archive'){
      if(typeof body.value!=='boolean')return;
      const pinned=path==='/pin'?body.value:!body.value&&s.pinned;
      const archived=path==='/archive'?body.value:!body.value&&s.archived;
      save.run(id,+pinned,+archived);
      Object.assign(s,{pinned,archived});
      changed();
      return {id};
    }
    if(path==='/open'&&s.status==='released')return open(s);
    const io=children.get(id);
    if(!io||!['idle','running'].includes(s.status))return;
    if(path==='/permission'){
      if(!s.permission||s.permission.id!==body.request||typeof body.allow!=='boolean')return;
      answer(s,io,body.allow);
      return {id};
    }
    const {rpc}=io;
    if(path==='/cancelCompact'){
      const op=io.compact;
      if(!op?.operation||op.operation!==body.operation||op.cancelling||op.ended)return;
      op.cancelling=true;
      // Pi creates the abort controller only after its own preflight.
      await op.started.promise;
      if(io.compact!==op||op.ended||s.status!=='idle'||io.active)return;
      await rpc('abort');
      return {id};
    }
    if(path==='/models'){
      const [{models},{levels}]=await Promise.all([rpc('get_available_models'),rpc('get_available_thinking_levels')]);
      return {id,models:models.map(({id,provider,name})=>({id,provider,name})),levels};
    }
    const action=path.slice(1);
    if(['paths','resources','changes','usage','tree'].includes(action)){
      const result=await extra(action,body,s,rpc,dir,demo);
      if(action==='usage')return withCounts(result,io);
      if(action==='resources')result.resources=result.resources.filter(r=>r.name!==branchCommand);
      return result;
    }
    if(io.mutating||io.settling)return;
    io.mutating=true;
    try{
      if(path==='/prompt')return await send(s,io,body);
      if(path==='/cancelPending'&&s.pending&&s.pending.id===body.pendingId){
        let pending=s.pending;
        if(!pending.interrupted){
          const queue=await clearQueue(s,io);
          if(!queue)return;
          if(!queue.clearInTurn){
            if(io.settling)await io.settling;
            else if(s.status==='running'){
              io.waitingForSettle=Promise.withResolvers();
              await io.waitingForSettle.promise;
            }
          }
          if(queue.delivered&&!queue.uncertain)return;
          if(queue.uncertain){
            if(io.queued===queue)interruptPending(s,io);
            return;
          }
          pending=queue.pending;
        }
        return returnPending(s,io,pending,commitPending);
      }
      if(path==='/stop'&&s.status==='running'){
        io.stopping=true;
        if(s.permission)answer(s,io,false);
        const queue=await clearQueue(s,io);
        try{
          await rpc('abort');
          await io.settling;
        }catch(error){
          if(queue&&io.queued===queue&&children.get(id)===io)interruptPending(s,io);
          throw error;
        }
        if(!queue||queue.delivered&&!queue.uncertain)return {id};
        if(queue.uncertain){
          if(io.queued===queue)interruptPending(s,io);
          return {id};
        }
        return returnPending(s,io,queue.pending,commitPending);
      }
      const modelChange=path==='/model'||path==='/thinking';
      if(path!=='/fork'&&(s.pending||s.permission||(!modelChange&&s.status!=='idle')))return;
      if(path==='/release'){
        s.status='closing';
        changed();
        const {code,error}=await io.close();
        if(code!==0)throw error;
      }else if(path==='/launch'&&s.proposal?.kind==='session'&&s.proposal.id===body.request){
        const p=s.proposal;
        s.proposal=null;
        return open(add({title:p.title}),p.prompt);
      }else if(path==='/compact'){
        const {operation}=body;
        if(operation!==undefined&&(typeof operation!=='string'||!uuid.test(operation)))return;
        const op=io.compact={operation,started:Promise.withResolvers()};
        try{
          const usage=await extra(action,body,s,(type,fields)=>{
            if(type==='compact')op.dispatched=true;
            return rpc(type,fields);
          },dir,demo);
          return withCounts(usage,io);
        }catch(error){
          if(op.aborted&&error.code!=='PI_OUTCOME_UNKNOWN')return {cancelled:true};
          throw error;
        }finally{
          io.compact=null;
          op.started.resolve();
        }
      }else if(modelChange){
        if(path==='/model'){
          const {modelId,provider}=body;
          if(typeof modelId!=='string'||typeof provider!=='string')return;
          await rpc('set_model',{modelId,provider});
        }else{
          const {levels}=await rpc('get_available_thinking_levels');
          if(!levels.includes(body.level))return;
          await rpc('set_thinking_level',{level:body.level});
        }
        await state(s,io);
      }else{
        const result=await extra(action,body,s,rpc,dir,demo);
        if(!result)return;
        if(action==='branch'){
          await state(s,io);
          await history(s,io,true);
        }else if(action==='fork'){
          const {id,file,draft,images}=result;
          if(!id||!file||dirname(file)!==sessionFolder(cwd,dir,demo))throw Error('Invalid fork destination');
          const peer=sessions.get(id)??add({id,file,title:s.title});
          if(peer.file!==file||peer.status!=='released')throw Error('Fork is already in use');
          open(peer);
          return {id,draft,images};
        }
        return result;
      }
      return {id};
    }finally{
      io.mutating=false;
      io.stopping=false;
      changed();
    }
  }
  return {
    refresh,command,directory,
    list:()=>Array.from(sessions.values(),({file,...session})=>session)
      .sort((a,b)=>b.pinned-a.pinned||b.updated-a.updated),
    async close(){
      if(closed)return;
      closed=true;
      await Promise.all([...children.values()].map(io=>io.close()));
      db.close();
    }
  };
}
