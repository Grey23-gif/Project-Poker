import {request,expect} from '@playwright/test';
import {randomUUID} from 'node:crypto';
import {writeFile} from 'node:fs/promises';
import {resolve} from 'node:path';
const client=await request.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true});
try {
 const challenge=await(await client.get('/api/v1/auth/csrf')).json();
 const username='qa-limit-'+randomUUID().slice(0,8),statuses=[];
 for(let attempt=1;attempt<=11;attempt++){
  const result=await client.post('/api/v1/auth/login',{headers:{[challenge.headerName]:challenge.token},
   data:{username,password:'invalid-password-for-qa'}});
  statuses.push(result.status());expect(result.status()).toBe(attempt<=10?401:429);
 }
 const upstreams=await(await client.get('/__qa/metrics')).json();
 expect(Object.values(upstreams).every(n=>n>0)).toBe(true);
 await writeFile(resolve(process.env.QA_OUTPUT_DIR,'proxy-rate-limit.json'),JSON.stringify({statuses,upstreams},null,2));
 console.log('Shared PostgreSQL rate limit: 10 x 401, then 429, both origins used');
}finally{await client.dispose();}
