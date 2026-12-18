import {request,expect} from '@playwright/test';
import {readFile,writeFile} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import {randomUUID} from 'node:crypto';
const output='../Backend/.local/vps-qa';
const env=Object.fromEntries((await readFile(output+'/qa.env','utf8')).split(/\r?\n/).filter(Boolean).map(l=>{const i=l.indexOf('=');return[l.slice(0,i),l.slice(i+1)];}));
if(env.COMPOSE_PROJECT_NAME!=='pj-vps-qa')throw Error('QA only');
const client=await request.newContext({baseURL:'https://localhost:15443',ignoreHTTPSErrors:true,timeout:60000});
const evidence={security:[],runs:[],soak:[]};
let token;
async function api(path,method='GET',data,key){
 const r=await client.fetch('/api/v1'+path,{method,data,headers:{Authorization:'Bearer '+token,...(key?{'Idempotency-Key':key}:{})}});
 const text=await r.text();let body;try{body=JSON.parse(text);}catch{}
 if(!r.ok())throw Error(path+' '+r.status()+' '+body?.code);
 return body;
}
try{
 let csrf=await(await client.get('/api/v1/auth/csrf')).json();
 const login=await client.post('/api/v1/auth/login',{headers:{[csrf.headerName]:csrf.token},data:{username:env.BOOTSTRAP_USERNAME,password:env.BOOTSTRAP_PASSWORD}});
 expect(login.status()).toBe(200);token=(await login.json()).accessToken;
 expect((await client.storageState()).cookies.some(c=>c.name==='__Host-poker-refresh'&&c.secure&&c.httpOnly)).toBe(true);
 expect((await client.post('/api/v1/auth/login',{data:{username:'invalid',password:'invalid'}})).status()).toBe(403);
 evidence.security.push('HTTPS Secure HttpOnly cookie and missing-CSRF rejection');
 csrf=await(await client.get('/api/v1/auth/csrf')).json();
 const name='vps-throttle-'+randomUUID().slice(0,8),statuses=[];
 for(let i=0;i<11;i++){
  const r=await client.post('/api/v1/auth/login',{headers:{[csrf.headerName]:csrf.token,'X-Forwarded-For':'198.51.100.'+(i+1),'CF-Connecting-IP':'203.0.113.'+(i+1)},data:{username:name,password:'invalid-password'}});
  statuses.push(r.status());expect(r.status()).toBe(i<10?401:429);
 }
 evidence.security.push({spoofedHeadersThrottle:statuses});
 const product=await api('/products','POST',{code:'VPS-'+randomUUID().slice(0,8),name:'VPS QA',category:'COFFEE',price:25000,trackInventory:true});
 await api('/inventory/receipts','POST',{productId:product.id,quantity:100000,reason:'VPS QA'},randomUUID());
 const shifts=await api('/shift-templates');
 try{await api('/shifts/current');}catch{await api('/shifts/open','POST',{templateId:shifts[0].id,openingCash:100000});}
 for(const users of [5,10,20,50]){
  const rows=[],start=performance.now();
  await Promise.all(Array.from({length:users},async(_,index)=>{
   for(let cycle=0;cycle<10;cycle++){
    const t=performance.now();let ok=true;
    try{
     if(cycle===0){const order=await api('/orders','POST',{items:[{productId:product.id,quantity:1}]});const key=randomUUID();await api('/orders/'+order.order.id+'/checkout','POST',{method:'CASH',amountReceived:25000},key);await api('/orders/'+order.order.id+'/checkout','POST',{method:'CASH',amountReceived:25000},key);}
     else await api(['/products?size=20','/tables?size=20','/dashboard','/reports/revenue','/inventory?size=20'][(index+cycle)%5]);
    }catch{ok=false;}
    rows.push({ms:performance.now()-t,ok});
   }
  }));
  const times=rows.map(r=>r.ms).sort((a,b)=>a-b),q=p=>times[Math.ceil(times.length*p)-1];
  evidence.runs.push({users,operations:rows.length,seconds:(performance.now()-start)/1000,p50:q(.5),p95:q(.95),p99:q(.99),errors:rows.filter(r=>!r.ok).length});
  await writeFile(output+'/vps-api.json',JSON.stringify(evidence,null,2));
 }
 const duration=Number(process.env.VPS_SOAK_SECONDS??900),start=Date.now();
 while(Date.now()-start<duration*1000){
  await api('/dashboard');await api('/tables?size=20');
  const stats=execFileSync('docker',['stats','--no-stream','--format','{{json .}}','pj-vps-qa-app-1','pj-vps-qa-db-1','pj-vps-qa-web-1'],{encoding:'utf8'});
  evidence.soak.push({seconds:(Date.now()-start)/1000,stats:stats.trim().split('\n').map(JSON.parse)});
  await writeFile(output+'/vps-api.json',JSON.stringify(evidence,null,2));
  await new Promise(r=>setTimeout(r,4000));
 }
 console.log(JSON.stringify({security:evidence.security,runs:evidence.runs,soakSamples:evidence.soak.length},null,2));
}finally{await writeFile(output+'/vps-api.json',JSON.stringify(evidence,null,2));await client.dispose();}
