import { expect,test,type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { resolve } from 'node:path';

function compose(...args:string[]) {
  if (!/^pj7qa[a-f0-9]+$/.test(process.env.COMPOSE_PROJECT_NAME || '')) throw new Error('Requires isolated QA Compose');
  return execFileSync('docker',['compose',...args],{cwd:resolve('../Backend'),encoding:'utf8',timeout:60000}).trim();
}
function db(sql:string) {
  return compose('exec','-T','db','psql','-U','pokercafe','-d','pokercafe','-At','-v','ON_ERROR_STOP=1','-c',sql);
}
async function login(page:Page,username=process.env.QA_USERNAME!,password=process.env.QA_PASSWORD!) {
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập').fill(username);
  await page.locator('input[type=password]').fill(password);
  await page.locator('button[type=submit]').click();
  await expect(page).not.toHaveURL(/login$/);
}
async function call(page:Page,path:string,method='GET',body?:object) {
  return page.evaluate(async input=>{
    const modulePath='/src/api/client.ts';
    const {api}=await import(modulePath);
    try {return {status:200,data:await api(input.path,{method:input.method,body:JSON.stringify(input.body)})};}
    catch(error) {return {status:(error as {status:number}).status};}
  },{path,method,body});
}
async function success(page:Page,path:string,method='GET',body?:object) {
  const result=await call(page,path,method,body);
  expect(result.status).toBe(200);
  return result.data;
}
async function user(page:Page,username:string,role:string) {
  const password=crypto.randomUUID();
  const result=await success(page,'/users','POST',{username,role,password,email:username+'@example.test',phone:'',fullName:username});
  return {id:result.id as string,password,username};
}
const button=(page:Page,name:string)=>page.getByRole('button',{name,exact:true});
const view=(id:string)=>'/tours/clock/'+id+'?view=clock';
const contextOptions={baseURL:'http://127.0.0.1:15173'};

test('ellipse drag and drop and mistaken registration cancellation persist on the server',async({page,browser})=>{
  await login(page);
  const person=await user(page,'drag-member','PLAYER');
  const template=await success(page,'/tournament-templates','POST',{
    code:'DRAG-UAT',name:'Drag UAT',configuration:{buyInPoints:100,maxPlayers:20,
      structure:{startingChips:10000,rebuyLimit:1,lateRegistrationLevel:2,buyInCloseBreakId:'b',
        stages:[{id:'l',stageType:'LEVEL',level:1,durationMinutes:20,smallBlind:50,bigBlind:100,ante:0},
          {id:'b',stageType:'BREAK',durationMinutes:5,smallBlind:0,bigBlind:0,ante:0},
          {id:'l2',stageType:'LEVEL',level:2,durationMinutes:20,smallBlind:100,bigBlind:200,ante:0}]},
      prizeConfiguration:{guaranteedPoints:100,entriesThreshold:5,additionalPointsPerEntry:10,positions:[{place:1,percentage:100}]}}});
  const session=(await success(page,'/tournaments','POST',{templateId:template.id})).session;
  const base='/tournaments/'+session.id;
  const original=await success(page,base+'/participants','POST',{playerId:person.id,entryType:'BUY_IN',checkInNow:true});
  const playerContext=await browser.newContext(contextOptions);
  try {
    const portal=await playerContext.newPage();await login(portal,person.username,person.password);
    expect((await call(portal,base+'/participants/'+original.id,'DELETE',{reason:'Unauthorized'})).status).toBe(403);
  } finally {await playerContext.close();}
  const a=await success(page,'/tables','POST',{label:'Drag A',capacity:4});
  const b=await success(page,'/tables','POST',{label:'Drag B',capacity:6});
  await page.goto('/tours/clock/'+session.id);
  const unseated=page.locator('[data-unseated]');
  async function drag(source:ReturnType<Page['locator']>,target:ReturnType<Page['locator']>) {
    await source.scrollIntoViewIfNeeded();
    const from=await source.boundingBox();
    await page.mouse.move(from!.x+from!.width/2,from!.y+from!.height/2);
    await page.mouse.down();
    await page.mouse.move(from!.x+from!.width/2+12,from!.y+from!.height/2+12);
    await target.scrollIntoViewIfNeeded();
    const to=await target.boundingBox();
    await page.mouse.move(to!.x+to!.width/2,to!.y+to!.height/2,{steps:15});
    await page.mouse.up();
  }
  await drag(unseated.getByRole('button',{name:new RegExp(person.username)}),page.locator('[data-seat-table="'+a.id+'"][data-seat-number="1"]'));
  const row=page.getByRole('row').filter({hasText:person.username});
  await expect(row).toContainText('Drag A');
  await drag(page.getByLabel('Sơ đồ Drag A').getByRole('button',{name:'Ghế 1 · '+person.username,exact:true}),
    page.locator('[data-seat-table="'+a.id+'"][data-seat-number="2"]'));
  await expect(row.getByRole('cell').nth(3)).toHaveText('2');
  await drag(page.getByLabel('Sơ đồ Drag A').getByRole('button',{name:'Ghế 2 · '+person.username,exact:true}),
    page.locator('[data-seat-table="'+b.id+'"][data-seat-number="1"]'));
  await expect(row).toContainText('Drag B');
  await drag(page.getByLabel('Sơ đồ Drag B').getByRole('button',{name:'Ghế 1 · '+person.username,exact:true}),unseated);
  await expect(row).toContainText('Chưa xếp bàn');
  await expect(row.getByRole('cell').nth(4)).toHaveText('1');
  await page.reload();
  await expect(unseated).toContainText(person.username);
  await page.setViewportSize({width:1920,height:1800});
  const touch=await page.context().newCDPSession(page);
  await touch.send('Emulation.setTouchEmulationEnabled',{enabled:true,maxTouchPoints:1});
  async function touchDrag(source:ReturnType<Page['locator']>,target:ReturnType<Page['locator']>) {
    await source.scrollIntoViewIfNeeded();
    const from=await source.boundingBox();
    await touch.send('Input.dispatchTouchEvent',{type:'touchStart',touchPoints:[{x:from!.x+30,y:from!.y+20}]});
    await target.scrollIntoViewIfNeeded();
    const to=await target.boundingBox();
    for(let step=1;step<=10;step++) {
      await touch.send('Input.dispatchTouchEvent',{type:'touchMove',touchPoints:[{
        x:from!.x+30+(to!.x+to!.width/2-from!.x-30)*step/10,
        y:from!.y+20+(to!.y+to!.height/2-from!.y-20)*step/10}]});
    }
    await touch.send('Input.dispatchTouchEvent',{type:'touchEnd',touchPoints:[]});
  }
  await touchDrag(unseated.getByRole('button',{name:new RegExp(person.username)}),
    page.locator('[data-seat-table="'+a.id+'"][data-seat-number="1"]'));
  await expect(row).toContainText('Drag A');
  await touchDrag(page.getByLabel('Sơ đồ Drag A').getByRole('button',{name:'Ghế 1 · '+person.username,exact:true}),unseated);
  await expect(row).toContainText('Chưa xếp bàn');
  await touch.send('Emulation.setTouchEmulationEnabled',{enabled:false});
  await touch.detach();
  await row.getByRole('button',{name:'Xóa đăng ký nhầm '+person.username}).click();
  await page.getByLabel('Lý do xóa đăng ký').fill('Đăng ký nhầm hội viên');
  await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
  await expect(row).toHaveCount(0);
  const result=await success(page,base);
  expect(result.session).toMatchObject({entries:0,uniquePlayers:0,remaining:0,issuedChips:0});
  expect(db("SELECT count(*) FROM tournament_participants WHERE session_id='"+session.id+"' AND cancelled_at IS NOT NULL")).toBe('1');
  await success(page,base+'/cancel','POST',{reason:'QA complete'});
});

test('table seats, atomic registration, transfer, elimination and rebuy remain consistent',async({page,browser})=>{
  await login(page);
  const first=await user(page,'seat-one','PLAYER');
  const second=await user(page,'seat-two','PLAYER');
  const template=await success(page,'/tournament-templates','POST',{
    code:'SEAT-UAT',name:'Seat UAT',configuration:{buyInPoints:100,maxPlayers:20,
      structure:{startingChips:10000,rebuyLimit:1,lateRegistrationLevel:2,buyInCloseBreakId:'b',
        stages:[{id:'l',stageType:'LEVEL',level:1,durationMinutes:20,smallBlind:50,bigBlind:100,ante:0},
          {id:'b',stageType:'BREAK',durationMinutes:5,smallBlind:0,bigBlind:0,ante:0},
          {id:'l2',stageType:'LEVEL',level:2,durationMinutes:20,smallBlind:100,bigBlind:200,ante:0}]},
      prizeConfiguration:{guaranteedPoints:100,entriesThreshold:5,additionalPointsPerEntry:10,positions:[{place:1,percentage:100}]}}});
  const tour=(await success(page,'/tournaments','POST',{templateId:template.id})).session;
  const table=await success(page,'/tables','POST',{label:'Seat test',capacity:1});
  const target=await success(page,'/tables','POST',{label:'Transfer target',capacity:2});
  await success(page,'/tables/'+table.id,'PATCH',{active:false});
  await page.goto('/tours/clock/'+tour.id);
  const card=page.locator('section').filter({has:page.getByRole('button',{name:'Seat test · Chưa mở',exact:true})}).last();
  await card.getByRole('button',{name:'Mở bàn',exact:true}).click();
  await expect(page.getByRole('button',{name:'Seat test · Đang hoạt động',exact:true})).toBeVisible();
  const device=await browser.newContext(contextOptions);
  try {
    const other=await device.newPage();await login(other);
    const body=(playerId:string)=>({playerId,entryType:'BUY_IN',tableId:table.id,seatNumber:1,checkInNow:true});
    const results=await Promise.all([call(page,'/tournaments/'+tour.id+'/participants','POST',body(first.id)),
      call(other,'/tournaments/'+tour.id+'/participants','POST',body(second.id))]);
    expect(results.map(r=>r.status).sort()).toEqual([200,409]);
    let detail=await success(page,'/tournaments/'+tour.id);
    expect(detail.participants).toHaveLength(1);
    const participant=detail.participants[0];
    await page.reload();
    const row=page.getByRole('row').filter({hasText:participant.fullName});
    await expect(row.getByRole('cell').nth(4)).toHaveText('1');
    expect((await call(page,'/tables/'+table.id,'PATCH',{active:false})).status).toBe(409);
    await page.getByRole('button',{name:'Seat test · Đang hoạt động',exact:true}).click();
    await page.getByRole('button',{name:'Chuyển bàn / ghế',exact:true}).click();
    await page.getByLabel('Bàn đang hoạt động').selectOption(target.id);
    await page.getByLabel('Ghế trống').selectOption('2');
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await expect(row).toContainText('Transfer target');
    const clock=await success(page,'/tournaments/'+tour.id+'/clock');
    await success(page,'/tournaments/'+tour.id+'/clock/start','POST',{version:clock.version});
    await page.reload();
    await row.getByRole('button',{name:'Loại',exact:true}).click();
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await expect(row).toContainText('Đã loại');
    expect(await success(page,'/tables/'+target.id+'/assignments')).toHaveLength(0);
    await row.getByRole('button',{name:'Re-buy',exact:true}).click();
    await page.getByLabel('Bàn đang hoạt động').selectOption(target.id);
    await page.getByLabel('Ghế trống').selectOption('1');
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await expect(row.getByRole('cell').nth(4)).toHaveText('2');
    await row.getByRole('button',{name:'Loại',exact:true}).click();
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await expect(row.getByRole('button',{name:'Re-buy',exact:true})).toHaveCount(0);
    expect((await call(page,'/tournaments/'+tour.id+'/participants','POST',
      {...body(participant.playerId),entryType:'RE_ENTRY'})).status).toBe(409);
    await success(page,'/tournaments/'+tour.id+'/close-buy-in','POST',{});
    expect((await call(page,'/tournaments/'+tour.id+'/participants','POST',body(second.id))).status).toBe(409);
    await success(page,'/tournaments/'+tour.id+'/cancel','POST',{reason:'QA complete'});
  } finally {await device.close();}
});

async function seatForm(page:Page) {
  const tables=(await success(page,'/tables')).items;
  const table=tables.find((t:{label:string})=>t.label==='UAT seats') ??
    await success(page,'/tables','POST',{label:'UAT seats',capacity:9});
  await page.getByLabel('Bàn đang hoạt động').selectOption(table.id);
  await page.getByLabel('Ghế trống').selectOption({label:'Ghế 1'});
  await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
  await expect(page.getByRole('dialog')).toBeHidden();
}
async function registerMember(page:Page, member:{username:string;id:string}) {
  await button(page,'+ Thêm người chơi').last().click();
  await page.getByLabel('Tìm hội viên').fill(member.username);
  await page.getByLabel('Chọn hội viên').selectOption(member.id);
  await seatForm(page);
}

test('template snapshot, participant lifecycle, synchronized clock and rewards survive restart',async({page,browser},info)=>{
  test.setTimeout(180000);
  await login(page);
  const member=await user(page,'qa-clock-player','PLAYER');
  const second=await user(page,'qa-clock-staff','CASHIER');
  const device=await browser.newContext(contextOptions);
  const memberDevice=await browser.newContext(contextOptions);
  try {
    await page.goto('/tours');
    await button(page,'Tạo mẫu giải').click();
    await page.getByLabel('Tên giải đấu *').fill('Clock QA');
    await page.getByLabel('Giới hạn Re-entry').fill('1');
    await page.getByRole('dialog').getByRole('button',{name:'Tạo mẫu giải',exact:true}).click();
    const templateCard=page.locator('article').filter({has:page.getByRole('heading',{name:'Clock QA',exact:true})});
    await expect(templateCard).toBeVisible();
    const templates=await success(page,'/tournament-templates?q=Clock%20QA');
    const template=templates.items[0].id as string;
    await templateCard.getByRole('button',{name:'Sao chép mẫu'}).click();
    await expect.poll(async()=> (await success(page,'/tournament-templates?q=Clock%20QA')).items.length).toBe(2);
    await templateCard.getByRole('button',{name:'Tạo phiên mới'}).click();
    await expect(page).toHaveURL(/tours\/clock\/[a-f0-9-]+$/);
    const id=page.url().split('/').at(-1)!;
    const base='/tournaments/'+id;
    await page.goto('/tours');
    await templateCard.getByRole('button',{name:'Xem mẫu',exact:true}).click();
    await expect(page.getByRole('dialog')).toContainText('Break');
    await page.getByRole('button',{name:'Đóng hộp thoại'}).click();
    await page.getByRole('button',{name:'Chỉnh sửa mẫu Clock QA',exact:true}).click();
    await page.getByLabel('Starting Stack *').fill('25000');
    await button(page,'Lưu Thay Đổi').click();
    await expect(page.getByRole('dialog')).toBeHidden();
    const revised=(await success(page,'/tournament-templates/'+template)).configuration;
    expect(revised.structure.startingChips).toBe(25000);
    expect((await success(page,base)).templateSnapshot.structure.startingChips).toBe(20000);
    expect(db("SELECT template_snapshot #>> '{structure,startingChips}' FROM tournament_sessions WHERE id='"+id+"'")).toBe('20000');
    expect((await call(page,'/tournament-templates/'+template,'DELETE')).status).toBe(409);
    expect((await call(page,'/tournament-templates/'+template,'PATCH',{configuration:{...revised,structure:{...revised.structure,startingChips:0}}})).status).toBe(400);

    await page.goto('/tours/clock/'+id);
    await registerMember(page,member);
    const participant=page.getByRole('row').filter({hasText:member.username});
    await expect(participant).toContainText('Đang chơi');
    expect((await success(page,base)).session.totalStack).toBe(20000);

    await page.goto(view(id));
    const screen=page.locator('.tournament-clock');
    await button(page,'Bắt đầu giải').click();
    await expect(button(page,'Tạm dừng')).toBeVisible();
    const peer=await device.newPage();await login(peer,second.username,second.password);await peer.goto(view(id));
    const peerScreen=peer.locator('.tournament-clock');
    await expect(button(peer,'Tạm dừng')).toBeVisible();
    const seconds=(tab:Page)=>tab.locator('.tournament-clock').getAttribute('data-clock-seconds').then(Number);
    const drift=Math.abs((await seconds(page))-(await seconds(peer)));
    console.log('Clock display difference',drift,'seconds');
    expect(drift).toBeLessThanOrEqual(3);
    await page.clock.setSystemTime(new Date('2040-01-01T00:00:00Z'));
    expect(Math.abs((await seconds(page))-(await seconds(peer)))).toBeLessThanOrEqual(3);
    await page.clock.setSystemTime(new Date());
    await page.screenshot({path:info.outputPath('clock-7d.png')});
    await button(page,'Tạm dừng').click();
    await expect(button(peer,'Tiếp tục')).toBeVisible({timeout:10000});
    await button(peer,'Tiếp tục').click();
    await expect(button(page,'Tạm dừng')).toBeVisible({timeout:10000});
    const current=await success(page,base+'/clock');
    await expect(peerScreen).toHaveAttribute('data-clock-version',String(current.version),{timeout:10000});
    let release=()=>{};
    let captured=()=>{};
    const waiting=new Promise<void>(resolve=>{captured=resolve;});
    const gate=new Promise<void>(resolve=>{release=resolve;});
    await peer.route('**/clock/next-level',async route=>{
      expect(route.request().postDataJSON().version).toBe(current.version);
      captured();
      await gate;
      await route.continue();
    },{times:1});
    const staleResponse=peer.waitForResponse(response=>response.url().endsWith('/clock/next-level'));
    await button(peer,'Tiếp theo').click();
    try {
      await waiting;
      expect((await call(page,base+'/clock/next-level','POST',{version:current.version})).status).toBe(200);
    } finally {release();}
    expect((await staleResponse).status()).toBe(409);
    await expect(peer.getByRole('status').filter({hasText:'Thiết bị khác đã thay đổi đồng hồ'})).toBeVisible();
    const afterRace=await success(page,base+'/clock');
    expect(afterRace.stageIndex).toBe(current.stageIndex+1);
    await expect(peerScreen).toHaveAttribute('data-clock-stage',String(afterRace.stageIndex),{timeout:10000});
    await button(page,'Level trước').click();
    await expect(screen).toHaveAttribute('data-clock-stage',String(current.stageIndex));
    await button(page,'Tiếp theo').click();
    await expect(screen).toHaveAttribute('data-clock-stage',String(afterRace.stageIndex));
    await button(page,'Level trước').click();
    await expect(screen).toHaveAttribute('data-clock-stage',String(current.stageIndex));
    await button(page,'Đặt lại').click();
    await button(page,'Đặt lại thời gian').click();
    await expect(screen).toHaveAttribute('data-clock-version',String(afterRace.version+4));

    const before=await success(page,base+'/clock');
    await page.context().setOffline(true);
    await expect(page.getByRole('status').filter({hasText:'Mất kết nối'})).toBeVisible({timeout:10000});
    expect(await button(page,'Tạm dừng').count()).toBe(0);
    compose('restart','app');
    await expect.poll(async ()=>{
      try {return (await fetch(process.env.API_PROXY_TARGET+'/actuator/health')).ok;} catch {return false;}
    },{timeout:60000}).toBe(true);
    await page.context().setOffline(false);
    await page.reload();
    await expect(button(page,'Tạm dừng')).toBeVisible();
    const resumed=await success(page,base+'/clock');
    expect(resumed.version).toBe(before.version);
    expect(resumed.elapsedSeconds).toBeGreaterThan(before.elapsedSeconds);
    expect(db("SELECT version FROM tournament_clock_states WHERE session_id='"+id+"'")).toBe(String(resumed.version));

    const playerTab=await memberDevice.newPage();await login(playerTab,member.username,member.password);
    await playerTab.goto(view(id));
    await expect(playerTab.locator('.tournament-clock')).toBeVisible();
    await playerTab.locator('body').press('Space');
    expect((await call(playerTab,base+'/clock/pause','POST',{version:resumed.version})).status).toBe(403);
    expect((await success(page,base+'/clock')).sessionStatus).toBe('RUNNING');

    await page.goto('/tours/clock/'+id);
    await participant.getByRole('button',{name:'Loại',exact:true}).click();
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await expect(participant).toContainText('Đã loại');
    await participant.getByRole('button',{name:'Re-buy',exact:true}).click();
    await seatForm(page);
    await expect(participant).toContainText('Đang chơi');
    await expect(participant.getByRole('cell').nth(4)).toHaveText('2');
    const beforeEnd=await success(page,base);
    expect(beforeEnd.session.entries).toBe(2);
    expect(beforeEnd.session.uniquePlayers).toBe(1);
    await button(page,'Đóng Buy-in').click();
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await expect(button(page,'Đóng Buy-in')).toBeDisabled();
    await button(page,'Kết thúc giải').click();
    await page.getByLabel('TOP 1',{exact:true}).selectOption(member.id);
    let committed=()=>{};
    const sent=new Promise<void>(resolve=>{committed=resolve;});
    await page.route('**/end',async route=>{
      expect((await route.fetch()).ok()).toBeTruthy();
      await route.abort('timedout');
      committed();
    },{times:1});
    await page.getByRole('dialog').getByRole('button',{name:'Xác nhận',exact:true}).click();
    await sent;
    await page.reload();
    await expect(page.getByRole('heading',{name:'Kết quả giải đấu'})).toBeVisible();
    expect((await call(page,base+'/end','POST',{})).status).toBe(409);
    const finalized=await success(page,base);
    expect(finalized.finalResults.winners).toHaveLength(1);
    expect(finalized.finalResults.totalPrizePoints).toBe(65);
    expect(finalized.finalResults.totalStack).toBe(40000);
    expect(Number(db("SELECT final_results->>'totalPrizePoints' FROM tournament_sessions WHERE id='"+id+"'"))).toBe(65);
    expect(db("SELECT count(*) FROM point_requests WHERE session_id='"+id+"'")).toBe('1');
    expect(db("SELECT status, entries, unique_players FROM tournament_sessions WHERE id='"+id+"'")).toBe('COMPLETED|2|1');
    expect(db("SELECT count(*) FROM audit_logs WHERE action='TOURNAMENT_COMPLETED' AND target='"+id+"'")).toBe('1');
  } finally {await memberDevice.close();await device.close();}
});

test('point review, personal ledger, tie ranking and PostgreSQL totals',async({page,browser},info)=>{
  await login(page);
  const p1=await user(page,'qa-ledger-one','PLAYER');
  const p2=await user(page,'qa-ledger-two','PLAYER');
  const cashier=await user(page,'qa-ledger-cash','CASHIER');
  const device=await browser.newContext(contextOptions);
  try {
    const operator=await device.newPage();await login(operator,cashier.username,cashier.password);await operator.goto('/points');
    await button(operator,'Tạo Yêu Cầu Điều Chỉnh Điểm').click();
    await operator.getByLabel('Tìm hội viên').fill(p1.username);
    await operator.getByLabel('Hội viên',{exact:true}).selectOption(p1.id);
    await operator.getByLabel('Số điểm (PTS)').fill('12.34');
    await operator.getByLabel('Lý do',{exact:true}).fill('QA bonus');
    const create=operator.waitForResponse(response=>response.url().endsWith('/point-requests') && response.request().method()==='POST',{timeout:12000});
    await button(operator,'Gửi yêu cầu').click();
    expect((await create).status()).toBe(201);
    await expect(operator.getByRole('dialog')).toBeHidden();
    const pending=(await success(page,'/point-requests?q=QA%20bonus')).items[0];
    expect(db("SELECT balance FROM player_profiles WHERE user_id='"+p1.id+"'")).toBe('0.00');
    await page.goto('/points');
    await button(page,pending.code).click();
    await button(page,'Phê duyệt').click();
    await expect(page.getByRole('dialog')).toContainText('APPROVED');
    expect(db("SELECT balance FROM player_profiles WHERE user_id='"+p1.id+"'")).toBe('12.34');
    const bonus=await success(operator,'/point-requests','POST',{kind:'MANUAL_BONUS',playerId:p2.id,amount:12.34,reason:'QA tie'});
    await success(page,'/point-requests/'+bonus.request.id+'/approve','POST',{});
    const rival=await user(page,'qa-point-reviewer','ADMIN');
    const reviewer=await browser.newContext(contextOptions);
    try {
      const other=await reviewer.newPage();await login(other,rival.username,rival.password);
      const pendingRace=await success(operator,'/point-requests','POST',{kind:'EVENT',playerId:p2.id,amount:1,reason:'QA review race'});
      const path='/point-requests/'+pendingRace.request.id;
      const decisions=await Promise.all([call(page,path+'/approve','POST',{}),
        call(other,path+'/reject','POST',{reviewNotes:'Concurrent review'})]);
      expect(decisions.map(decision=>decision.status).sort()).toEqual([200,409]);
      const approved=decisions[0].status===200;
      expect(db("SELECT count(*) FROM point_transactions t JOIN point_request_items i ON i.id=t.request_item_id WHERE i.request_id='"+pendingRace.request.id+"'")).toBe(approved?'1':'0');
      const sameRequest=await success(operator,'/point-requests','POST',{kind:'EVENT',playerId:p2.id,amount:1,reason:'QA approve race'});
      const approval='/point-requests/'+sameRequest.request.id+'/approve';
      const approvals=await Promise.all([call(page,approval,'POST',{}),call(other,approval,'POST',{})]);
      expect(approvals.map(decision=>decision.status).sort()).toEqual([200,409]);
      expect(db("SELECT count(*) FROM point_transactions t JOIN point_request_items i ON i.id=t.request_item_id WHERE i.request_id='"+sameRequest.request.id+"'")).toBe('1');
      const offset=approved?-2:-1;
      const restoreTie=await success(operator,'/point-requests','POST',{kind:'PENALTY',playerId:p2.id,amount:offset,reason:'QA restore tie'});
      await success(page,'/point-requests/'+restoreTie.request.id+'/approve','POST',{});
    } finally {await reviewer.close();}
    const own=await success(page,'/point-requests','POST',{kind:'EVENT',playerId:p1.id,amount:1,reason:'Own request'});
    expect((await call(page,'/point-requests/'+own.request.id+'/approve','POST',{})).status).toBe(409);
    const penalty=await success(operator,'/point-requests','POST',{kind:'PENALTY',playerId:p1.id,amount:-100,reason:'QA penalty'});
    expect((await call(page,'/point-requests/'+penalty.request.id+'/approve','POST',{})).status).toBe(409);
    await page.goto('/points');
    await button(page,penalty.request.code).click();
    await page.getByLabel('Ghi chú duyệt hoặc lý do từ chối').fill('Insufficient points');
    await button(page,'Từ chối').click();
    await expect(page.getByRole('dialog')).toContainText('REJECTED');
    await page.getByRole('button',{name:'Đóng hộp thoại'}).click();
    await page.goto('/points?tab=transactions');
    await expect(page.getByRole('row').filter({hasText:p1.username})).toContainText('12,34');
    expect(db("SELECT count(*), sum(i.amount) FROM point_transactions t JOIN point_request_items i ON i.id=t.request_item_id WHERE i.player_id='"+p1.id+"'")).toBe('1|12.34');
    await page.goto('/leaderboard');
    await page.getByLabel('Tìm theo tên hoặc mã hội viên...').fill('qa-ledger');
    const rows=page.getByRole('row').filter({hasText:/qa-ledger-(one|two)/});
    await expect(rows).toHaveCount(2);
    await page.screenshot({path:info.outputPath('leaderboard-7d.png')});
    expect(await rows.nth(0).locator('td').first().innerText()).toBe(await rows.nth(1).locator('td').first().innerText());
    const player=await browser.newContext(contextOptions);
    try {
      const portal=await player.newPage();await login(portal,p1.username,p1.password);
      await portal.goto('/points');
      await expect(portal.getByText(/12,34 PTS/)).toBeVisible();
      expect((await call(portal,'/players/'+p2.id+'/points')).status).toBe(403);
      expect((await call(portal,'/point-requests/'+own.request.id+'/approve','POST',{})).status).toBe(403);
      const list=await success(portal,'/leaderboard?q=qa-ledger');
      expect(list.items.every((row:object)=>!('phone' in row || 'email' in row || 'username' in row))).toBe(true);
    } finally {await player.close();}
  } finally {await device.close();}
});


test('administrative session actions and archived reset history',async({page})=>{
  await login(page);
  const member=await user(page,'qa-reset-member','PLAYER');
  const templates=await success(page,'/tournament-templates?q=Clock%20QA');
  const original=templates.items.find((row:{name:string})=>row.name==='Clock QA');
  const session=(await success(page,'/tournaments','POST',{templateId:original.id})).session;
  const base='/tournaments/'+session.id;
  await page.goto('/tours/clock/'+session.id);
  await button(page,'Chỉnh sửa phiên').click();
  await page.getByLabel('Tên phiên giải').fill('Reset QA');
  await button(page,'Lưu tên phiên').click();
  await expect(page.getByRole('heading',{name:'Reset QA',exact:true})).toBeVisible();
  await registerMember(page,member);
  const entry=(await success(page,base)).participants[0];
  await success(page,base+'/participants/'+entry.id,'PATCH',{currentChips:21000});
  expect((await success(page,base)).participants[0].currentChips).toBe(21000);
  await success(page,base+'/participants/'+entry.id,'DELETE');
  await page.reload();
  await expect(page.getByRole('row').filter({hasText:member.username})).toHaveCount(0);
  await button(page,'Chỉnh sửa thống kê').click();
  await page.getByLabel('Tổng lượt',{exact:true}).fill('2');
  await page.getByLabel('Hội viên duy nhất').fill('1');
  await page.getByLabel('Còn lại',{exact:true}).fill('1');
  await page.getByLabel('Lý do').fill('Kiểm tra điều chỉnh QA');
  await button(page,'Xác nhận').click();
  await expect(page.getByRole('dialog')).toBeHidden();
  expect((await success(page,base)).session.entries).toBe(2);
  await button(page,'Reset phiên giải').click();
  await page.getByLabel('Lý do').fill('Kiểm tra lưu trữ QA');
  await button(page,'Xác nhận').click();
  await expect(page.getByRole('dialog')).toBeHidden();
  expect((await success(page,base)).session.entries).toBe(0);
  expect(db("SELECT status, entries FROM tournament_sessions WHERE reset_from_id='"+session.id+"'")).toBe('CANCELLED|2');
  await button(page,'Lịch sử phiên').click();
  await expect(page.getByText(/TOURNAMENT_RESET/)).toBeVisible();
  await button(page,'Hủy giải').click();
  await page.getByLabel('Lý do').fill('Kết thúc kiểm thử');
  await button(page,'Xác nhận').click();
  await expect(page.getByRole('dialog')).toBeHidden();
  expect((await success(page,base)).session.status).toBe('CANCELLED');

  await page.goto('/tours');
  await page.getByLabel('Tìm mẫu hoặc phiên giải').fill('Clock QA');
  const copy=page.locator('article').filter({has:page.getByRole('heading',{name:/Clock QA.*(Copy|copy)/})});
  await expect(copy).toHaveCount(1);
  await copy.getByRole('button',{name:'Ngừng sử dụng',exact:true}).click();
  await expect(copy.getByRole('button',{name:'Khôi phục mẫu',exact:true})).toBeVisible();
  await copy.getByRole('button',{name:/Xóa mẫu/}).click();
  await button(page,'Xóa mẫu').click();
  await expect(copy).toHaveCount(0);
});
