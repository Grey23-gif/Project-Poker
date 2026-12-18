import { expect, test } from '@playwright/test';

test('unsupported browser explains the session lock requirement before sending credentials', async ({ page }) => {
  await page.addInitScript(() => Object.defineProperty(navigator, 'locks', {value:undefined}));
  let logins = 0;
  page.on('request', req => { if (req.url().endsWith('/auth/login')) logins++; });
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập').fill('browser-check');
  await page.locator('input[type=password]').fill(crypto.randomUUID());
  await page.locator('button[type=submit]').click();
  await expect(page.getByRole('alert').filter({hasText:'Web Locks'}).first()).toBeVisible();
  expect(logins).toBe(0);
});

test('login and simultaneous expired bearer requests share one refresh', async ({ page }) => {
  await page.goto('/profile');
  await expect(page).toHaveURL(/\/login$/);
  await page.locator('input').nth(0).fill(process.env.QA_USERNAME!);
  await page.locator('input').nth(1).fill(process.env.QA_PASSWORD!);
  await page.getByRole('button', { name: 'Đăng Nhập Vào Hệ Thống' }).click();
  await expect(page).toHaveURL(/\/$/);
  // Expire two bearer requests together. Refresh, retry and profile reads go to PostgreSQL-backed Spring.
  let expired = 0;
  let rotations = 0;
  page.on('request', request => {
    if (request.url().endsWith('/auth/refresh')) rotations++;
  });
  await page.route('**/api/v1/auth/me', async route => {
    if (++expired <= 2) await route.fulfill({ status: 401, json: { message: 'Expired' } });
    else await route.continue();
  });
  const subjects = await page.evaluate(async () => {
    const modulePath = '/src/api/client.ts';
    const { api } = await import(modulePath);
    return Promise.all([api('/auth/me'), api('/auth/me')]);
  });
  expect(subjects[0].id).toBe(subjects[1].id);
  expect(rotations).toBe(1);
  await page.unroute('**/api/v1/auth/me');
});

test('simultaneous restores and logout across two tabs', async ({ page, context }) => {
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập').fill(process.env.QA_USERNAME!);
  await page.locator('input[type=password]').fill(process.env.QA_PASSWORD!);
  await page.getByRole('button', { name: 'Đăng Nhập Vào Hệ Thống' }).click();
  await expect(page).toHaveURL(/\/$/);
  const second = await context.newPage();
  const network:string[]=[];
  for (const [index,tab] of [page,second].entries()) {
    tab.on('pageerror',error=>network.push(index+' '+error.name+': '+error.message));
    tab.on('requestfailed', req=>network.push(index+' '+new URL(req.url()).pathname+' '+req.failure()?.errorText));
    tab.on('response',response=>{
      const path=new URL(response.url()).pathname;
      if(path.startsWith('/api/') || response.status()>=400) network.push(index+' '+response.status()+' '+path);
    });
  }
  await page.goto('/profile'); await second.goto('/profile');
  await Promise.all([page.reload(),second.reload()]);
  try {
    for (const tab of [page, second]) await expect(tab.getByRole('heading', { name: 'Hồ Sơ Cá Nhân' })).toBeVisible({timeout:15000});
  } catch(error) { throw new Error(network.join(' / ')+' : '+error); }
  await page.getByLabel('Tùy chọn tài khoản').click();
  await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click();
  for (const tab of [page, second]) await expect(tab).toHaveURL(/\/login$/);
  await second.reload();
  await expect(second.locator('input[type=password]')).toBeVisible();
});

test('player profile, role guard, password change and logout on all devices', async ({ page, request, browser }) => {
  const csrf = await (await request.get('/api/v1/auth/csrf')).json();
  const admin = await request.post('/api/v1/auth/login', {
    headers: { [csrf.headerName]: csrf.token },
    data: { username: process.env.QA_USERNAME, password: process.env.QA_PASSWORD },
  });
  expect(admin.ok()).toBeTruthy();
  const username = 'player-' + crypto.randomUUID().slice(0, 12);
  const password = crypto.randomUUID();
  const create = await request.post('/api/v1/users', {
    headers: { Authorization: 'Bearer ' + (await admin.json()).accessToken },
    data: { username, password, fullName: 'QA Player', email: username + '@example.test', phone: '', role: 'PLAYER' },
  });
  expect(create.status()).toBe(201);
  async function signIn(tab: typeof page, pass: string) {
    await tab.goto('/login');
    await tab.getByLabel('Tên đăng nhập').fill(username);
    await tab.locator('input[type=password]').fill(pass);
    await tab.getByRole('button', { name: 'Đăng Nhập Vào Hệ Thống' }).click();
    await expect(tab).toHaveURL(/\/player\/portal$/);
  }
  await signIn(page, password);
  await page.goto('/accounts');
  await expect(page.getByText('Không Có Quyền Truy Cập')).toBeVisible();
  await page.goto('/profile');
  await page.getByRole('button', { name: 'Đổi Mật Khẩu' }).click();
  const passwordFields = page.locator('input[type=password]');
  const nextPassword = crypto.randomUUID();
  await passwordFields.nth(0).fill(password);
  await passwordFields.nth(1).fill(nextPassword);
  await passwordFields.nth(2).fill(nextPassword);
  await passwordFields.nth(2).press('Enter');
  await expect(page).toHaveURL(/\/login$/);
  await signIn(page, nextPassword);
  const device = await browser.newContext({ baseURL: 'http://127.0.0.1:15173' });
  try {
    const other = await device.newPage();
    await signIn(other, nextPassword);
    await page.getByLabel('Tùy chọn tài khoản').click();
    await page.getByRole('button', { name: 'Đăng xuất mọi thiết bị' }).click();
    await expect(page).toHaveURL(/\/login$/);
    await other.goto('/profile');
    await expect(other).toHaveURL(/\/login$/);
  } finally { await device.close(); }
});
