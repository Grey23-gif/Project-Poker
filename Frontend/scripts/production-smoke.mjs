import {chromium,expect,request} from '@playwright/test';
import {writeFile} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import {resolve} from 'node:path';
import {randomUUID} from 'node:crypto';

const project=process.env.COMPOSE_PROJECT_NAME;
if(!/^pj8qa[0-9a-f]{8}$/.test(project ?? ''))throw Error('Requires an isolated production QA stack');
const evidence={checks:[]};
function db(sql) {
  return execFileSync('docker',['compose','-f','docker-compose.production-qa.yml','exec','-T','db',
    'psql','-X','-U','pokercafe','-d','phase8qa','-At','-v','ON_ERROR_STOP=1','-c',sql],
    {cwd:resolve('../Backend'),encoding:'utf8'}).trim();
}
const client=await request.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true});
const browser=await chromium.launch({channel:'chrome'});
try {
  await expect.poll(async()=>{try{return (await client.get('/login')).status();}catch{return 0;}},{timeout:15000}).toBe(200);
  for(const port of [18099,18100]){
    expect((await client.get('http://127.0.0.1:'+port+'/api/v1/auth/csrf')).status()).toBe(403);
    expect((await client.get('http://127.0.0.1:'+port+'/actuator/health')).status()).toBe(200);
  }
  evidence.checks.push('Both origins reject unsigned API requests; health available');
  expect((await client.post('/api/v1/auth/login',{data:{username:'phase8admin',password:process.env.QA_PASSWORD}})).status()).toBe(403);
  const csrf=await (await client.get('/api/v1/auth/csrf')).json();
  const login=await client.post('/api/v1/auth/login',{headers:{[csrf.headerName]:csrf.token},
    data:{username:'phase8admin',password:process.env.QA_PASSWORD}});
  expect(login.status()).toBe(200);
  const token=(await login.json()).accessToken;
  const headers={Authorization:'Bearer '+token};
  const cookies=(await client.storageState()).cookies;
  expect(cookies.some(c=>c.name==='__Host-poker-refresh' && c.secure && c.httpOnly && c.sameSite==='Lax')).toBe(true);
  evidence.checks.push('HTTPS CSRF and Secure HttpOnly SameSite cookies');
  async function call(path,method='GET',data,key) {
    return client.fetch('/api/v1'+path,{method,headers:{...headers,...(key?{'Idempotency-Key':key}:{})},data});
  }
  async function success(path,method='GET',data,key) {
    const response=await call(path,method,data,key);
    if(!response.ok())throw Error(path+' '+response.status()+' '+await response.text());
    return response.status()===204?null:response.json();
  }
  for(const path of ['/v3/api-docs','/swagger-ui/index.html','/actuator/env']){
    expect((await client.get(path)).status()).toBe(200); // SPA fallback on the public static host
    expect((await client.get('http://127.0.0.1:18099'+path)).status()).toBe(403);
  }
  const user=await success('/users','POST',{username:'prod-player',password:randomUUID(),role:'PLAYER',
    fullName:'QA Player',email:'player@example.test',phone:''});
  const table=await success('/tables','POST',{label:'QA Production Table',capacity:2});
  const fixture=await success('/products','POST',{code:'PROD-QA',name:'QA drink',category:'COFFEE',price:25000,trackInventory:true});
  const receiptKey=randomUUID();
  const receipt={productId:fixture.id,quantity:10,reason:'QA receipt'};
  await success('/inventory/receipts','POST',receipt,receiptKey);
  await success('/inventory/receipts','POST',receipt,receiptKey);
  const shiftTemplates=await success('/shift-templates');
  await success('/shifts/open','POST',{templateId:shiftTemplates[0].id,openingCash:500000});
  const order=(await success('/orders','POST',{items:[{productId:fixture.id,quantity:2}]})).order;
  const paymentKey=randomUUID();
  const checkout={method:'CASH',amountReceived:100000};
  const paid=await success('/orders/'+order.id+'/checkout','POST',checkout,paymentKey);
  await success('/orders/'+order.id+'/checkout','POST',checkout,paymentKey);
  expect(paid.order.total).toBe(50000);
  expect(db("SELECT stock FROM products WHERE id='"+fixture.id+"'")).toBe('8');
  expect(db("SELECT count(*) FROM payments WHERE order_id='"+order.id+"'")).toBe('1');
  evidence.checks.push('Inventory and checkout replays cross both instances with one ledger effect');
  const contenders=await Promise.all([call('/tables/'+table.id+'/assignments','POST',{playerId:user.id,seatNumber:1}),
    call('/tables/'+table.id+'/assignments','POST',{playerId:user.id,seatNumber:1})]);
  expect(contenders.map(r=>r.status()).sort()).toEqual([201,409]);
  evidence.checks.push('Two-instance seat assignment conflict');
  await success('/users','POST',{username:'prod-cashier',password:process.env.QA_PASSWORD,role:'CASHIER',
    fullName:'QA Staff',email:'staff@example.test',phone:''});
  const staff=await request.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true});
  try {
    const c=await (await staff.get('/api/v1/auth/csrf')).json();
    const signedIn=await staff.post('/api/v1/auth/login',{headers:{[c.headerName]:c.token},data:{username:'prod-cashier',password:process.env.QA_PASSWORD}});
    const staffToken=(await signedIn.json()).accessToken;
    const made=await staff.post('/api/v1/point-requests',{headers:{Authorization:'Bearer '+staffToken},
      data:{kind:'MANUAL_BONUS',playerId:user.id,amount:12.34,reason:'QA concurrency'}});
    expect(made.status()).toBe(201);
    const point=(await made.json()).request;
    const approval=await Promise.all([call('/point-requests/'+point.id+'/approve','POST',{}),call('/point-requests/'+point.id+'/approve','POST',{})]);
    expect(approval.some(r=>r.ok())).toBe(true);
    expect(db("SELECT balance FROM player_profiles WHERE user_id='"+user.id+"'")).toBe('12.34');
    expect(db("SELECT count(*) FROM point_transactions t JOIN point_request_items i ON i.id=t.request_item_id WHERE i.request_id='"+point.id+"'")).toBe('1');
    evidence.checks.push('Point approval concurrency commits one transaction');
  } finally {await staff.dispose();}
  const csv=await call('/reports/revenue/export');
  expect(csv.status()).toBe(200);
  expect([...new Uint8Array(await csv.body())].slice(0,3)).toEqual([239,187,191]);
  expect(csv.headers()['content-disposition']).toContain('attachment');
  evidence.checks.push('CSV BOM and Content-Disposition through proxy');
  const limited=await request.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true});
  try {
    const challenge=await(await limited.get('/api/v1/auth/csrf')).json();
    for(let attempt=1;attempt<=11;attempt++){
      const result=await limited.post('/api/v1/auth/login',{headers:{[challenge.headerName]:challenge.token},
        data:{username:'qa-limit-'+project,password:'invalid-password-for-qa'}});
      expect(result.status()).toBe(attempt<=10?401:429);
    }
    evidence.checks.push('PostgreSQL login throttle is shared across both origins');
  } finally {await limited.dispose();}
  const template=await success('/tournament-templates','POST',{code:'PROD-QA',name:'QA Clock',configuration:{
    buyInPoints:100,maxPlayers:27,structure:{startingChips:10000,rebuyLimit:2,lateRegistrationLevel:2,buyInCloseBreakId:'br',
      stages:[{id:'l1',stageType:'LEVEL',level:1,durationMinutes:60,smallBlind:50,bigBlind:100,ante:0},
        {id:'br',stageType:'BREAK',durationMinutes:5,smallBlind:0,bigBlind:0,ante:0},
        {id:'l2',stageType:'LEVEL',level:2,durationMinutes:60,smallBlind:100,bigBlind:200,ante:25}]},
    prizeConfiguration:{guaranteedPoints:300,entriesThreshold:5,additionalPointsPerEntry:10,
      positions:[{place:1,percentage:60},{place:2,percentage:30},{place:3,percentage:10}]}}});
  const tour=await success('/tournaments','POST',{templateId:template.id});
  await success('/tournaments/'+tour.session.id+'/participants','POST',{playerId:user.id,entryType:'BUY_IN',checkInNow:true});
  const clock=await success('/tournaments/'+tour.session.id+'/clock');
  const started=await success('/tournaments/'+tour.session.id+'/clock/start','POST',{version:clock.version});
  execFileSync('docker',['compose','-f','docker-compose.production-qa.yml','restart','app'],{cwd:resolve('../Backend'),stdio:'pipe'});
  await expect.poll(async()=>{
    try{return (await client.get('http://127.0.0.1:18099/actuator/health')).status();}catch{return 0;}
  },{timeout:120000}).toBe(200);
  const after=await success('/tournaments/'+tour.session.id+'/clock');
  expect(after.clockStatus).toBe('RUNNING');
  expect(after.version).toBe(started.version);
  expect(after.remainingSeconds).toBeLessThan(started.remainingSeconds);
  evidence.checks.push('Clock persists and catches up after one instance restarts');
  evidence.fixture={userId:user.id,productId:fixture.id,tableId:table.id,sessionId:tour.session.id};
  const context=await browser.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true});
  try {
    const page=await context.newPage();
    await page.goto('/login');
    await page.getByLabel('Tên đăng nhập').fill('phase8admin');
    await page.locator('input[type=password]').fill(process.env.QA_PASSWORD);
    await page.locator('button[type=submit]').click();
    await expect(page).toHaveURL('https://localhost:15200/');
    for(const path of ['/accounts','/pos','/tours','/reports','/profile']){
      await page.goto(path);
      await expect(page.locator('#main-content')).toBeVisible();
      await page.reload();
      await expect(page.locator('#main-content')).toBeVisible();
    }
    evidence.checks.push('Production build login, deep links and refresh');
  } finally {await context.close();}
  evidence.upstreams=await (await client.get('/__qa/metrics')).json();
  expect(Object.values(evidence.upstreams).every(n=>n>0)).toBe(true);
  evidence.tables=db("SELECT count(*) FROM pg_tables WHERE schemaname='public' AND tablename<>'flyway_schema_history'");
  evidence.migrations=db("SELECT count(*) FROM flyway_schema_history WHERE success");
  console.log(evidence);
}finally{
  await writeFile(resolve(process.env.QA_OUTPUT_DIR,'production-smoke.json'),JSON.stringify(evidence,null,2));
  await browser.close();await client.dispose();
}
