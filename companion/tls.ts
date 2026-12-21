import {execFileSync} from 'node:child_process';
import {X509Certificate} from 'node:crypto';
import {existsSync,readFileSync,rmSync,writeFileSync} from 'node:fs';
import {join} from 'node:path';

// OpenSSL 3+: with no config or output path, both PEM blocks go to stdout.
function issue(...args:string[]){
  try{
    return execFileSync('openssl',['req','-new','-x509','-config','/dev/null',
      '-newkey','ec','-pkeyopt','ec_paramgen_curve:P-256','-noenc',...args],
      {stdio:['ignore','pipe','pipe']});
  }catch{
    // An execFileSync error can contain private key bytes in stdout.
    throw Error('Cannot issue Pi Remote certificate. Check OpenSSL 3 or newer.');
  }
}

export function identity(dir:string,ip:string,paired:boolean){
  const path=join(dir,'ca.pem');
  if(existsSync(path)&&new X509Certificate(readFileSync(path)).validToDate.getTime()<=Date.now()+86400000){
    if(paired)throw Error('Pi Remote CA expired. Run --unpair, then re-pair.');
    rmSync(path);
  }
  if(!existsSync(path)){
    if(paired)throw Error('Pi Remote CA missing. Run --unpair, then re-pair.');
    const pem=issue('-days','3650','-subj','/CN=Pi Remote CA',
      '-addext','basicConstraints=critical,CA:TRUE,pathlen:0','-addext','keyUsage=critical,keyCertSign');
    writeFileSync(path,pem,{flag:'wx',mode:0o600});
  }
  const ca=new X509Certificate(readFileSync(path));
  function leaf(){
    const key=issue('-days','365','-CA',path,'-CAkey',path,'-subj','/CN=Pi Remote',
      '-addext','basicConstraints=critical,CA:FALSE','-addext','extendedKeyUsage=serverAuth',
      '-addext',`subjectAltName=IP:${ip}`);
    const cert=new X509Certificate(key);
    if(!cert.verify(ca.publicKey)||!cert.checkIP(ip))throw Error('Invalid Pi Remote certificate');
    return {key,cert:cert.toString(),minVersion:'TLSv1.2' as const};
  }
  return {ca:ca.raw.toString('base64'),leaf};
}
