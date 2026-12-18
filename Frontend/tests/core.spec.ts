import { expect, test, type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { resolve } from 'node:path';

const admin = process.env.QA_USERNAME!;
const adminPassword = process.env.QA_PASSWORD!;
async function login(page:Page, username=admin, password=adminPassword) {
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập').fill(username);
  await page.locator('input[type=password]').fill(password);
  await page.locator('button[type=submit]').click();
  await expect(page).not.toHaveURL(/login$/);
}
function db(sql:string) {
  if (!/^pj7qa[a-f0-9]+$/.test(process.env.COMPOSE_PROJECT_NAME || '')) throw new Error('Requires isolated QA Compose');
  return execFileSync('docker',['compose','exec','-T','db','psql','-U','pokercafe','-d','pokercafe','-At','-v','ON_ERROR_STOP=1','-c',sql],
    {cwd:resolve('../Backend'),encoding:'utf8'}).trim();
}
function btn(page:Page,name:string) {return page.getByRole('button',{name,exact:true});}
async function catalog(page:Page) {
  await page.goto('/pos');
  await btn(page,'Quản lý món và kho').click();
}
async function storedProfile(page:Page) {
  await page.goto('/profile');
  await page.getByLabel('Họ và tên',{exact:true}).fill('7B Profile');
  await btn(page,'Lưu Thay Đổi').click();
  await expect(page.getByText('Đã lưu thông tin')).toBeVisible();
  await page.reload();
  await expect(page.getByLabel('Họ và tên',{exact:true})).toHaveValue('7B Profile');
  expect(db("SELECT count(*) FROM users WHERE full_name='7B Profile'")).toBe('1');
}

test('account lifecycle, live grants, session revocation and profile persistence',async({page,browser})=>{
  await login(page);
  await storedProfile(page);
  const username='cash-'+crypto.randomUUID().slice(0,8), password=crypto.randomUUID();
  await page.goto('/accounts');
  await btn(page,'Thêm Tài Khoản Mới').click();
  await page.getByLabel('Họ và tên *',{exact:true}).fill('7B Cash');
  await page.getByLabel('Tên đăng nhập (Username) *',{exact:true}).fill(username);
  await page.getByLabel('Email',{exact:true}).fill(username+'@example.test');
  await page.getByLabel('Mật khẩu ban đầu').fill(password);
  await btn(page,'Tạo Tài Khoản').click();
  await page.getByRole('textbox',{name:/Tìm theo họ/}).fill(username);
  const row=page.getByRole('row').filter({hasText:username});
  await row.getByTitle('Chỉnh sửa thông tin').click();
  await page.getByLabel('Họ và tên *',{exact:true}).fill('7B Edited');
  await page.getByLabel('Vai trò (Role) *').selectOption('CASHIER');
  await btn(page,'Lưu Thay Đổi').click();
  await expect(row).toContainText('7B Edited');
  await expect(page.getByRole('dialog')).not.toBeVisible();
  const device=await browser.newContext({baseURL: 'http://127.0.0.1:15173'});
  try {
    const cashier=await device.newPage();
    await login(cashier,username,password);
    await cashier.goto('/accounts');
    await expect(cashier.getByRole('heading',{name:'Quản Lý Tài Khoản Hệ Thống'})).toBeVisible();
    await page.goto('/permissions');
    const grant=page.getByRole('checkbox',{name:'ACCOUNT_VIEW',exact:true});
    await expect(grant).toBeChecked(); await grant.uncheck();
    await btn(page,'Lưu Cấu Hình Quyền').click();
    await expect(page.getByText('Đã cập nhật thành công!')).toBeVisible();
    await cashier.bringToFront(); await cashier.evaluate(()=>window.dispatchEvent(new Event('focus')));
    await expect(cashier.getByText('Không Có Quyền Truy Cập')).toBeVisible();
    expect((await call(cashier,'/users')).status).toBe(403);
    await grant.check(); await btn(page,'Lưu Cấu Hình Quyền').click();
    await expect(page.getByText('Đã cập nhật thành công!')).toBeVisible();
    await page.goto('/accounts');
    await page.getByRole('textbox',{name:/Tìm theo họ/}).fill(username);
    await row.getByTitle('Khóa tài khoản').click(); await btn(page,'Khóa Ngay').click();
    await expect(row.getByTitle('Mở khóa tài khoản')).toBeVisible();
    await cashier.goto('/profile'); await expect(cashier).toHaveURL(/login$/);
    await row.getByTitle('Mở khóa tài khoản').click(); await btn(page,'Kích Hoạt').click();
    await row.getByTitle('Cấp lại mật khẩu mới').click();
    await expect(page.getByRole('heading',{name:'Cấp Lại Mật Khẩu Thành Công'})).toBeVisible();
  } finally {await device.close();}
});

test('catalog, guarded delete, stock retry, rollback and second device', async({page,browser})=>{
  await login(page); await catalog(page);
  const category='QA7B', tracked='7B-STOCK', untracked='7B-SERVICE';
  await btn(page,'Danh mục').click(); await btn(page,'Thêm mới').click();
  await page.getByLabel('Mã',{exact:true}).fill(category);
  await page.getByLabel('Tên',{exact:true}).fill('QA Category');
  await btn(page,'Lưu').click(); await expect(page.getByRole('row').filter({hasText:category})).toBeVisible();
  await btn(page,'Sản phẩm').click();
  for(const code of [tracked,untracked]) {
    await btn(page,'Thêm mới').click();
    await page.getByLabel('Mã sản phẩm (SKU)',{exact:true}).fill(code);
    await page.getByLabel('Tên sản phẩm *',{exact:true}).fill(code);
    await page.getByLabel('Danh mục món',{exact:true}).selectOption(category);
    await page.getByLabel('Giá bán (VND) *',{exact:true}).fill('25000');
    if(code===untracked) await page.getByLabel('Theo dõi tồn kho').uncheck();
    await btn(page,'Tạo Mới Món').click();
    await expect(page.getByRole('row').filter({hasText:code})).toBeVisible();
  }
  await expect(page.getByRole('row').filter({hasText:untracked})).toContainText('Không theo dõi');
  await page.getByRole('row').filter({hasText:tracked}).getByRole('button',{name:'Sửa'}).click();
  await page.getByLabel('Giá bán (VND) *',{exact:true}).fill('26000'); await btn(page,'Cập Nhật').click();
  await expect(page.getByRole('row').filter({hasText:tracked})).toContainText('26000');
  await btn(page,'Danh mục').click(); await page.getByRole('row').filter({hasText:category}).getByRole('button',{name:'Xóa'}).click();
  await btn(page,'Xác nhận xóa').click(); await expect(page.getByRole('alert')).toContainText('409');
  await btn(page,'Quay lại').click(); await btn(page,'Tồn kho').click();
  const stockRow=page.getByRole('row').filter({hasText:tracked});
  await stockRow.getByRole('button',{name:'Giao dịch'}).click();
  await page.getByLabel('Số lượng').fill('8'); await page.getByLabel('Lý do').fill('7B delivery');
  // Commit once, then deliberately lose the response. Replay must use the original key.
  let key='';
  await page.route('**/inventory/receipts',async route=>{
    const sent=route.request().headers()['idempotency-key'];
    if(!key){key=sent;const committed=await route.fetch();expect(committed.ok()).toBeTruthy();await route.abort('timedout');}
    else {expect(sent).toBe(key);await route.continue();}
  });
  await btn(page,'Xác nhận').click(); await btn(page,'Gửi lại cùng giao dịch').click();
  await expect(page.getByRole('status')).toContainText('0 → 8');
  await btn(page,'Quay lại').click();
  for(const [quantity,expected] of [['2','8 → 10'],['-3','10 → 7'],['-99','409']]) {
    await stockRow.getByRole('button',{name:'Giao dịch'}).click();
    await page.getByLabel('Nghiệp vụ kho').selectOption('/inventory/adjustments');
    await page.getByLabel('Số lượng').fill(quantity); await page.getByLabel('Lý do').fill('7B adjustment');
    await btn(page,'Xác nhận').click();
    await expect(page.getByRole(expected==='409'?'alert':'status')).toContainText(expected);
    await btn(page,'Quay lại').click();
  }
  await btn(page,'Lịch sử kho').click(); await expect(page.getByRole('row').filter({hasText:'7B delivery'})).toHaveCount(1);
  expect(db("SELECT stock FROM products WHERE code='7B-STOCK'")).toBe('7');
  expect(db("SELECT count(*) FROM inventory_transactions WHERE reason LIKE '7B %'")).toBe('3');
  const device=await browser.newContext({baseURL:'http://127.0.0.1:15173'});
  try {
    const other=await device.newPage(); await login(other); await catalog(other); await btn(other,'Tồn kho').click();
    await expect(other.getByRole('row').filter({hasText:tracked}).getByRole('cell',{name:'7',exact:true})).toBeVisible();
  } finally {await device.close();}
});

interface Result {status:number;data:Record<string,string>}
async function call(page:Page,path:string,method='GET',body?:object,key?:string):Promise<Result> {
  return page.evaluate(async args=>{
    const modulePath='/src/api/client.ts';
    const {api}=await import(modulePath);
    try {
      const data=await api(args.path,{method:args.method,body:JSON.stringify(args.body),headers:args.key?{'Idempotency-Key':args.key}:undefined});
      return {status:200,data};
    } catch(error) {return {status:(error as {status:number}).status,data:{}};}
  },{path,method,body,key});
}

test('players, physical table history and ownership',async({page,browser})=>{
  await login(page);
  const password=crypto.randomUUID();
  async function player(suffix:string) {
    const username='seat-'+suffix;
    const result=await call(page,'/users','POST',{username,password,fullName:'Member '+suffix,role:'PLAYER',phone:'',email:username+'@example.test'});
    expect(result.status).toBe(200);return result.data.id;
  }
  const a=await player('one'), b=await player('two');
  await page.goto('/accounts'); await btn(page,'Hồ sơ hội viên').click();
  await page.getByLabel('Tìm kiếm',{exact:true}).fill(a);
  const member=page.getByRole('row').filter({hasText:a});
  await member.getByRole('button',{name:'Sửa'}).click();
  await page.getByLabel('Họ và tên',{exact:true}).fill('Updated Player');await btn(page,'Lưu').click();
  await expect(member).toContainText('Updated Player');
  await btn(page,'Thêm mới').click();
  await page.getByLabel('ID tài khoản PLAYER').fill(a);await btn(page,'Lưu').click();
  await expect(page.getByRole('alert')).toContainText('409');
  await page.goto('/accounts'); await btn(page,'Bàn Poker').click(); await btn(page,'Thêm mới').click();
  await page.getByLabel('Tên bàn').fill('QA Table');await page.getByLabel('Sức chứa').fill('8');await btn(page,'Lưu').click();
  const table=page.getByRole('row').filter({hasText:'QA Table'});
  await table.getByRole('button',{name:'Sửa'}).click();await page.getByLabel('Sức chứa').fill('6');await btn(page,'Lưu').click();
  await expect(table.getByRole('cell',{name:'6',exact:true})).toBeVisible();
  const tableId=db("SELECT id FROM poker_tables WHERE label='QA Table'");
  const seats='/tables/'+tableId+'/assignments';
  const occupied=await call(page,seats,'POST',{playerId:a,seatNumber:1});
  expect(occupied.status).toBe(200);
  expect((await call(page,seats,'POST',{playerId:b,seatNumber:1})).status).toBe(409);
  expect((await call(page,'/assignments/'+occupied.data.id+'/transfer','POST',{targetTableId:tableId,seatNumber:2})).status).toBe(200);
  const active=await call(page,seats);
  const assignment=(active.data as unknown as {id:string;seatNumber:number}[])[0];expect(assignment.seatNumber).toBe(2);
  expect((await call(page,'/assignments/'+assignment.id+'/release','POST')).status).toBe(200);
  await table.getByRole('button',{name:'Xóa'}).click();await btn(page,'Xác nhận xóa').click();
  await expect(page.getByRole('alert')).toContainText('409');
  const device=await browser.newContext({baseURL:'http://127.0.0.1:15173'});
  try {
    const personal=await device.newPage();await login(personal,'seat-one',password);
    await personal.goto('/profile');await expect(personal.getByLabel('Họ và tên',{exact:true})).toHaveValue('Updated Player');
    expect((await call(personal,'/players/'+b)).status).toBe(403);
    expect((await call(personal,'/users/me/profile','PATCH',{fullName:' '})).status).toBe(400);
    for (const forbidden of [{role:'ADMIN'},{active:false},{balance:100}]) {
      expect((await call(personal,'/users/me/profile','PATCH',forbidden)).status).toBe(400);
    }
    expect((await call(personal,'/inventory')).status).toBe(403);
  } finally {await device.close();}
});

test('catalog validation, paging and recovery after a failed read',async({page})=>{
  await login(page);
  await catalog(page);
  const category='QA7CATS';
  await btn(page,'Danh mục').click();await btn(page,'Thêm mới').click();
  await page.getByLabel('Mã',{exact:true}).fill(category);await page.getByLabel('Tên',{exact:true}).fill('Temporary');await btn(page,'Lưu').click();
  const cat=page.getByRole('row').filter({hasText:category});
  await cat.getByRole('button',{name:'Sửa'}).click();
  await page.getByLabel('Tên',{exact:true}).fill('Updated category');await btn(page,'Lưu').click();
  await expect(cat).toContainText('Updated category');
  const body={code:'7B-DUP',category,name:'test item',price:1,trackInventory:false};
  const product=await call(page,'/products','POST',body);expect(product.status).toBe(200);
  expect((await call(page,'/products','POST',{...body,code:'7b-dup'})).status).toBe(409);
  const invalid=await call(page,'/inventory/receipts','POST',{productId:product.data.id,quantity:1,reason:'untracked'},crypto.randomUUID());
  expect(invalid.status).toBe(422);
  await btn(page,'Sản phẩm').click();await page.getByLabel('Lọc theo mã danh mục').fill(category);
  const row=page.getByRole('row').filter({hasText:body.code});
  await row.getByRole('button',{name:'Xóa'}).click();await btn(page,'Xác nhận xóa').click();
  await expect(row).toHaveCount(0);
  for (let i=0;i<21;i++) {
    expect((await call(page,'/products','POST',{...body,name:'Page test '+i,code:'page-'+i})).status).toBe(200);
  }
  await page.getByLabel('Tìm kiếm',{exact:true}).fill('Page test');
  await expect(page.getByRole('row')).toHaveCount(21);
  await btn(page,'Sau').click();
  await expect(page.getByRole('row')).toHaveCount(2);
  const disposable=await call(page,'/categories','POST',{code:'QADELETE',name:'Disposable'});
  expect(disposable.status).toBe(200);
  await page.route('**/api/v1/categories?**',route=>route.abort());
  await btn(page,'Danh mục').click();await page.getByLabel('Tìm kiếm',{exact:true}).fill(category);
  await expect(page.getByRole('alert')).toBeVisible();await expect(cat).toHaveCount(0);
  await page.unroute('**/api/v1/categories?**');await page.getByLabel('Tìm kiếm',{exact:true}).fill('Disposable');
  const disposableRow=page.getByRole('row').filter({hasText:'QADELETE'});
  await disposableRow.getByRole('button',{name:'Xóa'}).click();await btn(page,'Xác nhận xóa').click();await expect(disposableRow).toHaveCount(0);
});

test('link existing membership, duplicate account, last admin and unreferenced table',async({page})=>{
  // Reproduce an imported PLAYER without a profile inside this isolated QA database only.
  const memberId=db(`WITH inserted AS (
    INSERT INTO users(username,password_hash,full_name,email,phone,role_code)
    SELECT 'imported-member',password_hash,'Imported Member','imported@example.test','','PLAYER'
    FROM users WHERE username='phase7admin' RETURNING id
  ) SELECT id FROM inserted`);
  await login(page); await page.goto('/accounts');
  await btn(page,'Thêm Tài Khoản Mới').click();
  await page.getByLabel('Họ và tên *',{exact:true}).fill('Duplicate');
  await page.getByLabel('Tên đăng nhập (Username) *',{exact:true}).fill(admin.toUpperCase());
  await page.getByLabel('Email',{exact:true}).fill('duplicate@example.test');
  await page.getByLabel('Mật khẩu ban đầu').fill(crypto.randomUUID());
  await btn(page,'Tạo Tài Khoản').click();
  await expect(page.getByRole('dialog')).toContainText('409');await btn(page,'Hủy Bỏ').click();
  const own=await call(page,'/auth/me');
  expect((await call(page,'/users/'+own.data.id+'/role','PUT',{role:'CASHIER'})).status).toBe(409);
  await btn(page,'Hồ sơ hội viên').click();await btn(page,'Thêm mới').click();
  await page.getByLabel('ID tài khoản PLAYER').fill(memberId);await btn(page,'Lưu').click();
  await page.getByLabel('Tìm kiếm',{exact:true}).fill(memberId);
  await expect(page.getByRole('row').filter({hasText:memberId})).toContainText('Imported Member');
  expect(db("SELECT count(*) FROM player_profiles WHERE user_id='"+memberId+"'")).toBe('1');
  await page.goto('/accounts');await btn(page,'Bàn Poker').click();await btn(page,'Thêm mới').click();
  await page.getByLabel('Tên bàn').fill('Disposable table');await page.getByLabel('Sức chứa').fill('2');await btn(page,'Lưu').click();
  const table=page.getByRole('row').filter({hasText:'Disposable table'});
  await table.getByRole('button',{name:'Xóa'}).click();await btn(page,'Xác nhận xóa').click();await expect(table).toHaveCount(0);
});
