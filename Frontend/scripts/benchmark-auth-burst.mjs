import {request} from '@playwright/test';
import {writeFile} from 'node:fs/promises';
import {resolve} from 'node:path';
if(!/^pj8qa[0-9a-f]{8}$/.test(process.env.COMPOSE_PROJECT_NAME??''))throw Error('Isolated QA required');
const start=performance.now();
const rows=await Promise.all(Array.from({length:50},async(_,i)=>{
 const client=await request.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true,timeout:60000});
 let sent;
 try {
  const challenge=await(await client.get('/api/v1/auth/csrf')).json();
  sent=performance.now();
  const response=await client.post('/api/v1/auth/login',{headers:{[challenge.headerName]:challenge.token},
   data:{username:'capacity-player-'+(i+1),password:process.env.QA_PASSWORD}});
  // Do not persist token bodies or cookies in load evidence.
  await response.body();
  return {status:response.status(),ms:performance.now()-sent};
 }catch{return {status:0,ms:performance.now()-(sent??start)};}
 finally{await client.dispose();}
}));
const durations=rows.map(r=>r.ms).sort((a,b)=>a-b),seconds=(performance.now()-start)/1000;
const result={users:50,requests:rows.length,seconds,p50:durations[24],p95:durations[47],p99:durations[49],
 throughput:rows.length/seconds,errors:rows.filter(r=>r.status!==200).length,
 errorRate:rows.filter(r=>r.status!==200).length/rows.length,
 statuses:Object.fromEntries([...new Set(rows.map(r=>r.status))].map(s=>[s,rows.filter(r=>r.status===s).length])),rows};
await writeFile(resolve(process.env.QA_OUTPUT_DIR,'authentication-50.json'),JSON.stringify(result,null,2));
console.log({...result,rows:undefined});
if(result.errors)process.exitCode=1;
