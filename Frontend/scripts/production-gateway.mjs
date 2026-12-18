import https from 'node:https';
import {readFile,stat} from 'node:fs/promises';
import {resolve,extname,sep} from 'node:path';
import {Readable} from 'node:stream';
import {onRequest} from '../functions/api/[[path]].ts';

const root=resolve('dist');
const rules=[];
let rule;
for(const line of (await readFile(resolve(root,'_headers'),'utf8')).split(/\r?\n/)){
  if(!line.trim() || line.trimStart().startsWith('#'))continue;
  if(!/^\s/.test(line)){rule={path:line.trim(),headers:[]};rules.push(rule);}
  else if(rule){const split=line.indexOf(':');if(split>0)rule.headers.push([line.slice(0,split).trim(),line.slice(split+1).trim()]);}
}
const nativeFetch=globalThis.fetch;
let next=0;
const upstreamCounts={'http://127.0.0.1:18099':0,'http://127.0.0.1:18100':0};
// Local transport adapter for the real Pages handler. It is never part of the deployed Function.
globalThis.fetch=(url,init={})=>{
  const target=new URL(url);
  if(target.origin!=='https://qa-origin.run.app')throw new Error('Unexpected upstream');
  const origin=process.env.QA_SINGLE_INSTANCE==='1'?'http://127.0.0.1:18099':
    next++%2?'http://127.0.0.1:18100':'http://127.0.0.1:18099';
  upstreamCounts[origin]++;
  return nativeFetch(origin+target.pathname+target.search,{...init,duplex:'half'});
};
const types={'.html':'text/html; charset=utf-8','.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png'};
const server=https.createServer({key:await readFile(process.env.QA_TLS_KEY),cert:await readFile(process.env.QA_TLS_CERT)},async(req,res)=>{
  try {
    const url=new URL(req.url,'https://localhost:15200');
    if(url.pathname==='/__qa/metrics'){res.setHeader('Content-Type','application/json');res.end(JSON.stringify(upstreamCounts));return;}
    if(url.pathname.startsWith('/api/')){
      const headers=new Headers(req.headers);
      headers.set('CF-Connecting-IP',req.socket.remoteAddress.replace(/^::ffff:/,''));
      const request=new Request(url,{method:req.method,headers,
        body:['GET','HEAD'].includes(req.method)?undefined:Readable.toWeb(req),duplex:'half'});
      const response=await onRequest({request,env:{API_ORIGIN:'https://qa-origin.run.app',PROXY_SHARED_SECRET:process.env.PROXY_SHARED_SECRET}});
      res.statusCode=response.status;
      for(const [key,value] of response.headers)if(key!=='set-cookie')res.setHeader(key,value);
      if(response.headers.getSetCookie().length)res.setHeader('Set-Cookie',response.headers.getSetCookie());
      if(response.body)Readable.fromWeb(response.body).pipe(res);else res.end();
      return;
    }
    let file=resolve(root,'.'+decodeURIComponent(url.pathname));
    if(!file.startsWith(root+sep) && file!==root){res.writeHead(404).end();return;}
    if(!await stat(file).then(s=>s.isFile()).catch(()=>false))file=resolve(root,'index.html');
    const content=await readFile(file);
    res.setHeader('Content-Type',types[extname(file)] ?? 'application/octet-stream');
    res.setHeader('Cache-Control',url.pathname.startsWith('/assets/')?'public,max-age=31536000,immutable':'no-cache');
    res.setHeader('X-Content-Type-Options','nosniff');
    for(const item of rules){
      const matches=item.path.endsWith('*')?url.pathname.startsWith(item.path.slice(0,-1)):
        url.pathname===item.path || item.path==='/index.html' && file===resolve(root,'index.html');
      if(matches)for(const [name,value]of item.headers)res.setHeader(name,value);
    }
    res.end(content);
  }catch {res.writeHead(502).end('Local QA gateway failed');}
});
server.listen(15200,'localhost',()=>console.log('Production QA HTTPS gateway ready'));
process.on('SIGTERM',()=>server.close());
