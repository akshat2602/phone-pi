import {createServer} from 'node:https';
import {createHash,randomBytes,timingSafeEqual} from 'node:crypto';
import {execFileSync} from 'node:child_process';
import {lstatSync,mkdirSync,readFileSync,realpathSync,rmSync,watch,writeFileSync} from 'node:fs';
import {homedir,hostname,networkInterfaces} from 'node:os';
import {BlockList} from 'node:net';
import {join,basename,relative,resolve} from 'node:path';
import {pathToFileURL} from 'node:url';
import WebSocket,{WebSocketServer} from 'ws';
import {identity} from './tls.ts';
import {fixture} from './fixture.mjs';
import {connect} from './channel.ts';
import {transfer} from './transfer.ts';
import {canonical} from './ownership/files.mjs';

const secret=()=>randomBytes(32).toString('base64url');
const hash=text=>createHash('sha256').update(text).digest('hex');
const root=process.env.PI_REMOTE_HOME||join(homedir(),'.local/state/pi-remote');
const tailnet=new BlockList();
tailnet.addSubnet('100.64.0.0',10);
const active=ip=>networkInterfaces().tailscale0?.some(n=>n.address===ip);

function tailscaleIP(){
  const ip=execFileSync('tailscale',['ip','-4'],{encoding:'utf8',timeout:5000}).trim();
  if(!tailnet.check(ip)||!active(ip))throw Error('No active Tailscale IPv4 address on tailscale0');
  return ip;
}

function privateFile(path){
  const info=lstatSync(path,{throwIfNoEntry:false});
  if(info&&(!info.isFile()||info.nlink!==1||info.uid!==process.getuid()||(info.mode&0o077)))
    throw Error('Pi Remote credentials must be private, user-owned files without links.');
  return !!info;
}

export async function companion({dir=root,demo=true,usb=false,port=8787,now=Date.now,createWorkspace}={}){
  if(usb&&!demo)throw Error('Loopback is only available with --demo --usb');
  const cwd=realpathSync(process.cwd());
  // Git review includes untracked files. Never put private state in its scope.
  function outsideProject(path){
    const target=canonical(path);
    const rel=relative(cwd,target);
    if(rel!=='..'&&!rel.startsWith('../'))
      throw Error('PI_REMOTE_HOME and its private files must be outside the selected project.');
    return target;
  }
  dir=resolve(dir);
  const home=outsideProject(dir);
  mkdirSync(dir,{recursive:true,mode:0o700});
  const info=lstatSync(dir);
  if(!info.isDirectory()||info.uid!==process.getuid()||(info.mode&0o077)||realpathSync(dir)!==home)
    throw Error('PI_REMOTE_HOME must be a private directory owned by this user (0700).');
  dir=home;
  const phone=join(dir,'paired');
  const authority=join(dir,'ca.pem');
  const mode=demo?'demo':'live';
  const project=join(dir,mode,hash(cwd).slice(0,20));
  if(outsideProject(project)!==project)throw Error('Project state must not be linked.');
  privateFile(authority);
  let record=privateFile(phone)?readFileSync(phone,'utf8'):null;
  const unpair='Existing pairing does not match this mode, IP or CA. Run --unpair, then re-pair.';
  if(record!==null&&!record.startsWith(`v1:${mode}:`))throw Error(unpair);
  const ip=usb?'127.0.0.1':tailscaleIP();
  const {ca,leaf}=identity(dir,ip,record!==null);
  const prefix=`v1:${mode}:${ip}:${hash(ca)}:`;
  if(record!==null&&(!record.startsWith(prefix)||!/^[a-f0-9]{64}$/.test(record.slice(prefix.length))))
    throw Error(unpair);
  mkdirSync(join(project,'sessions'),{recursive:true,mode:0o700});
  const meta={dir:project,host:hostname(),project:basename(cwd),demo};
  const listeners=new Map();
  function current(){
    try{return record!==null&&privateFile(authority)&&privateFile(phone)&&readFileSync(phone,'utf8')===record}
    catch{return false}
  }
  function authorized(req){
    const token=req.headers.authorization?.match(/^Bearer ([\w-]{43})$/)?.[1];
    return token&&current()&&timingSafeEqual(Buffer.from(hash(token)),Buffer.from(record.slice(prefix.length)));
  }
  let code=null,expires,qrFile;
  function clearCode(){
    code=null;
    if(qrFile)rmSync(qrFile,{force:true});
    qrFile=null;
  }
  const server=createServer(leaf(),async(req,res)=>{
    const reply=(status,body)=>{
      res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'});
      res.end(JSON.stringify(body));
    };
    const deny=()=>reply(403,{error:'Pair again on the PC'});
    try{
      if(req.headers.origin!==undefined)return deny();
      if(req.url==='/files'||req.url?.startsWith('/files/')){
        if(!authorized(req))return deny();
        return await transfer(req,res,meta);
      }
      if(req.url!=='/pair'||req.method!=='POST'||req.headers['content-type']?.split(';')[0]!=='application/json')
        return deny();
      let data='';
      req.setEncoding('utf8');
      for await(const chunk of req){
        data+=chunk;
        if(data.length>16384)return reply(413,{error:'Request too large'});
      }
      const body=JSON.parse(data);
      if(!code||now()>=expires||body?.v!==1||body.code!==code)return deny();
      const token=secret();
      const next=prefix+hash(token);
      writeFileSync(phone,next,{flag:'wx',mode:0o600,flush:true});
      record=next;
      clearCode();
      return reply(200,{v:1,token,host:meta.host,demo});
    }catch(error){
      if(res.headersSent)return res.destroy();
      if(error instanceof SyntaxError)return reply(400,{error:'Invalid JSON'});
      if(error.code==='EEXIST')return deny();
      reply(500,{error:'Check the companion on the PC'});
    }
  });
  if(!usb)server.on('connection',socket=>{
    if(!socket.remoteAddress||!tailnet.check(socket.remoteAddress)||!active(ip))socket.destroy();
  });
  // The unlink and a queued command can reach the event loop in either order.
  class PairedSocket extends WebSocket{
    emit(event,...args){
      if(event==='message'&&!checkPairing())return false;
      return super.emit(event,...args);
    }
  }
  const wss=new WebSocketServer({noServer:true,WebSocket:PairedSocket,maxPayload:128*1024});
  server.on('upgrade',(req,socket,head)=>{
    socket.on('error',()=>socket.destroy());
    if(req.url!=='/ws'||req.headers.origin!==undefined||!authorized(req))
      return socket.end('HTTP/1.1 403 Forbidden\r\nConnection: close\r\nContent-Length: 0\r\n\r\n');
    wss.handleUpgrade(req,socket,head,ws=>{
      ws.on('error',()=>ws.terminate());
      let waiting=false;
      const ping=setInterval(()=>{
        if(waiting)return ws.terminate();
        waiting=true;
        ws.ping();
      },30000);
      ws.on('pong',()=>{waiting=false});
      ws.once('close',()=>{clearInterval(ping);listeners.delete(ws)});
      listeners.set(ws,connect(ws,work,meta));
    });
  });
  function checkPairing(){
    if(record===null)return false;
    if(current())return true;
    record=null;
    for(const ws of wss.clients){
      ws.close(4003,'Pairing revoked');
    }
    listeners.clear();
    server.closeAllConnections();
    return false;
  }
  let work,model,watcher,health,renew,expiry;
  function disconnect(){
    for(const ws of wss.clients)ws.terminate();
    listeners.clear();
    server.close();server.closeAllConnections();
  }
  function close(){
    clearInterval(health);
    clearInterval(renew);
    clearTimeout(expiry);
    watcher?.close();
    clearCode();
    disconnect();
    wss.close();
    model?.close();
    return work?.close();
  }
  try{
    // Local unpair and the injected visual fixture don't depend on the Pi SDK.
    createWorkspace??=(await import('./rpc.mjs')).workspace;
    if(demo)model=await fixture(project);
    work=await createWorkspace(project,demo,()=>{
      for(const notify of listeners.values())notify();
    });
    watcher=watch(dir,(_,file)=>{if(!file||file==='paired')checkPairing()});
    watcher.on('error',close);
    await new Promise((resolve,reject)=>{
      server.once('error',reject);
      server.listen(port,ip,()=>{
        server.off('error',reject);
        resolve();
      });
    });
    server.on('error',error=>{console.error(error.message);close()});
    port=server.address().port;
    health=setInterval(()=>{
      checkPairing();
      if(usb)return;
      // A VPN outage drops the transport, not the running Pi sessions.
      const available=active(ip);
      if(!available&&server.listening)disconnect();
      else if(available&&!server.listening)server.listen(port,ip);
    },1000);
    renew=setInterval(()=>{
      try{server.setSecureContext(leaf())}
      catch(error){console.error(error.message);close()}
    },21*86400000);
    let qr=null;
    if(record===null){
      code=secret();
      expires=now()+120000;
      expiry=setTimeout(clearCode,120000);
      qr={v:1,ip,port,ca,code,host:meta.host,demo};
    }
    function showQR(){
      if(!code)return console.log(record?'Phone already paired.':'Pairing code expired. Restart the companion.');
      const payload=JSON.stringify(qr);
      const number=String(parseInt(hash(payload).slice(0,8),16)%1000000).padStart(6,'0');
      qrFile=join(dir,usb?'qr.json':'qr.png');
      rmSync(qrFile,{force:true});
      const image=usb?payload:execFileSync('qrencode',['-l','M','-o','-'],{input:payload});
      writeFileSync(qrFile,image,{mode:0o600,flag:'wx'});
      if(!usb&&process.stdout.isTTY)
        execFileSync('qrencode',['-l','M','-t','ANSIUTF8'],{input:payload,stdio:['pipe','inherit','inherit']});
      console.log(`Pair within two minutes · ${qrFile} · keep private.`);
      console.log(`Confirm ${number.slice(0,3)} ${number.slice(3)}`);
    }
    return {ip,port,code,qr,showQR,close};
  }catch(error){
    await close();
    throw error;
  }
}

if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
  const args=process.argv.slice(2);
  if(args.join(' ')==='--unpair'){
    rmSync(join(root,'paired'),{force:true});
    console.log('Pairing removed. Restart the companion for a new QR.');
    process.exit(0);
  }
  if(!['--demo','--demo --usb','--live'].includes(args.join(' '))){
    console.error('Usage: node companion/server.mjs --demo [--usb] | --live | --unpair');
    process.exit(1);
  }
  const app=await companion({demo:args.includes('--demo'),usb:args.includes('--usb')});
  console.log(`Pi Remote · ${args[0].slice(2)} · https://${app.ip}:${app.port}`);
  try{app.showQR()}catch(error){app.close();throw error}
  for(const signal of ['SIGINT','SIGTERM'])process.once(signal,()=>app.close());
}
