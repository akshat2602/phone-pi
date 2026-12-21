import {createHash} from 'node:crypto';
import {join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import {isDeepStrictEqual} from 'node:util';
import type {WebSocket} from 'ws';
import type {workspace} from './rpc.mjs';

type Work = ReturnType<typeof workspace>;
type Meta = {dir:string, host:string, project:string, demo:boolean};
type CommitPending = (result:{id:string})=>void;
const uuid = /^[\da-f]{8}-(?:[\da-f]{4}-){3}[\da-f]{12}$/i;
const queries = new Set(['changes','tree','resources','paths','usage','models']);
type Reply = (requestId:string, ack:object)=>void;
const running = new Map<string,Set<Reply>>();

// Commit the intent before Pi can see it. A row without a result after a
// restart is deliberately never executed again.
async function command(work:Work, dir:string, requestId:string, reply:Reply, action?:string, body?:object) {
  const key = join(dir,requestId);
  const db = new DatabaseSync(join(dir,'requests.sqlite'));
  try {
    db.exec('CREATE TABLE IF NOT EXISTS requests (id TEXT PRIMARY KEY, digest TEXT, result TEXT)');
    const row = db.prepare('SELECT digest,result FROM requests WHERE id=?').get(requestId);
    const digest = createHash('sha256').update(JSON.stringify([action,body])).digest('hex');
    if (row) {
      if (action && digest !== row.digest) return {status:'error',error:'Request ID already used'};
      if (row.result) return JSON.parse(String(row.result));
      if (running.has(key)) return {status:'pending'};
      return {status:'unknown',error:'Outcome unknown. Check session history before sending again.'};
    }
    if (!action) return {status:'unknown',error:'Request not recorded. Check session history.'};
    db.prepare('INSERT INTO requests(id,digest) VALUES(?,?)').run(requestId,digest);
    const writeResult = db.prepare('UPDATE requests SET result=? WHERE id=?');
    let committed:object|undefined;
    const pending = dispatch(work,action,body!,result=>{
      const ack = {status:'ok',result};
      db.prepare('ATTACH DATABASE ? AS workspace').run(join(dir,'workspace.sqlite'));
      // A cross-file SQLite commit is atomic with on-disk rollback journals, not WAL.
      for (const schema of ['main','workspace']) {
        if (db.prepare(`PRAGMA ${schema}.journal_mode`).get()?.journal_mode!=='delete')
          throw Error('Queue recovery requires SQLite rollback journals');
        db.exec(`PRAGMA ${schema}.synchronous=FULL`);
      }
      db.exec('BEGIN IMMEDIATE');
      try {
        if (db.prepare('DELETE FROM workspace.pending_prompts WHERE id=?').run(result.id).changes!==1)
          throw Error('Pending message no longer recorded');
        if (writeResult.run(JSON.stringify(ack),requestId).changes!==1)
          throw Error('Request result was not recorded');
        db.exec('COMMIT');
      } catch (error) {
        if (db.isTransaction) db.exec('ROLLBACK');
        throw error;
      }
      committed = ack;
    });
    const listeners = new Set<Reply>();
    running.set(key,listeners);
    try {
      const ack = await pending;
      if (!committed) writeResult.run(JSON.stringify(ack),requestId);
      listeners.delete(reply);
      for (const notify of listeners) notify(requestId,committed ?? ack);
      return committed ?? ack;
    } finally {
      running.delete(key);
    }
  } finally {
    db.close();
  }
}

async function dispatch(work:Work,action:string,body:object,commitPending?:CommitPending) {
  try {
    const result = await work.command('/'+action,body,commitPending);
    return result ? {status:'ok',result} : {status:'error',error:'Session busy or request no longer available'};
  } catch (e) {
    if (e?.code === 'PI_OUTCOME_UNKNOWN') return {status:'unknown',error:'Outcome unknown. Check session history.'};
    return {status:'error',error:e instanceof Error ? e.message : 'Command failed'};
  }
}

function summary(s:any) {
  const {id,title,status,error,updated,pinned,archived,model,count,repo} = s;
  return {id,title,status,error,updated,pinned,archived,model,count,repo,waiting:!!s.permission};
}

export function connect(ws:WebSocket, work:Work, {dir,...meta}:Meta) {
  let selected:string|null = null;
  let revision = 0, sync = 0;
  let previous:any;
  let discoveryError:string|undefined;
  let timer:NodeJS.Timeout|undefined;
  const limit = 4*1024*1024;
  let deferred:boolean|undefined;
  const acks:string[] = [];
  let ackBytes = 0;
  function drain(error?:Error) {
    if (error || ws.readyState !== 1 || ws.bufferedAmount > limit) return;
    if (deferred !== undefined) {
      const force = deferred;
      deferred = undefined;
      publish(force);
    }
    if (acks.length) {
      ackBytes = 0;
      for (const ack of acks.splice(0)) ws.send(ack,drain);
    }
  }
  function send(value:object) {
    if (ws.readyState !== 1) return;
    const json = JSON.stringify(value);
    // A single snapshot or patch can fill the socket. Reserve one bounded batch
    // of acknowledgments behind it; state changes coalesce in publish instead.
    if (ws.bufferedAmount > limit) {
      ackBytes += Buffer.byteLength(json);
      if (acks.length >= 128 || ackBytes > limit) return ws.close(1013);
      acks.push(json);
    } else ws.send(json,drain);
  }
  function publish(force=false) {
    if (!sync || ws.readyState !== 1) return;
    if (ws.bufferedAmount > limit) {
      deferred ||= force;
      return;
    }
    const all = work.list();
    const sessions = all.map(summary);
    const chat = all.find(s=>s.id===selected && s.status!=='released') ?? null;
    if (force || !chat || chat.id !== previous?.chat?.id) {
      if (!force && !chat && previous?.chat === null && isDeepStrictEqual(previous.sessions,sessions)) return;
      send({type:'state',revision:++revision,...meta,directory:work.directory,sessions,chat,discoveryError});
    } else {
      const old = previous.chat;
      const fields:Record<string,unknown> = {};
      const patch:any = {type:'patch',id:selected,fields};
      if (!isDeepStrictEqual(previous.sessions,sessions)) patch.sessions = sessions;
      for (const name of new Set([...Object.keys(chat),...Object.keys(old)])) {
        const value = chat[name];
        if (isDeepStrictEqual(old[name],value)) continue;
        if (name==='partial' && value?.startsWith(old.partial ?? '')) {
          patch.delta = value.slice(old.partial?.length ?? 0);
        } else if (name==='messages' && isDeepStrictEqual(old.messages,value.slice(0,old.messages.length))) {
          patch.append = value.slice(old.messages.length);
        } else fields[name] = value ?? null;
      }
      if (!patch.delta && !patch.append && !patch.sessions && !Object.keys(fields).length) return;
      send({...patch,revision:++revision});
    }
    previous = structuredClone({sessions,chat});
  }
  const notify = () => {
    timer ??= setTimeout(()=>{timer=undefined;publish()},35);
  };
  function reply(requestId:string,ack:object) {
    publish();
    send({type:'ack',requestId,...ack});
  }
  ws.once('close',()=>{
    clearTimeout(timer);
    for (const listeners of running.values()) listeners.delete(reply);
  });
  ws.on('message',async (raw,binary)=>{
    try {
      if (binary || raw.length > 128*1024) return ws.close(1008);
      const msg = JSON.parse(raw.toString());
      if (msg.type==='sync') {
        const {pending=[],selected:id=null} = msg;
        if (!(id===null || typeof id==='string') || !Array.isArray(pending) ||
            pending.length>128 || pending.some(p=>typeof p!=='string'||!uuid.test(p))) return ws.close(1008);
        const generation = ++sync;
        selected = id;
        // Reconciliation must still work when the session store is unavailable.
        const refresh = Promise.resolve().then(()=>work.refresh?.());
        let deadline:NodeJS.Timeout|undefined;
        try {
          await Promise.race([refresh,new Promise((_,reject)=>{
            deadline=setTimeout(reject,6000);
          })]);
          if (generation===sync) discoveryError=undefined;
        } catch {
          if (generation===sync) discoveryError='Could not refresh sessions. Check the project on the PC and retry.';
        } finally {
          clearTimeout(deadline);
        }
        if (ws.readyState !== 1) return;
        if (generation===sync) publish(true);
        await Promise.all(pending.map(async requestId=>{
          // Subscribe and send pending in one turn so completion cannot overtake it.
          const listeners = running.get(join(dir,requestId));
          if (listeners) {
            listeners.add(reply);
            return send({type:'ack',requestId,status:'pending'});
          }
          send({type:'ack',requestId,...await command(work,dir,requestId,reply)});
        }));
        return;
      }
      const {requestId,action,body} = msg;
      if (!sync || msg.type!=='command' || typeof requestId!=='string' || !uuid.test(requestId) ||
          typeof action!=='string' || !/^[a-zA-Z]+$/.test(action) ||
          !body || typeof body!=='object' || Array.isArray(body)) return ws.close(1008);
      const ack = queries.has(action) ? await dispatch(work,action,body)
        : await command(work,dir,requestId,reply,action,body);
      reply(requestId,ack);
    } catch (e) {
      ws.close(e instanceof SyntaxError ? 1007 : 1011);
    }
  });
  return notify;
}
