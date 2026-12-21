import {randomUUID} from 'node:crypto';
import {closeSync,constants,fstatSync,mkdirSync,openSync,readSync,realpathSync,writeFileSync} from 'node:fs';
import type {IncomingMessage,ServerResponse} from 'node:http';
import {join} from 'node:path';

const maxBytes = 8*1024*1024;
// Terminal history uses a truncated SHA-256; phone uploads use UUIDv4.
const imageId = /^(?:[a-f0-9]{36}|[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12})$/;
function format(bytes:Buffer) {
  if (bytes.subarray(0,8).equals(Buffer.from('89504e470d0a1a0a','hex'))) return 'image/png';
  if (bytes.subarray(0,3).equals(Buffer.from('ffd8ff','hex'))) return 'image/jpeg';
  if (bytes.toString('latin1',0,4)==='RIFF' && bytes.toString('latin1',8,12)==='WEBP') return 'image/webp';
}

function imagePath(dir:string,id:string) {
  const folder=join(dir,'images');
  if (realpathSync(folder)!==folder) throw Error('Unsafe image directory');
  return join(folder,id);
}

function readImage(dir:string,id:unknown) {
  if (typeof id!=='string' || !imageId.test(id)) throw Error('Invalid image ID');
  let bytes:Buffer;
  try {
    const fd=openSync(imagePath(dir,id),constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK);
    try {
      const stat=fstatSync(fd);
      if (!stat.isFile() || stat.nlink!==1 || !stat.size || stat.size>maxBytes) throw Error('Invalid image');
      bytes=Buffer.alloc(stat.size);
      if (readSync(fd,bytes)!==bytes.length) throw Error('Incomplete image');
    } finally {closeSync(fd)}
  } catch {throw Error('Attachment unavailable. Select the image again.')}
  const mimeType=format(bytes);
  if (!mimeType) throw Error('Invalid image');
  return {bytes,mimeType};
}

export async function transfer(req:IncomingMessage,res:ServerResponse,{dir}:{dir:string}) {
  function reply(status:number,value:object) {
    res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store'});
    res.end(JSON.stringify(value));
  }
  if (req.method==='GET' && req.url?.startsWith('/files/')) {
    let image;
    try {image=readImage(dir,req.url.slice('/files/'.length))}
    catch {return reply(404,{error:'Image unavailable'})}
    res.writeHead(200,{'Content-Type':image.mimeType,'Content-Length':image.bytes.length,
      'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});
    return res.end(image.bytes);
  }
  if (req.method!=='POST' || req.url!=='/files') return reply(404,{error:'Unknown endpoint'});
  const chunks:Buffer[] = [];
  let size=0;
  for await (const chunk of req) {
    size+=chunk.length;
    if (size>maxBytes) return reply(413,{error:'Image exceeds 8 MB'});
    chunks.push(chunk);
  }
  const bytes=Buffer.concat(chunks);
  const mime=format(bytes);
  if (!mime || mime!==req.headers['content-type']) return reply(415,{error:'Expected PNG, JPEG or WebP'});
  const id=randomUUID();
  mkdirSync(join(dir,'images'),{recursive:true,mode:0o700});
  writeFileSync(imagePath(dir,id),bytes,{flag:'wx',mode:0o600});
  reply(200,{id});
}

export function images(dir:string,ids:unknown[]) {
  if (!Array.isArray(ids) || ids.length>4) throw Error('Attach up to four images');
  return ids.map(id=>{
    const {bytes,mimeType}=readImage(dir,id);
    return {type:'image',mimeType,data:bytes.toString('base64')};
  });
}
