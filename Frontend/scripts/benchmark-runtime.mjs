import {request,expect} from '@playwright/test';
import {readFile,writeFile} from 'node:fs/promises';
import {randomUUID,createHash} from 'node:crypto';
import {execFileSync} from 'node:child_process';
import {resolve} from 'node:path';

const directory=process.env.QA_OUTPUT_DIR,project=process.env.COMPOSE_PROJECT_NAME;
if(!/^pj8qa[0-9a-f]{8}$/.test(project??''))throw Error('Isolated QA project required');
const fixture=JSON.parse(await readFile(resolve(directory,'production-smoke.json'),'utf8'));
const baseURL='https://localhost:15200';
const samples=[],errors=[],runs=[],polling=[];
const resume=Number(process.env.QA_RESUME_USERS??0);
if(resume){
 const prior=JSON.parse(await readFile(resolve(directory,'load.json'),'utf8'));
 samples.push(...prior.samples);runs.push(...prior.runs);errors.push(...prior.errors);
}
const makeContext=()=>request.newContext({baseURL,ignoreHTTPSErrors:true,timeout:60000});
function sqlStats(){
 const sql="SELECT coalesce(json_agg(row_to_json(q)),'[]') FROM (SELECT queryid::text,query,calls FROM pg_stat_statements WHERE dbid=(SELECT oid FROM pg_database WHERE datname='phase8qa') AND query NOT ILIKE '%pg_stat_statements%' AND query NOT ILIKE '%pg_stat_activity%')q";
 return JSON.parse(execFileSync('docker',['exec',project+'-db-1','psql','-X','-U','pokercafe','-d','phase8qa','-At','-c',sql],{encoding:'utf8'}));
}
const admin=await makeContext(),staff=await makeContext();
function userId(n){const h=createHash('md5').update('capacity-user-'+n).digest('hex');return h.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/,'$1-$2-$3-$4-$5');}
async function login(context,username){
 const c=await(await context.get('/api/v1/auth/csrf')).json();
 const start=performance.now();
 const r=await context.post('/api/v1/auth/login',{headers:{[c.headerName]:c.token},data:{username,password:process.env.QA_PASSWORD}});
 if(r.status()!==200)throw Error('QA login failed: '+username+' '+r.status());
 return {token:(await r.json()).accessToken,ms:performance.now()-start};
}
const adminToken=(await login(admin,'phase8admin')).token,staffToken=(await login(staff,'prod-cashier')).token;
async function call(path,method='GET',data,key,asStaff=false,allowConflict=false){
 const start=performance.now();let status=0,body,bytes=0;
 try{
  const response=await(asStaff?staff:admin).fetch('/api/v1'+path,{method,data,
   headers:{Authorization:'Bearer '+(asStaff?staffToken:adminToken),...(key?{'Idempotency-Key':key}:{})}});
  status=response.status();const raw=await response.body();bytes=raw.length;
  try{body=JSON.parse(raw);}catch{}
  if(!response.ok()&&!(allowConflict&&status===409))errors.push({path,method,status,code:body?.code});
 }catch(error){errors.push({path,method,status,message:error.message});}
 samples.push({path,method,status,ms:performance.now()-start,bytes,expectedConflict:allowConflict&&status===409});
 return body;
}
function summarize(rows,seconds){
 const ordered=rows.map(x=>x.ms).sort((a,b)=>a-b),q=p=>ordered[Math.min(ordered.length-1,Math.ceil(ordered.length*p)-1)]??0;
 return {requests:rows.length,seconds,p50:q(.5),p95:q(.95),p99:q(.99),throughput:rows.length/seconds,
  errors:rows.filter(r=>!r.status||r.status>=400&&!r.expectedConflict).length,
  expectedConflicts:rows.filter(r=>r.expectedConflict).length,responseBytes:rows.reduce((s,r)=>s+r.bytes,0)};
}
const clock='/tournaments/'+fixture.fixture.sessionId+'/clock';
try{
 const upstreams=await(await admin.get('/__qa/metrics')).json();
 expect(upstreams['http://127.0.0.1:18100']).toBe(0);
 const tables=(await call('/tables?size=100')).items;
 const tableIds=tables.filter(t=>t.label.startsWith('Capacity table')).map(t=>t.id);
 const productId=createHash('md5').update('capacity-product-1').digest('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/,'$1-$2-$3-$4-$5');
 for(const users of [5,10,20,50].filter(n=>n>=resume)){
  const authStart=performance.now();
  const authResults=process.env.QA_SKIP_AUTH==='1'?[]:await Promise.all(Array.from({length:users},async(_,index)=>{
   const client=await makeContext();try{return await login(client,'capacity-player-'+(index+1));}finally{await client.dispose();}
  }));
  const authSeconds=(performance.now()-authStart)/1000;
  const session=await call('/tournaments','POST',{templateId:createHash('md5').update('capacity-template-1').digest('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/,'$1-$2-$3-$4-$5')});
  if(!session?.session?.id)throw Error('Load tournament setup failed');
  const tour='/tournaments/'+session.session.id;
  const first=samples.length,start=performance.now(),deadline=start+30000;
  await Promise.all(Array.from({length:users},async(_,index)=>{
   let cycle=0;
   const playerId=userId(index+1);
   // A complete buy-in/eliminate/re-entry workflow is part of the measured mix.
   const participant=await call(tour+'/participants','POST',{playerId,entryType:'BUY_IN',checkInNow:true},null,false,true);
   if(participant?.id){
    await call(tour+'/participants/'+participant.id+'/eliminate','POST',{reason:'Capacity load'});
    await call(tour+'/participants','POST',{playerId,entryType:'RE_ENTRY',checkInNow:true},null,false,true);
   }
   while(performance.now()<deadline){
    const reads=['/products?size=20','/inventory?size=20','/tables?size=20',clock,'/dashboard','/reports/revenue','/reports/tournaments?size=20'];
    await call(reads[(cycle+index)%reads.length]);
    if(cycle===0){
     await call('/inventory/receipts','POST',{productId,quantity:1,reason:'Capacity load receipt'},randomUUID());
     const order=await call('/orders','POST',{items:[{productId,quantity:1}]});
     if(order?.order?.id){const key=randomUUID();await call('/orders/'+order.order.id+'/checkout','POST',{method:'CASH',amountReceived:25000},key);
      await call('/orders/'+order.order.id+'/checkout','POST',{method:'CASH',amountReceived:25000},key);}
     const seat=await call('/tables/'+tableIds[0]+'/assignments','POST',{playerId,seatNumber:1},null,false,true);
     if(seat?.id){
      const moved=await call('/assignments/'+seat.id+'/transfer','POST',{targetTableId:tableIds[1],seatNumber:1},null,false,true);
      await call('/assignments/'+(moved?.id??seat.id)+'/release','POST');
     }
     const points=await call('/point-requests','POST',{kind:'MANUAL_BONUS',playerId,amount:1,reason:'Capacity approval'},null,true);
     if(points?.request?.id)await call('/point-requests/'+points.request.id+'/approve','POST',{});
    }
    cycle++;
   }
  }));
  const seconds=(performance.now()-start)/1000;
  const authTimes=authResults.map(r=>({ms:r.ms,status:200,bytes:0}));
  runs.push({users,...summarize(samples.slice(first),seconds),authentication:process.env.QA_SKIP_AUTH==='1'?
   {status:'FAILED_PREVIOUS_ATTEMPT',observedStatus:500,reason:'Hikari connection acquisition timeout during 50 concurrent logins; other scenarios resumed separately'}:
   summarize(authTimes,authSeconds)});
  await writeFile(resolve(directory,'load.json'),JSON.stringify({runs,errors,samples},null,2));
  console.log('Load',runs.at(-1));
 }
 for(const intervalSeconds of [4,5,10])for(const devices of [1,3,5,10]){
  const before=sqlStats();
  const first=samples.length,start=performance.now(),seconds=21;
  // Each device polls immediately, then at a fixed interval; missed ticks do not form a burst.
  await Promise.all(Array.from({length:devices},async()=>{
   for(let tick=0;tick*intervalSeconds<seconds;tick++){
    const delay=start+tick*intervalSeconds*1000-performance.now();if(delay>0)await new Promise(r=>setTimeout(r,delay));
    await call(clock);
   }
  }));
  const rows=samples.slice(first);
  await new Promise(r=>setTimeout(r,1200));
  const deltas=sqlStats().map(row=>({...row,calls:row.calls-(before.find(b=>b.queryid===row.queryid)?.calls??0)})).filter(row=>row.calls>0);
  polling.push({intervalSeconds,devices,requestsPerHour:3600/intervalSeconds*devices,...summarize(rows,(performance.now()-start)/1000),sql:deltas});
  await writeFile(resolve(directory,'polling.json'),JSON.stringify(polling,null,2));
 }
 const metrics=await(await admin.get('/__qa/metrics')).json();expect(metrics['http://127.0.0.1:18100']).toBe(0);
 if(errors.length)throw Error(errors.length+' unexpected errors; inspect ignored load.json');
}finally{
 await writeFile(resolve(directory,'load.json'),JSON.stringify({runs,errors,samples},null,2));
 await writeFile(resolve(directory,'polling.json'),JSON.stringify(polling,null,2));
 await admin.dispose();await staff.dispose();
}
