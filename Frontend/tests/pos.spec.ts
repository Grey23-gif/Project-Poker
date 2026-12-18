import { expect, test, type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { resolve } from 'node:path';

function db(sql: string) {
  if (!/^pj7qa[a-f0-9]+$/.test(process.env.COMPOSE_PROJECT_NAME || '')) throw new Error('Requires isolated QA Compose');
  return execFileSync('docker',['compose','exec','-T','db','psql','-U','pokercafe','-d','pokercafe','-At','-v','ON_ERROR_STOP=1','-c',sql],
    {cwd:resolve('../Backend'),encoding:'utf8'}).trim();
}
async function login(page: Page, name=process.env.QA_USERNAME!, password=process.env.QA_PASSWORD!) {
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập').fill(name);
  await page.locator('input[type=password]').fill(password);
  await page.locator('button[type=submit]').click();
  await expect(page).not.toHaveURL(/login$/);
}
function button(page: Page, name: string | RegExp) {
  return page.getByRole('button',{name,exact: typeof name === 'string'});
}
async function api(page: Page, path: string, method='GET', body?: object, key?: string) {
  return page.evaluate(async input => {
    const modulePath = '/src/api/client.ts';
    const { api } = await import(modulePath);
    try {
      const data = await api(input.path, {method:input.method, body: JSON.stringify(input.body),
        headers:input.key ? {'Idempotency-Key':input.key} : undefined});
      return {status:200,data};
    } catch (error) { return {status:(error as {status:number}).status}; }
  },{path,method,body,key});
}
async function success(page: Page,path: string,method: string,body: object,key?: string) {
  const result = await api(page,path,method,body,key);
  expect(result.status).toBe(200);
  return result.data;
}
async function product(page: Page, code: string, stock: number | null) {
  const result = await success(page,'/products','POST',{code,name:code,category:'COFFEE',price:35000,trackInventory:stock!==null});
  if (stock) await success(page,'/inventory/receipts','POST',{productId:result.id,quantity:stock,reason:'POS QA'},crypto.randomUUID());
  return result.id as string;
}
async function openShift(page: Page, amount:number) {
  const templates = await api(page,'/shift-templates');
  return success(page,'/shifts/open','POST',{templateId:templates.data[0].id,openingCash:amount});
}
function orderId(page: Page) {
  return new URL(page.url()).searchParams.get('order')!;
}
function stock(code: string) {
  return db("SELECT stock FROM products WHERE code='"+code+"'");
}
function payment(id:string) {
  return db("SELECT o.status,p.status,o.subtotal,o.total,p.change_amount FROM orders o JOIN payments p ON p.order_id=o.id WHERE o.id='"+id+"'");
}
function ledger(id:string) {
  return db("SELECT count(*) FROM inventory_transactions i JOIN order_items l ON i.order_item_id=l.id WHERE l.order_id='"+id+"' AND i.operation='POS_SALE'");
}

test('shift UI, cash checkout, lost response, replay and cash reconciliation', async ({page,browser}) => {
  await login(page);
  await product(page,'7C-CASH',10);
  await page.goto('/shifts/active');
  await button(page,'Mở Ca Làm Việc Mới').click();
  await page.getByLabel('Tiền mặt đầu ca trong két (VND) *').fill('1000000');
  await button(page,'Xác Nhận Mở Ca').click();
  await expect(page.getByText(/Thu ngân trực/)).toBeVisible();
  const shift = (await api(page,'/shifts/current')).data;
  const device = await browser.newContext({baseURL:'http://127.0.0.1:15173'});
  try {
    const other=await device.newPage();
    await login(other);
    const templates=(await api(other,'/shift-templates')).data;
    expect((await api(other,'/shifts/open','POST',{templateId:templates[0].id,openingCash:0})).status).toBe(409);
    expect((await api(other,'/shifts/current')).data.id).toBe(shift.id);

    await page.goto('/pos');
    await button(page,'Thêm 7C-CASH vào đơn hàng').click();
    await expect(page).toHaveURL(/order=/);
    const id=orderId(page);
    await button(page,'Tăng số lượng 7C-CASH').click();
    await expect(page.getByText(/70[.,]000/).first()).toBeVisible();
    await button(page,'10%').click();
    await expect(page.getByText('63.000',{exact:false}).first()).toBeVisible();
    await page.getByLabel('Tiền khách đưa').fill('100000');

    let key = '';
    let payload: object = {};
    await page.route('**/checkout',async route => {
      key=route.request().headers()['idempotency-key'];
      payload=route.request().postDataJSON();
      const response=await route.fetch();
      expect(response.ok()).toBeTruthy();
      await route.abort('timedout');
    },{times:1});
    await button(page,'Thanh Toán & In Hóa Đơn').click();
    await expect(page.getByText(/Đã thanh toán/).first()).toBeVisible();
    await page.reload();
    await expect(button(page,'Xem hóa đơn')).toBeVisible();
    await button(page,'Xem hóa đơn').click();
    await expect(page.getByRole('dialog')).toContainText(/37[.,]000/);
    expect(payment(id)).toBe('PAID|CONFIRMED|70000|63000|37000');
    expect(stock('7C-CASH')).toBe('8');
    expect(ledger(id)).toBe('1');
    expect((await api(other,'/orders/'+id+'/checkout','POST',payload,key)).status).toBe(200);
    expect((await api(other,'/orders/'+id+'/checkout','POST',{method:'CASH',amountReceived:100001},key)).status).toBe(409);
    expect(ledger(id)).toBe('1');

    await page.goto('/shifts/active');
    await button(page,'Kết Ca & Bàn Giao').click();
    const close=page.getByRole('dialog');
    await expect(close).toContainText(/1[.,]063[.,]000/);
    const count=page.getByLabel('Tiền mặt thực tế kiểm đếm trong két (VND) *');
    await count.fill('1062000'); await expect(close).toContainText('Thiếu hụt');
    await count.fill('1064000'); await expect(close).toContainText('Thừa tiền');
    await count.fill('1063000');
    await button(page,'Xác Nhận Đóng Ca & Bàn Giao').click();
    await expect(page.getByRole('heading',{name:'Chưa Có Ca Làm Việc Nào Đang Mở'})).toBeVisible();
    expect(db("SELECT expected_cash_sales,expected_bank_sales,counted_cash FROM cash_reconciliations WHERE shift_id='"+shift.id+"'")).toBe('63000|0|1063000');
    const draft=await success(other,'/orders','POST',{items:[{productId:db("SELECT id FROM products WHERE code='7C-CASH'"),quantity:1}]});
    expect((await api(other,'/orders/'+draft.order.id+'/checkout','POST',{method:'CASH',amountReceived:35000},crypto.randomUUID())).status).toBe(409);
  } finally { await device.close(); }
});

test('manual bank transfer, confirmation permission and payment history', async ({page,browser}) => {
  await login(page);
  const shift=await openShift(page,1000000);
  await product(page,'7C-BANK',3);
  const user='pos-cashier', password=crypto.randomUUID();
  await success(page,'/users','POST',{username:user,password,fullName:'POS Cashier',email:'pos-cashier@example.test',phone:'',role:'CASHIER'});
  const device = await browser.newContext({baseURL:'http://127.0.0.1:15173'});
  try {
    const cashier=await device.newPage();await login(cashier,user,password);
    await button(cashier,'Thêm 7C-BANK vào đơn hàng').click();await expect(cashier).toHaveURL(/order=/);
    const id=orderId(cashier);
    expect((await api(cashier,'/orders/'+id,'PATCH',{discountPercent:20})).status).toBe(403);
    await button(cashier,'Chuyển khoản').click();
    await button(cashier,'Tạo yêu cầu chuyển khoản').click();
    await expect(cashier.getByText('Chờ xác nhận chuyển khoản',{exact:true})).toBeVisible();
    expect(await button(cashier,'Xác nhận đã nhận chuyển khoản').count()).toBe(0);
    expect(payment(id)).toBe('PENDING_PAYMENT|PENDING|35000|35000|0');
    expect(stock('7C-BANK')).toBe('3');
    expect(ledger(id)).toBe('0');
    expect((await api(page,'/shifts/'+shift.id+'/summary')).data.expectedBankSales).toBe(0);
    expect((await api(page,'/shifts/'+shift.id+'/close','POST',{countedCash:1000000})).status).toBe(409);
    expect((await api(cashier,'/orders/'+id+'/payment/confirm','POST',{},crypto.randomUUID())).status).toBe(403);
    expect((await api(cashier,'/payments')).status).toBe(403);

    await page.goto('/pos?order='+id);
    await button(page,'Xem chuyển khoản').click();
    let confirmationKey='';
    await page.route('**/payment/confirm',async route=>{
      confirmationKey=route.request().headers()['idempotency-key'];
      const response=await route.fetch();
      expect(response.ok()).toBeTruthy();
      await route.abort('timedout');
    },{times:1});
    await button(page,'Xác nhận đã nhận chuyển khoản').click();
    await expect(button(page,'Xem hóa đơn')).toBeVisible();
    await page.reload();
    await button(page,'Xem hóa đơn').click();
    await expect(page.getByRole('dialog')).toContainText('Chuyển khoản');
    expect((await api(page,'/orders/'+id+'/payment/confirm','POST',{},confirmationKey)).status).toBe(200);
    expect(payment(id)).toBe('PAID|CONFIRMED|35000|35000|0');
    expect(stock('7C-BANK')).toBe('2');
    expect(ledger(id)).toBe('1');
    const stats=(await api(page,'/shifts/'+shift.id+'/summary')).data;
    expect(stats.expectedCashInDrawer).toBe(1000000);
    expect(stats.expectedBankSales).toBe(35000);
    await page.goto('/pos');
    await button(page,'Lịch Sử Hóa Đơn').click();
    await button(page,'Thanh toán').click();
    await expect(page.getByRole('row').filter({hasText:(await api(page,'/orders/'+id)).data.order.number})).toContainText('Đã xác nhận');
    await success(cashier,'/shifts/'+shift.id+'/close','POST',{countedCash:1000000});
  } finally { await device.close(); }
});

test('concurrent POS transactions, changed prices and rollback against PostgreSQL', async ({page,browser}) => {
  await login(page);
  const shift=await openShift(page,0);
  const stocked=await product(page,'7C-RACES',8);
  const last=await product(page,'7C-LAST',1);
  const empty=await product(page,'7C-EMPTY',0);
  const untracked=await product(page,'7C-UNTRACKED',null);
  const disabled=await product(page,'7C-INACTIVE',null);
  await success(page,'/products/'+disabled,'PATCH',{available:false});
  const device=await browser.newContext({baseURL:'http://127.0.0.1:15173'});
  const other=await device.newPage();
  try {
    await login(other);
    const draft = async (...ids:string[]) => (await success(page,'/orders','POST',
      {items:ids.map(productId=>({productId,quantity:1}))})).order.id as string;
    const pay = (tab:Page,id:string) => api(tab,'/orders/'+id+'/checkout','POST',
      {method:'CASH',amountReceived:200000},crypto.randomUUID());
    await page.goto('/pos');
    await page.getByLabel('Tìm món theo tên hoặc mã sản phẩm').fill('7C-');
    await expect(button(page,'Thêm 7C-EMPTY vào đơn hàng')).toBeDisabled();
    await expect(button(page,'Thêm 7C-UNTRACKED vào đơn hàng')).toBeEnabled();
    await expect(button(page,'Thêm 7C-INACTIVE vào đơn hàng')).toHaveCount(0);

    const same=await draft(stocked);
    expect((await Promise.all([pay(page,same),pay(other,same)])).map(x=>x.status).sort()).toEqual([200,409]);
    expect(ledger(same)).toBe('1');
    const first=await draft(last), second=await draft(last);
    expect((await Promise.all([pay(page,first),pay(other,second)])).map(x=>x.status).sort()).toEqual([200,409]);
    expect(stock('7C-LAST')).toBe('0');
    const rollback=await draft(stocked,empty);
    const before=stock('7C-RACES');
    expect((await pay(page,rollback)).status).toBe(409);
    expect(stock('7C-RACES')).toBe(before);
    expect(payment(rollback)).toBe('');
    expect(ledger(rollback)).toBe('0');

    const cancelVsPay=await draft(stocked);
    const cancellation=api(other,'/orders/'+cancelVsPay+'/cancel','POST',{});
    expect((await Promise.all([pay(page,cancelVsPay),cancellation])).map(x=>x.status).sort()).toEqual([200,409]);

    const addVsPay=await draft(stocked);
    const [paid,add]=await Promise.all([pay(page,addVsPay),
      api(other,'/orders/'+addVsPay+'/items','POST',{productId:untracked,quantity:1})]);
    expect(paid.status).toBe(200);
    expect([200,409]).toContain(add.status);
    expect(ledger(addVsPay)).toBe('1');
    expect((await api(page,'/orders/'+addVsPay)).data.order.total).toBe(add.status===200?70000:35000);

    const priced=await draft(stocked);
    await success(other,'/products/'+stocked,'PATCH',{price:37000});
    await page.goto('/pos?order='+priced);
    await button(page,'Thanh Toán & In Hóa Đơn').click();
    await expect(page.getByRole('alert')).toContainText('Giá sản phẩm đã thay đổi');
    await button(page,'Làm mới giá').click();
    await expect(page.getByText(/37[.,]000/).first()).toBeVisible();
    const closeVsPay=await draft(stocked);
    const [checkout,close]=await Promise.all([pay(page,closeVsPay),
      api(other,'/shifts/'+shift.id+'/close','POST',{countedCash:0})]);
    expect(close.status).toBe(200);
    expect([200,409]).toContain(checkout.status);
    expect(db("SELECT (SELECT expected_cash_sales FROM cash_reconciliations WHERE shift_id=s.id)= (SELECT sum(o.total) FROM orders o WHERE o.shift_id=s.id AND o.status='PAID') FROM shifts s WHERE s.id='"+shift.id+"'")).toBe('t');
  } finally { await device.close(); }
});

test('draft recovery and retry of an unsent payment with the original key', async ({page}) => {
  await login(page);
  const shift = await openShift(page,0);
  await product(page,'7C-RETRY',4);
  await product(page,'7C-REMOVE',1);
  await page.goto('/pos');
  await page.getByLabel('Tìm món theo tên hoặc mã sản phẩm').fill('7C-RE');
  await button(page,'Thêm 7C-RETRY vào đơn hàng').click();
  await expect(page).toHaveURL(/order=/);
  const id=orderId(page);
  await expect(button(page,'Xóa 7C-RETRY khỏi đơn')).toBeVisible();
  const itemAdded=page.waitForResponse(response=>response.url().endsWith('/orders/'+id+'/items') && response.request().method()==='POST');
  await button(page,'Thêm 7C-REMOVE vào đơn hàng').click();
  expect((await itemAdded).status()).toBe(200);
  await expect(button(page,'Xóa 7C-REMOVE khỏi đơn')).toBeVisible();
  await button(page,'Xóa 7C-REMOVE khỏi đơn').click();
  await expect(button(page,'Xóa 7C-REMOVE khỏi đơn')).toHaveCount(0);
  await page.goto('/pos');
  await button(page,'Lịch Sử Hóa Đơn').click();
  const ref=(await api(page,'/orders/'+id)).data.order.number;
  await page.getByRole('row').filter({hasText:ref}).getByTitle('Mở đơn hàng').click();
  await expect(page).toHaveURL(new RegExp(id));
  let key='';
  await page.route('**/checkout',async route => {
    key=route.request().headers()['idempotency-key'];
    await route.abort('timedout');
  },{times:1});
  await button(page,'Thanh Toán & In Hóa Đơn').click();
  await expect(button(page,'Gửi lại yêu cầu thanh toán')).toBeVisible();
  expect(payment(id)).toBe('');
  await page.reload();
  await page.route('**/checkout',async route => {
    expect(route.request().headers()['idempotency-key']).toBe(key);
    await route.continue();
  },{times:1});
  await button(page,'Gửi lại yêu cầu thanh toán').click();
  await expect(page.getByRole('dialog')).toContainText('Tiền mặt');
  expect(payment(id)).toBe('PAID|CONFIRMED|35000|35000|0');
  expect(ledger(id)).toBe('1');
  await page.goto('/shifts/active');
  await expect(page.getByRole('row').filter({hasText:ref})).toBeVisible();
  await success(page,'/shifts/'+shift.id+'/close','POST',{countedCash:35000});
  await page.goto('/shifts');
  const row=page.getByRole('row').filter({hasText:shift.code});
  await row.getByRole('button').click();
  await expect(page.getByRole('dialog')).toContainText(/35[.,]000/);
  await page.goto('/pos');
  await button(page,'Thêm 7C-RETRY vào đơn hàng').click();
  await expect(page).toHaveURL(/order=/);
  const abandoned=orderId(page);
  await button(page,'Lịch Sử Hóa Đơn').click();
  const draftNumber=(await api(page,'/orders/'+abandoned)).data.order.number;
  await page.getByRole('row').filter({hasText:draftNumber}).getByTitle('Hủy hóa đơn này').click();
  await button(page,'Hủy Hóa Đơn').click();
  await expect(page.getByRole('row').filter({hasText:draftNumber})).toContainText('Đã hủy');
  await page.goto('/pos');
  await expect(page.getByRole('heading',{name:'Quầy bán hàng',exact:true})).toBeVisible();
  let unblock = () => {};
  const delayed = new Promise<void>(resolve => { unblock=resolve; });
  const started = page.waitForRequest(req=>req.url().endsWith('/orders/'+id),{timeout:10000});
  await page.route('**/orders/'+id, async route=>{
    const response=await route.fetch();
    await delayed;
    await route.fulfill({response});
  },{times:1});
  const late=page.evaluate(async orderId=>{
    const modulePath='/src/api/client.ts';
    const {api}=await import(modulePath);
    return api('/orders/'+orderId).then(()=>true,()=>false);
  },id);
  try {
    await started;
    await page.getByLabel('Tùy chọn tài khoản').click();
    await button(page,'Đăng xuất').click();
    await expect(page).toHaveURL(/login$/);
  } finally { unblock(); }
  expect(await late).toBe(false);
});
