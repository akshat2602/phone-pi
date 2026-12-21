// Two isolated loopback companions. Only the workspace is replaceable; both
// paths use the real pairing, TLS, authorization, journal and WSS code.
import {execFileSync} from 'node:child_process';
import {mkdirSync,writeFileSync} from 'node:fs';
import {createRequire,syncBuiltinESMExports} from 'node:module';
import os from 'node:os';
import {join} from 'node:path';
import assert from 'node:assert/strict';

const [avd='5586',mode='rpc']=process.argv.slice(2);
assert.ok(['5586','5588'].includes(avd) && ['rpc','mock','tree','approval'].includes(mode));
const dir=`/tmp/opencode/pi-run/${avd}`;
const project=join(dir,'orbit-web');
mkdirSync(project,{recursive:true,mode:0o700});
process.chdir(project);
process.env.PI_REMOTE_LOCK_DIR=join(dir,'locks');
os.hostname=()=> 'studio-mac';
syncBuiltinESMExports();
const {companion}=await import('../companion/server.mjs');
if(process.env.PI_QA_DROP_ACK==='1'){
  const WebSocket=createRequire(new URL('../companion/server.mjs',import.meta.url))('ws');
  const {send,emit}=WebSocket.prototype;
  // A prior interrupted test may reconcile its journal during startup sync.
  let promptId;
  WebSocket.prototype.emit=function(event,...args){
    if(event==='message'){
      const message=JSON.parse(args[0].toString());
      if(message.type==='command'&&message.action==='prompt')promptId=message.requestId;
    }
    return emit.call(this,event,...args);
  };
  WebSocket.prototype.send=function(data,...args){
    const message=JSON.parse(data);
    if(message.type==='ack' && message.requestId===promptId && message.result?.disposition){
      WebSocket.prototype.emit=emit;
      WebSocket.prototype.send=send;
      writeFileSync(join(dir,'dropped-ack'),message.requestId);
      return this.terminate();
    }
    return send.call(this,data,...args);
  };
}
let createWorkspace;
if(mode==='approval')createWorkspace=(await import('./approval.mjs')).workspace;
else if(mode!=='rpc'){
  const {workspace}=await import('./workspace.mjs');
  createWorkspace=(...args)=>{
    const work=workspace(...args,mode);
    if(mode==='mock')process.once('SIGUSR2',work.finishOffline);
    return work;
  };
}
const app=await companion({dir,demo:true,usb:true,port:avd==='5586'?8787:8788,createWorkspace});
writeFileSync(join(dir,'pid'),String(process.pid));
app.showQR();
if(app.qr){
  const payload=JSON.stringify(app.qr);
  const png=execFileSync('qrencode',['-s','4','-l','M','-o','-'],{input:payload});
  const image=join(dir,'camera.jpg');
  execFileSync('magick',['-','-background','white','-alpha','remove','-gravity','center',
    '-extent','1280x960+280+0','-quality','100',image],{input:png});
  assert.equal(execFileSync('zbarimg',['-q','--raw',image],{encoding:'utf8'}).trim(),payload);
}
console.log(`AVD ${avd} ${mode} ready on ${app.ip}:${app.port}`);
for(const signal of ['SIGINT','SIGTERM']) process.once(signal,()=>app.close());
