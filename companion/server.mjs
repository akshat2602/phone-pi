import {createServer} from 'node:http';
import {createHash,randomBytes,randomUUID} from 'node:crypto';
import {execFileSync} from 'node:child_process';
import {existsSync,mkdirSync,readFileSync,rmSync,writeFileSync} from 'node:fs';
import {homedir} from 'node:os';
import {join,basename} from 'node:path';
import {pathToFileURL} from 'node:url';
import {workspace} from './rpc.mjs';
import {fixture} from './fixture.mjs';

const secret=()=>randomBytes(32).toString('base64url');
const hash=text=>createHash('sha256').update(text).digest('hex');
const root=process.env.PI_REMOTE_HOME||join(homedir(),'.local/state/pi-remote');

export async function companion({dir=root,demo=true,port=8787,now=Date.now}={}){
  const phone=join(dir,'paired');
  const mode=demo?'demo':'live';
  const pairing=token=>mode+':'+hash(mode+':'+token);
  const paired=existsSync(phone);
  if(paired&&!new RegExp(`^${mode}:[a-f0-9]{64}$`).test(readFileSync(phone,'utf8')))
    throw Error(`Existing pairing is not valid for --${mode}. Run node companion/server.mjs --unpair, then re-pair.`);
  const project=join(dir,mode,hash(process.cwd()).slice(0,20));
  mkdirSync(join(project,'sessions'),{recursive:true,mode:0o700});
  const model=demo?await fixture(project):null;
  let code=paired?null:secret();
  const expires=now()+120000;
  let revision=randomUUID();
  const waiting=new Set();
  const work=workspace(project,demo,()=>{
    revision=randomUUID();
    for(const wake of waiting)wake();
  });
  const server=createServer(async(req,res)=>{
    const reply=(status,body)=>{
      res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'});
      res.end(JSON.stringify(body));
    };
    const deny=()=>reply(403,{error:'Pair again on the PC'});
    try{
      const url=new URL(req.url,'http://127.0.0.1');
      const pair=url.pathname==='/pair';
      if(req.headers.origin)return deny();
      const credential=req.headers.authorization?.match(/^Bearer ([\w-]{43})$/)?.[1];
      const authorized=()=>credential&&existsSync(phone)&&pairing(credential)===readFileSync(phone,'utf8');
      if(!pair&&!authorized())return deny();
      if(req.method==='GET'&&url.pathname==='/state'){
        if(url.searchParams.get('since')===revision){
          await new Promise(resolve=>{
            const wake=()=>{clearTimeout(timer);waiting.delete(wake);resolve()};
            const timer=setTimeout(wake,15000);
            waiting.add(wake);res.once('close',wake);
          });
        }
        if(!authorized())return deny();
        return reply(200,{revision,demo,project:basename(process.cwd()),sessions:work.list()});
      }
      if(req.method!=='POST'||req.headers['content-type']?.split(';')[0]!=='application/json')return deny();
      let data='';
      req.setEncoding('utf8');
      for await(const chunk of req){
        data+=chunk;
        if(data.length>16384)return reply(413,{error:'Request too large'});
      }
      const body=JSON.parse(data);
      if(!body||typeof body!=='object'||Array.isArray(body))return reply(400,{error:'Expected an object'});
      if(pair){
        if(!code||now()>=expires||body.code!==code||existsSync(phone))return deny();
        const token=secret();
        writeFileSync(phone,pairing(token),{flag:'wx',mode:0o600});
        code=null;
        return reply(200,{token});
      }
      if(!authorized())return deny();
      const result=work.command(url.pathname,body);
      return result?reply(200,result):reply(409,{error:'Session busy or request no longer available'});
    }catch(error){
      if(error instanceof SyntaxError)return reply(400,{error:'Invalid JSON'});
      if(error.code==='EEXIST')return deny();
      reply(500,{error:'Check the companion on the PC'});
    }
  });
  await new Promise((resolve,reject)=>{
    server.once('error',reject);
    server.listen(port,'127.0.0.1',resolve);
  }).catch(e=>{model?.close();throw e});
  return {code,port:server.address().port,close(){
    server.close();server.closeAllConnections();
    work.close();model?.close();
  }};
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
  const usb=args.includes('--usb');
  const app=await companion({demo:args.includes('--demo')});
  const url=usb?'http://127.0.0.1:8787':'https://'+JSON.parse(execFileSync('tailscale',['status','--json'])).Self.DNSName.replace(/\.$/,'');
  console.log(`Pi Remote · ${args[0].slice(2)} · ${url} · listening on 127.0.0.1:8787`);
  if(app.code){
    const payload=`${url}#${app.code}`;
    console.log('Pair one phone within two minutes. Keep this code private.');
    if(usb)console.log(payload);
    else execFileSync('qrencode',['-t','ANSIUTF8'],{input:payload,stdio:['pipe','inherit','inherit']});
  }else console.log('Phone already paired.');
  for(const signal of ['SIGINT','SIGTERM'])process.once(signal,()=>app.close());
}
