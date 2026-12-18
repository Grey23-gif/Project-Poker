import {request} from '@playwright/test';
import {readFile,writeFile} from 'node:fs/promises';
import {randomUUID} from 'node:crypto';
import {execFileSync} from 'node:child_process';
const out='../Backend/.local/vps-qa';
const env=Object.fromEntries((await readFile(out+'/qa.env','utf8')).split(/\r?\n/).filter(Boolean).map(l=>{const i=l.indexOf('=');return[l.slice(0,i),l.slice(i+1)];}));
if(env.COMPOSE_PROJECT_NAME!=='pj-vps-qa')throw Error('QA only');
const ctx=await request.newContext({baseURL:'https://localhost:15443',ignoreHTTPSErrors:true,timeout:60000});
const evidence={runs:[],resources:[],errors:[]};let token,staffToken,record=false,rows=[];
const uid=()=>randomUUID().slice(0,8);
async function login(username,password){const c=await(await ctx.get('/api/v1/auth/csrf')).json();const r=await ctx.post('/api/v1/auth/login',{headers:{[c.headerName]:c.token},data:{username,password}});if(!r.ok())throw Error('Login '+r.status());return(await r.json()).accessToken;}
async function api(path,method='GET',data,key,staff=false){
 const start=performance.now();const r=await ctx.fetch('/api/v1'+path,{method,data,headers:{Authorization:'Bearer '+(staff?staffToken:token),...(key?{'Idempotency-Key':key}:{})}});
 const raw=await r.text();let b;try{b=JSON.parse(raw);}catch{}
 if(record)rows.push({path,status:r.status(),ms:performance.now()-start});
 if(!r.ok()){evidence.errors.push({path,status:r.status(),code:b?.code});throw Error(path+' '+r.status());}return b;
}
async function save(){await writeFile(out+'/mixed-load.json',JSON.stringify(evidence,null,2));}
try{
 token=await login(env.BOOTSTRAP_USERNAME,env.BOOTSTRAP_PASSWORD);
 const staffName='loadstaff-'+uid(),password=randomUUID();
 await api('/users','POST',{username:staffName,password,role:'CASHIER',fullName:'QA load staff',email:uid()+'@example.test',phone:''});
 staffToken=await login(staffName,password);
 const players=[];for(let i=0;i<50;i++)players.push((await api('/users','POST',{username:'loadplayer-'+uid(),password:randomUUID(),role:'PLAYER',fullName:'QA load player',email:uid()+'@example.test',phone:''})).id);
 const tables=[];for(let i=0;i<6;i++)tables.push((await api('/tables','POST',{label:'QA load '+uid(),capacity:10})).id);
 const product=await api('/products','POST',{code:'LOAD-'+uid(),name:'Load drink',category:'COFFEE',price:25000,trackInventory:true});
 await api('/inventory/receipts','POST',{productId:product.id,quantity:10000,reason:'QA benchmark'},randomUUID());
 const template=await api('/tournament-templates','POST',{code:'LOAD-'+uid(),name:'QA load clock',configuration:{buyInPoints:100,maxPlayers:100,structure:{startingChips:10000,rebuyLimit:2,lateRegistrationLevel:2,buyInCloseBreakId:'br',stages:[{id:'l1',stageType:'LEVEL',level:1,durationMinutes:60,smallBlind:50,bigBlind:100,ante:0},{id:'br',stageType:'BREAK',durationMinutes:5,smallBlind:0,bigBlind:0,ante:0},{id:'l2',stageType:'LEVEL',level:2,durationMinutes:60,smallBlind:100,bigBlind:200,ante:25}]},prizeConfiguration:{guaranteedPoints:300,entriesThreshold:5,additionalPointsPerEntry:10,positions:[{place:1,percentage:100}]}}});
 for(const users of [5,10,20,50]){
  const session=await api('/tournaments','POST',{templateId:template.id}),tour='/tournaments/'+session.session.id;
  const clock=await api(tour+'/clock');await api(tour+'/clock/start','POST',{version:clock.version});
  rows=[];record=true;const start=Date.now(),deadline=start+60000;let stop=false;
  const sampler=(async()=>{while(!stop){
   const stats=execFileSync('docker',['stats','--no-stream','--format','{{json .}}','pj-vps-qa-app-1','pj-vps-qa-db-1','pj-vps-qa-web-1'],{encoding:'utf8'}).trim().split('\n').map(JSON.parse);
   const connections=execFileSync('docker',['exec','pj-vps-qa-db-1','psql','-X','-U','pokercafe','-d','pokercafe','-At','-c',"SELECT count(*) FROM pg_stat_activity WHERE datname='pokercafe'"],{encoding:'utf8'}).trim();
   evidence.resources.push({users,time:new Date().toISOString(),stats,connections:Number(connections)});await new Promise(r=>setTimeout(r,1000));
  }})();
  await Promise.all(Array.from({length:users},async(_,i)=>{
   const poll=(async()=>{while(Date.now()<deadline){await api(tour+'/clock');await new Promise(r=>setTimeout(r,4000));}})();
   try{
    const p=await api(tour+'/participants','POST',{playerId:players[i],entryType:'BUY_IN',checkInNow:true});
    await api(tour+'/participants/'+p.id+'/eliminate','POST',{reason:'QA rebuy'});
    await api(tour+'/participants','POST',{playerId:players[i],entryType:'RE_ENTRY',checkInNow:true});
    const seat=await api('/tables/'+tables[Math.floor(i/10)]+'/assignments','POST',{playerId:players[i],seatNumber:i%10+1});
    const moved=i<10?await api('/assignments/'+seat.id+'/transfer','POST',{targetTableId:tables[5],seatNumber:i+1}):null;
    await api('/assignments/'+(moved?.id??seat.id)+'/release','POST');
    const order=await api('/orders','POST',{items:[{productId:product.id,quantity:1}]}),key=randomUUID();
    for(let n=0;n<2;n++)await api('/orders/'+order.order.id+'/checkout','POST',{method:'CASH',amountReceived:25000},key);
    const point=await api('/point-requests','POST',{kind:'MANUAL_BONUS',playerId:players[i],amount:1,reason:'QA load'},null,true);
    await api('/point-requests/'+point.request.id+'/approve','POST',{});
    while(Date.now()<deadline){await api(i%2?'/reports/revenue':'/dashboard');await new Promise(r=>setTimeout(r,1000));}
   }finally{await poll;}
  }));
  stop=true;await sampler;record=false;
  const times=rows.map(r=>r.ms).sort((a,b)=>a-b),q=p=>times[Math.ceil(times.length*p)-1];
  evidence.runs.push({users,seconds:(Date.now()-start)/1000,requests:rows.length,p50:q(.5),p95:q(.95),p99:q(.99),errors:rows.filter(r=>r.status>=400).length,samples:rows});await save();
 }
}finally{await save();await ctx.dispose();}
