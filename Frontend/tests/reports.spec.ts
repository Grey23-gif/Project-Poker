import { expect, test, request, type APIRequestContext, type Page } from '@playwright/test';
import { execFileSync } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { resolve } from 'node:path';

test.use({ timezoneId: 'America/Los_Angeles', viewport: { width: 1440, height: 1000 } });
test.describe.configure({ mode: 'serial' });

const prefix = '/api/v1';
const frontend = process.env.QA_FRONTEND_URL || 'http://127.0.0.1:15173';
const qa = { username: process.env.QA_USERNAME!, password: process.env.QA_PASSWORD! };
const button = (page: Page, name: string) => page.getByRole('button', { name, exact: true });
const clubSelect = (page: Page) => page.getByLabel('Hoạt động câu lạc bộ');
const money = (amount: number) => new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND' }).format(amount);
const paths = [
  '/dashboard', '/dashboard/player', '/reports/revenue', '/reports/revenue/trend',
  '/reports/revenue/by-payment-method', '/reports/revenue/by-category', '/reports/revenue/export',
  '/reports/payments', '/reports/shifts', '/reports/shifts/export', '/reports/products',
  '/reports/products/top-selling', '/reports/products/export', '/reports/inventory',
  '/reports/inventory/movements', '/reports/inventory/export', '/reports/tournaments',
  '/reports/tournaments/participants', '/reports/players', '/reports/points',
];

function db(sql: string) {
  if (!/^pj7qa[a-f0-9]{8}$/.test(process.env.COMPOSE_PROJECT_NAME || '')) throw new Error('Requires isolated QA Compose');
  return execFileSync('docker', ['compose', 'exec', '-T', 'db', 'psql', '-U', 'pokercafe', '-d', 'pokercafe', '-At', '-v', 'ON_ERROR_STOP=1', '-c', sql],
    { cwd: resolve('../Backend'), encoding: 'utf8' }).trim();
}

async function apiSession(context: APIRequestContext, { username, password }: typeof qa) {
  const csrf = await (await context.get(prefix + '/auth/csrf')).json();
  const response = await context.post(prefix + '/auth/login', {
    headers: { [csrf.headerName]: csrf.token }, data: { username, password },
  });
  expect(response.status()).toBe(200);
  const reply = await response.json();
  const session = async (path: string, method = 'GET', data?: object, idempotent = false) => context.fetch(prefix + path, {
    method, data, headers: {
      Authorization: 'Bearer ' + reply.accessToken,
      Origin: frontend,
      ...(idempotent ? { 'Idempotency-Key': crypto.randomUUID() } : {}),
    },
  });
  return {
    send: session,
    get: (path: string) => session(path).then(checked),
    write: (path: string, data?: object, idempotent = false, method = 'POST') => session(path, method, data, idempotent).then(checked),
  };
}

async function checked(response: Awaited<ReturnType<APIRequestContext['get']>>) {
  expect(response.ok(), response.url() + ': ' + (response.ok() ? '' : await response.text())).toBe(true);
  return response.status() === 204 ? undefined : response.json();
}

async function signIn(page: Page, credentials = qa) {
  await page.goto('/login');
  await page.getByLabel('Tên đăng nhập').fill(credentials.username);
  await page.locator('input[type=password]').fill(credentials.password);
  await page.locator('button[type=submit]').click();
  await expect(page).not.toHaveURL(/\/login$/, { timeout: 15_000 });
}

function kpi(page: Page, title: string) {
  return page.locator('.stats-card').filter({ hasText: title }).locator('.stats-card-value');
}

async function dateFilter(page: Page, start: string, end: string) {
  await button(page, 'Tùy chọn').click();
  await page.getByLabel('Từ ngày', { exact: true }).fill(start);
  await page.getByLabel('Đến ngày', { exact: true }).fill(end);
}

async function downloadCsv(page: Page, label: string, route: string, name: string) {
  const responsePromise = page.waitForResponse(response =>
    new URL(response.url()).pathname === prefix + route && response.status() !== 401, { timeout: 25_000 });
  const filePromise = page.waitForEvent('download', { timeout: 25_000 }).catch(() => null);
  await button(page, label).click();
  const response = await responsePromise;
  expect(response.status(), response.ok() ? undefined : await response.text()).toBe(200);
  expect(response.headers()['content-type']).toMatch(/^text\/csv/);
  const file = await filePromise;
  expect(file, 'Chrome should download the CSV response').not.toBeNull();
  if (!file) throw new Error('Download event missing');
  expect(file.suggestedFilename()).toMatch(new RegExp('^' + name + '-report_.*\\.csv$'));
  const bytes = await readFile((await file.path())!);
  expect([...bytes.subarray(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
  return bytes.toString('utf8').slice(1);
}

let transport: APIRequestContext;
let admin: Awaited<ReturnType<typeof apiSession>>;
let cashier: typeof qa & { id: string };
let player: typeof qa & { id: string };
let peerAdmin: typeof qa & { id: string };
let adminId: string;
let shift: { id: string; code: string; businessDate: string };
let cash: { id: string; number: string };
let bank: { id: string; number: string };
let pending: { id: string; number: string };
let coffee: string;
const customer = '=1+1, "Cà phê"';

test.beforeAll(async () => {
  transport = await request.newContext({ baseURL: process.env.API_PROXY_TARGET });
  admin = await apiSession(transport, qa);
  adminId = (await admin.get('/auth/me')).id;
  test.setTimeout(120_000);
  async function user(role: string, username: string, fullName: string) {
    const password = crypto.randomUUID();
    const { id } = await admin.write('/users', { username, password, fullName, email: username + '@example.test', phone: '', role });
    return { id, username, password };
  }
  cashier = await user('CASHIER', 'qa7e-cashier', 'Thu ngân thử nghiệm');
  player = await user('PLAYER', 'qa7e-player', 'Hội viên thử nghiệm');
  peerAdmin = await user('ADMIN', 'qa7e-admin-peer', 'Quản trị thử nghiệm');
  const templates = await admin.get('/shift-templates');
  shift = await admin.write('/shifts/open', { templateId: templates[0].id, openingCash: 500_000 });
  async function product(code: string, name: string, category: string, price: number, stock: number | null) {
    const { id } = await admin.write('/products', { code, name, category, price, trackInventory: stock !== null });
    if (stock) await admin.write('/inventory/receipts', { productId: id, quantity: stock, reason: 'Nhập kho thử nghiệm' }, true);
    return id as string;
  }
  coffee = await product('QA7E-COFFEE', 'Cà phê hạt, "Đặc biệt"', 'COFFEE', 100_001, 3);
  const snack = await product('QA7E-SNACK', 'Bánh quy', 'SNACK', 49_999, 1);
  const drink = await product('QA7E-BANK', 'Đồ uống pha tay', 'TEA', 50_000, null);
  await product('QA7E-EMPTY', 'Hàng hết', 'FOOD', 15_000, 0);
  async function order(ids: string[], discountPercent = 0, customerName?: string) {
    return (await admin.write('/orders', {
      items: [...new Set(ids)].map(productId => ({ productId, quantity: ids.filter(id => id === productId).length })), discountPercent, customerName,
    })).order;
  }
  cash = await order([coffee, snack], 10, customer);
  await admin.write('/orders/' + cash.id + '/checkout', { method: 'CASH', amountReceived: 200_000 }, true);
  await admin.write('/products/' + coffee, { price: 999_000, name: 'Tên hàng hiện tại' }, false, 'PATCH');
  await admin.write('/inventory/adjustments', { productId: coffee, quantity: -1, reason: 'Điều chỉnh thử nghiệm' }, true);
  bank = await order([drink]);
  await admin.write('/orders/' + bank.id + '/checkout', { method: 'BANK_TRANSFER' }, true);
  await admin.write('/orders/' + bank.id + '/payment/confirm', {}, true);
  pending = await order([drink]);
  await admin.write('/orders/' + pending.id + '/checkout', { method: 'BANK_TRANSFER' }, true);
  const cancelled = await order([drink, drink]);
  await admin.write('/orders/' + cancelled.id + '/checkout', { method: 'BANK_TRANSFER' }, true);
  await admin.write('/orders/' + cancelled.id + '/cancel', { reason: 'Hủy thử nghiệm' });
  await order([drink]);
});

test.afterAll(() => transport?.dispose());

test('dashboard, revenue and payments reconcile to PostgreSQL and exact discounts', async ({ page }, info) => {
  await signIn(page);
  await expect(kpi(page, 'Doanh Thu Hôm Nay')).toHaveText(money(185_000));
  await expect(kpi(page, 'Đơn Hàng Cafe')).toHaveText('2');
  await expect(page.getByText('Thống kê giải đấu trong kỳ')).toBeVisible();
  await expect(page.getByText('Hội viên mới trong kỳ')).toBeVisible();
  await page.mouse.move(0, 0);
  await expect(page.locator('.recharts-pie-sector')).toHaveCount(2);
  await page.screenshot({ path: info.outputPath('admin-after.png'), fullPage: true, animations: 'disabled' });
  const openApi = await (await transport.get('/v3/api-docs')).json();
  expect(paths.every(path => !!openApi.paths[prefix + path]?.get)).toBe(true);
  const re = await admin.get('/reports/revenue?shiftId=' + shift.id);
  expect(re).toMatchObject({ grossSales: 200_000, discountAmount: 15_000, netRevenue: 185_000,
    paidOrderCount: 2, averageOrderValue: 92_500, cashRevenue: 135_000, bankRevenue: 50_000,
    pendingOrderCount: 1, pendingAmount: 50_000, cancelledOrderCount: 1, cancelledAmount: 100_000 });
  expect(db(`SELECT count(*),sum(o.subtotal),sum(o.total),avg(o.total)::numeric(12,2),
    sum(o.total) FILTER (WHERE p.method='CASH'),sum(o.total) FILTER (WHERE p.method='BANK_TRANSFER')
    FROM orders o JOIN payments p ON o.id=p.order_id
    WHERE o.shift_id='${shift.id}' AND o.status IN ('PAID','COMPLETED') AND p.status='CONFIRMED'`))
    .toBe('2|200000|185000|92500.00|135000|50000');
  expect(db(`SELECT amount_received,change_amount FROM payments WHERE order_id='${cash.id}'`)).toBe('200000|65000');
  console.log('Revenue SQL: gross 200000, net 185000, 2 paid, AOV 92500, CASH 135000, BANK_TRANSFER 50000');
  await page.goto('/reports');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(185_000));
  await expect(page.getByText('Phát sinh mới', { exact: true })).toBeVisible();
  const categories = page.getByRole('region', { name: 'Doanh thu theo danh mục' });
  await expect(categories.getByRole('row').filter({ hasText: '90.001' })).toBeVisible();
  await expect(categories.getByRole('row').filter({ hasText: '44.999' })).toBeVisible();
  await expect(page.getByText('Top Món Cafe & Snack Bán Chạy Nhất')).toBeVisible();
  await page.mouse.move(0, 0);
  await page.screenshot({ path: info.outputPath('reports-after.png'), fullPage: true, animations: 'disabled' });

  await button(page, 'Thanh toán').click();
  const confirmed = await admin.get('/reports/payments?shiftId=' + shift.id);
  expect(confirmed).toMatchObject({ confirmedTransactionCount: 2, confirmedTotalAmount: 185_000,
    pendingPayments: { count: 1, totalAmount: 50_000 } });
  await expect(page.getByRole('row').filter({ hasText: 'Tiền mặt' })).toContainText(money(135_000));
  await expect(page.getByRole('row').filter({ hasText: 'VietQR' })).toContainText(money(50_000));
  await button(page, 'Ca làm việc').click();
  const row = page.getByRole('row').filter({ hasText: shift.code });
  await expect(row).toContainText('Tạm tính');
  await expect(row).toContainText(money(635_000));
  expect(db(`SELECT opening_cash FROM shifts WHERE id='${shift.id}'`)).toBe('500000');
});

test('reports use business dates, safe period comparisons and the latest selection', async ({ page }) => {
  await signIn(page);
  await page.clock.setFixedTime(new Date('2025-05-11T17:00:00Z'));
  await page.goto('/reports');
  await button(page, 'Hôm nay').click();
  await expect(page.getByText('2025-05-12 → 2025-05-12 · Giờ Việt Nam')).toBeVisible();
  await button(page, 'Tuần này').click();
  await expect(page.getByText('2025-05-12 → 2025-05-12 · Giờ Việt Nam')).toBeVisible();
  await button(page, 'Tháng này').click();
  await expect(page.getByText('2025-05-01 → 2025-05-12 · Giờ Việt Nam')).toBeVisible();
  // Use the same seeded lifecycle as Phase6Cases, leaving today's real payments immutable.
  db(`DO $$ DECLARE entry record; order_id uuid; BEGIN
    FOR entry IN SELECT * FROM (VALUES
      ('QA7E-BOUNDARY-1',135000,'2025-05-10 16:59:59+00'::timestamptz),
      ('QA7E-BOUNDARY-2', 50000,'2025-05-10 17:00:00+00'::timestamptz)
    ) AS seed(number,price,paid_at) LOOP
      INSERT INTO orders(number,cashier_id,subtotal,status) VALUES (entry.number,'${adminId}',entry.price,'DRAFT')
        RETURNING id INTO order_id;
      INSERT INTO order_items(order_id,product_id,product_name,unit_price,quantity)
        VALUES (order_id,'${coffee}','Historical QA',entry.price,1);
      UPDATE orders SET status='PAID',paid_at=entry.paid_at WHERE id=order_id;
      INSERT INTO payments(order_id,method,status,amount_received,change_amount,confirmed_at,created_by,confirmed_by)
        VALUES (order_id,'CASH','CONFIRMED',entry.price,0,entry.paid_at,'${adminId}','${adminId}');
    END LOOP;
  END $$;`);
  const daily = page.waitForResponse(response => response.url().includes('/reports/revenue/trend') && response.url().includes('groupBy=DAY') &&
    response.url().includes('fromDate=2025-05-10&toDate=2025-05-10'));
  await dateFilter(page, '2025-05-10', '2025-05-10');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(135_000));
  expect(await (await daily).json()).toMatchObject({ groupBy: 'DAY', totalNetRevenue: 135_000 });
  for (const group of ['WEEK', 'MONTH']) {
    const trend = page.waitForResponse(response => response.url().includes('/reports/revenue/trend') && response.url().includes('groupBy=' + group));
    await page.getByLabel('Nhóm theo').selectOption(group);
    expect(await (await trend).json()).toMatchObject({ groupBy: group, totalNetRevenue: 135_000 });
  }
  await dateFilter(page, '2025-05-11', '2025-05-11');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(50_000));
  expect(db(`SELECT string_agg((p.confirmed_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date::text,',' ORDER BY p.confirmed_at)
    FROM payments p JOIN orders o ON p.order_id=o.id WHERE o.number LIKE 'QA7E-BOUNDARY-%'`)).toBe('2025-05-10,2025-05-11');
  await dateFilter(page, '1999-01-01', '1999-01-07');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(0));
  await expect(page.getByText('Không thay đổi', { exact: true })).toBeVisible();
  await dateFilter(page, '1999-01-08', '1999-01-07');
  await expect(page.getByRole('alert')).toContainText('Ngày bắt đầu phải');
  await dateFilter(page, '2024-01-01', '2025-01-01');
  await expect(page.getByRole('alert')).toContainText('366 ngày');
});

test('all CSV files download with exact scoped rows, UTF-8 BOM and safe formulas', async ({ page }) => {
  await signIn(page);
  await page.goto('/reports');
  await expect(page.getByLabel('Phương thức thanh toán', { exact: true })).toBeVisible();
  await page.getByLabel('Phương thức thanh toán', { exact: true }).selectOption('CASH');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(135_000));
  const rev = await downloadCsv(page, 'Xuất File CSV', '/reports/revenue/export', 'revenue');
  expect(rev).toContain(cash.number);
  expect(rev).toContain('"\'=1+1, ""Cà phê"""');
  expect(rev).toContain(',CASH,150000,15000,135000,PAID');
  expect(rev).not.toContain(bank.number);
  expect(rev).not.toContain(pending.number);
  const crossOrigin = await admin.send('/reports/revenue/export?paymentMethod=CASH');
  expect(crossOrigin.headers()['access-control-allow-origin']).toBe(frontend);
  expect(crossOrigin.headers()['access-control-expose-headers']).toContain('Content-Disposition');
  await button(page, 'Ca làm việc').click();
  await page.getByLabel('Tìm ca hoặc thu ngân').fill(shift.code);
  const shifts = await downloadCsv(page, 'Xuất CSV ca', '/reports/shifts/export', 'shifts');
  expect(shifts).toContain('500000,135000,50000,185000,2,635000');
  await button(page, 'Sản phẩm').click();
  await expect(page.getByRole('row').filter({ hasText: 'Cà phê hạt' })).toContainText(money(90_001));
  await page.getByLabel('Tìm món hoặc mã sản phẩm').fill('QA7E-COFFEE');
  const products = await downloadCsv(page, 'Xuất CSV sản phẩm', '/reports/products/export', 'products');
  expect(products).toContain('"Cà phê hạt, ""Đặc biệt"""');
  expect(products).toContain('100001,10000,90001');
  expect(products).not.toContain('999000');
  expect(products).not.toContain('QA7E-SNACK');
  expect((await admin.get('/reports/products')).totalNetRevenue).toBe(185_000);
  expect((await admin.get('/reports/revenue/by-category')).totalNetRevenue).toBe(185_000);
  expect(db(`SELECT price,(SELECT unit_price FROM order_items WHERE order_id='${cash.id}' AND product_id=p.id)
    FROM products p WHERE p.id='${coffee}'`)).toBe('999000|100001');

  await button(page, 'Tồn kho').click();
  await expect(page.getByRole('row').filter({ hasText: 'QA7E-BANK' })).toContainText('Không theo dõi');
  await expect(page.getByRole('row').filter({ hasText: 'QA7E-EMPTY' })).toContainText('Hết hàng');
  await expect(page.getByRole('row').filter({ hasText: 'QA7E-COFFEE' })).toContainText('Sắp hết hàng');
  await button(page, 'Tên hàng hiện tại · QA7E-COFFEE').click();
  await page.getByLabel('Loại biến động').selectOption('ADJUSTMENT');
  await expect(page.getByRole('row').filter({ hasText: 'Điều chỉnh thử nghiệm' })).toContainText('-1');
  await page.getByLabel('Trạng thái tồn').selectOption('UNTRACKED');
  const inventory = await downloadCsv(page, 'Xuất CSV tồn kho', '/reports/inventory/export', 'inventory');
  expect(inventory).toContain('Đồ uống pha tay');
  expect(inventory).toContain('NO,N/A,UNTRACKED');
  expect(inventory).not.toContain('QA7E-EMPTY');
  expect(db(`SELECT stock,(SELECT sum(quantity_delta) FROM inventory_transactions t WHERE t.product_id=p.id)
    FROM products p WHERE p.id='${coffee}'`)).toBe('1|1');
});

test('CSV inventory honours the 10,000-row ceiling independently of UI pagination', async ({ page }) => {
  await signIn(page);
  db(`INSERT INTO products(code,name,category,price) SELECT 'QA7E-LIMIT-'||n, 'Hàng thử '||n, 'COFFEE', 0 FROM generate_series(1,101) n`);
  try {
    await page.goto('/reports');
    await button(page, 'Tồn kho').click();
    await page.getByLabel('Tìm sản phẩm trong kho').fill('QA7E-LIMIT-');
    await expect(page.getByText('Trang 1', { exact: true })).toBeVisible();
    const exportContent = await downloadCsv(page, 'Xuất CSV tồn kho', '/reports/inventory/export', 'inventory');
    expect(exportContent.trimEnd().split(/\r?\n/)).toHaveLength(102);
    db(`INSERT INTO products(code,name,category,price) SELECT 'QA7E-LIMIT-'||n, 'Hàng thử '||n, 'COFFEE', 0 FROM generate_series(102,10001) n`);
    const rejected = page.waitForResponse(response => response.url().includes('/inventory/export'));
    await button(page, 'Xuất CSV tồn kho').click();
    expect((await rejected).status()).toBe(422);
    await expect(page.getByRole('alert')).toContainText('row limit');
  } finally {
    db("DELETE FROM products WHERE code LIKE 'QA7E-LIMIT-%'");
  }
});

test('cashier grants, player ownership and cross-tab logout restrict report data', async ({ page, browser }) => {
  const cashContext = await browser.newContext({ baseURL: frontend });
  const playerContext = await browser.newContext({ baseURL: frontend });
  const cashierPage = await cashContext.newPage();
  const playerPage = await playerContext.newPage();
  const original = (await admin.get('/roles/CASHIER/permissions')).codes as string[];
  const setGrants = (permissions: string[]) => admin.write('/roles/CASHIER/permissions', { permissions }, false, 'PUT');
  const directCashier = await request.newContext({ baseURL: process.env.API_PROXY_TARGET });
  const directPlayer = await request.newContext({ baseURL: process.env.API_PROXY_TARGET });
  try {
    const cashierSession = await apiSession(directCashier, cashier);
    const playerSession = await apiSession(directPlayer, player);
    await signIn(page);
    await signIn(cashierPage, cashier);
    await cashierPage.goto('/reports');
    await expect(cashierPage.getByText('Không Có Quyền Truy Cập', { exact: true })).toBeVisible();
    expect((await cashierSession.send('/dashboard')).status()).toBe(403);
    expect((await transport.get(prefix + '/reports/revenue')).status()).toBe(401);
    await setGrants([...original, 'REPORT_VIEW']);
    await cashierPage.reload();
    await expect(kpi(cashierPage, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(185_000));
    await expect(button(cashierPage, 'Xuất File CSV')).toHaveCount(0);
    for (const path of paths.filter(path => path.endsWith('/export'))) {
      expect((await cashierSession.send(path)).status()).toBe(403);
    }
    await setGrants([...original, 'REPORT_VIEW', 'REPORT_EXPORT']);
    await cashierPage.evaluate(() => window.dispatchEvent(new Event('focus')));
    await expect(button(cashierPage, 'Xuất File CSV')).toBeEnabled({ timeout: 20_000 });
    await cashierPage.goto('/');
    await expect(kpi(cashierPage, 'Doanh Thu Hôm Nay')).toHaveText(money(185_000));
    await setGrants(original);
    await cashierPage.evaluate(() => window.dispatchEvent(new Event('focus')));
    await expect(cashierPage.getByRole('alert')).toContainText('REPORT_VIEW', { timeout: 20_000 });
    await expect(kpi(cashierPage, 'Doanh Thu Hôm Nay')).toHaveCount(0);

    await signIn(playerPage, player);
    await playerPage.goto('/reports');
    await expect(playerPage).toHaveURL(/\/player\/portal$/);
    await expect(playerPage.getByText('Hội viên thử nghiệm', { exact: true }).last()).toBeVisible();
    for (const path of paths.filter(path => path !== '/dashboard/player')) {
      expect((await playerSession.send(path)).status()).toBe(403);
    }
    expect(await playerSession.get('/dashboard/player')).toMatchObject({ playerId: player.id, balance: 0, tier: 'BRONZE' });
    expect((await admin.send('/dashboard/player')).status()).toBe(403);

    const second = await page.context().newPage();
    await second.goto('/reports');
    await expect(kpi(second, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(185_000));
    await page.getByLabel('Tùy chọn tài khoản').click();
    await button(page, 'Đăng xuất').click();
    await expect(second).toHaveURL(/\/login$/);
    await expect(kpi(second, 'Tổng Doanh Thu Hợp Lệ')).toHaveCount(0);
    await signIn(page, player);
    await expect(page.getByRole('heading', { name: 'Cổng Thông Tin Hội Viên' })).toBeVisible();
    await expect(page.getByText(money(185_000), { exact: true })).toHaveCount(0);
  } finally {
    await setGrants(original);
    await Promise.all([cashContext.close(), playerContext.close(), directCashier.dispose(), directPlayer.dispose()]);
  }
});

test('live bank confirmation, shift closing and point review refresh reports on another device', async ({ page, browser }, info) => {
  await signIn(page);
  const peer = await browser.newContext({ baseURL: frontend });
  const own = await browser.newContext({ baseURL: frontend });
  try {
    const other = await peer.newPage();
    await signIn(other, peerAdmin);
    await expect(kpi(other, 'Doanh Thu Hôm Nay')).toHaveText(money(185_000));
    await expect(kpi(page, 'Doanh Thu Hôm Nay')).toHaveText(money(185_000));
    await page.getByRole('link', { name: 'Cafe POS Bán Hàng' }).click();
    await page.evaluate(order => {
      window.history.pushState(window.history.state, '', '/pos?order=' + order);
      window.dispatchEvent(new PopStateEvent('popstate'));
    }, pending.id);
    await button(page, 'Xem chuyển khoản').click();
    await button(page, 'Xác nhận đã nhận chuyển khoản').click();
    await expect(button(page, 'Xem hóa đơn')).toBeVisible();
    expect(await page.evaluate(async () => {
      const path = '/src/api/client.ts';
      const { queryClient } = await import(path);
      return queryClient.getQueryCache().findAll({ queryKey: ['reports'] })
        .some(query => query.queryKey[2] === '/dashboard' && query.state.isInvalidated);
    })).toBe(true);
    await other.reload();
    await expect(kpi(other, 'Doanh Thu Hôm Nay')).toHaveText(money(235_000));

    await page.goto('/shifts/active');
    await button(page, 'Kết Ca & Bàn Giao').click();
    await page.getByLabel('Tiền mặt thực tế kiểm đếm trong két (VND) *').fill('635000');
    await button(page, 'Xác Nhận Đóng Ca & Bàn Giao').click();
    await expect(page.getByRole('heading', { name: 'Chưa Có Ca Làm Việc Nào Đang Mở' })).toBeVisible();
    await other.goto('/reports');
    await button(other, 'Ca làm việc').click();
    const row = other.getByRole('row').filter({ hasText: shift.code });
    await expect(row).toContainText('Đã chốt');
    await expect(row).toContainText(money(635_000));
    expect(db(`SELECT counted_cash,expected_cash_sales,expected_bank_sales FROM cash_reconciliations WHERE shift_id='${shift.id}'`))
      .toBe('635000|135000|100000');

    const structure = { startingChips: 10000, rebuyLimit: 1, lateRegistrationLevel: 2, buyInCloseBreakId: 'break1',
      stages: [
        { id: 'level1', stageType: 'LEVEL', level: 1, durationMinutes: 20, smallBlind: 50, bigBlind: 100, ante: 0 },
        { id: 'break1', stageType: 'BREAK', durationMinutes: 5, smallBlind: 0, bigBlind: 0, ante: 0, label: 'Break' },
        { id: 'level2', stageType: 'LEVEL', level: 2, durationMinutes: 20, smallBlind: 100, bigBlind: 200, ante: 0 },
      ] };
    const template = await admin.write('/tournament-templates', { code: 'QA7EREPORT', name: 'Giải thử nghiệm 7E', configuration: {
      buyInPoints: 100, maxPlayers: 9, structure,
      prizeConfiguration: { guaranteedPoints: 100, entriesThreshold: 5, additionalPointsPerEntry: 10, positions: [{ place: 1, percentage: 100 }] },
    } });
    const reset = (await admin.write('/tournaments', { templateId: template.id })).session;
    await admin.write('/tournaments/' + reset.id + '/reset', { reason: 'Thử reset' });
    const session = (await admin.write('/tournaments', { templateId: template.id })).session;
    const url = '/tournaments/' + session.id;
    const participant = await admin.write(url + '/participants', { playerId: player.id, entryType: 'BUY_IN' });
    await admin.write(url + '/participants/' + participant.id, { checkedIn: true }, false, 'PATCH');
    const clock = await admin.get(url + '/clock');
    await admin.write(url + '/clock/start', { version: clock.version });
    await admin.write(url + '/participants/' + participant.id + '/eliminate', {});
    const reEntry = await admin.write(url + '/participants', { playerId: player.id, entryType: 'RE_ENTRY' });
    await admin.write(url + '/participants/' + reEntry.id, { checkedIn: true }, false, 'PATCH');
    await admin.write(url + '/end', { rankAssignments: [{ place: 1, playerId: player.id }] });
    expect(db(`SELECT status,entries,unique_players FROM tournament_sessions WHERE id='${session.id}'`)).toBe('COMPLETED|2|1');
    const tournaments = await admin.get('/reports/tournaments');
    expect(tournaments.summary).toMatchObject({ completedSessions: 1, resetHistorySessions: 1, totalEntries: 2, uniquePlayerEntries: 1, reEntryCount: 1 });
    await other.goto('/reports');
    await button(other, 'Câu lạc bộ').click();
    await expect(other.getByRole('row').filter({ hasText: 'COMPLETED' })).toContainText('Giải thử nghiệm 7E');
    await clubSelect(other).selectOption('participants');
    await expect(other.getByRole('row').filter({ hasText: 'Hội viên thử nghiệm' })).toBeVisible();
    expect((await admin.get('/reports/tournaments/participants')).items[0]).toMatchObject({ playerId: player.id, totalEntries: 2, reEntries: 1 });
    await clubSelect(other).selectOption('players');
    await expect(other.getByRole('row').filter({ hasText: 'Hội viên thử nghiệm' })).toBeVisible();
    expect(JSON.stringify(await admin.get('/reports/players'))).not.toMatch(/"phone"|"email"|"username"/);

    const portal = await own.newPage();
    await signIn(portal, player);
    await expect(portal.getByText('Giải thử nghiệm 7E', { exact: true })).toBeVisible();
    const operatorTransport = await request.newContext({ baseURL: process.env.API_PROXY_TARGET });
    try {
      const cashierApi = await apiSession(operatorTransport, cashier);
      const approved = await cashierApi.write('/point-requests', { kind: 'MANUAL_BONUS', playerId: player.id, amount: 12.34, reason: 'Điểm thử được duyệt' });
      const rejected = await cashierApi.write('/point-requests', { kind: 'EVENT', playerId: player.id, amount: 2, reason: 'Điểm thử bị từ chối' });
      await page.goto('/points');
      await button(page, approved.request.code).click();
      await button(page, 'Phê duyệt').click();
      await expect(page.getByRole('dialog')).toContainText('APPROVED');
      await page.getByRole('button', { name: 'Đóng hộp thoại' }).click();
      await button(page, rejected.request.code).click();
      await page.getByLabel('Ghi chú duyệt hoặc lý do từ chối').fill('Thử đối soát');
      await button(page, 'Từ chối').click();
      await expect(page.getByRole('dialog')).toContainText('REJECTED');
    } finally { await operatorTransport.dispose(); }
    await portal.reload();
    await expect(portal.getByText('Điểm thử được duyệt', { exact: true })).toBeVisible();
    await expect(portal.getByText('Số dư: 12,34 PTS', { exact: true })).toBeVisible();
    await portal.screenshot({ path: info.outputPath('player-after.png'), fullPage: true, animations: 'disabled' });
    await button(portal, 'Lịch sử đầy đủ').click();
    await expect(portal.getByText('RE_ENTRY', { exact: true })).toBeVisible();
    await portal.goto('/leaderboard');
    await expect(portal.getByText(/Hạng của tôi/)).toBeVisible();
    await clubSelect(other).selectOption('points');
    await expect(other.getByRole('row').filter({ hasText: 'Điểm thử được duyệt' })).toContainText('12,34 PTS');
    const points = await admin.get('/reports/points');
    expect(points.summary).toMatchObject({ totalCredited: 12.34, netChange: 12.34, pendingRequestCount: 1,
      approvedRequestCount: 1, rejectedRequestCount: 1, currentTotalPlayerBalances: 12.34, ledgerReconciliationDiff: 0 });
    expect(db(`SELECT (SELECT sum(i.amount) FROM point_transactions t JOIN point_request_items i ON t.request_item_id=i.id),
      (SELECT sum(balance) FROM player_profiles)`)).toBe('12.34|12.34');
    console.log('Closed shift SQL: counted 635000, CASH 135000, BANK_TRANSFER 100000; point ledger 12.34 equals balance 12.34');
  } finally { await Promise.all([peer.close(), own.close()]); }
});

test('report failures, token refresh, aborted filters and recovery never substitute sample values', async ({ page }) => {
  await signIn(page);
  await page.goto('/reports');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(235_000));
  const revenue = (url: URL) => url.pathname.endsWith('/reports/revenue');
  const businessDay = (await admin.get('/dashboard')).businessDate as string;
  const thirtyDayStart = new Date(Date.parse(businessDay + 'T00:00:00Z') - 29 * 86_400_000).toISOString().slice(0, 10);
  const onRange = (fromDate: string) => (url: URL) =>
    revenue(url) && url.searchParams.get('fromDate') === fromDate && url.searchParams.get('toDate') === businessDay;
  const failed = async (status: number, fromDate: string, once = false) => {
    const matches = onRange(fromDate);
    await page.route(matches, route =>
      route.fulfill({ status, json: { message: 'Yêu cầu thử nghiệm', requestId: 'qa-report' } }), once ? { times: 1 } : undefined);
    return () => page.unroute(matches);
  };
  const clear400 = await failed(400, businessDay);
  const badRequest = page.waitForResponse(response => onRange(businessDay)(new URL(response.url())) && response.status() === 400,
    { timeout: 18_000 });
  await button(page, 'Hôm nay').click();
  await badRequest;
  await expect(page.getByRole('alert')).toContainText('Yêu cầu thử nghiệm');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText('—');
  await clear400();
  await button(page, 'Thử lại').click();
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(235_000));
  const clear500 = await failed(500, thirtyDayStart);
  const serverError = page.waitForResponse(response => onRange(thirtyDayStart)(new URL(response.url())) && response.status() === 500,
    { timeout: 18_000 });
  await button(page, '30 ngày').click();
  await serverError;
  await expect(page.getByRole('alert')).toContainText('qa-report');
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText('—');
  await clear500();
  const refresh = page.waitForResponse(response => response.url().endsWith('/auth/refresh'));
  await failed(401, thirtyDayStart, true);
  await button(page, 'Thử lại').click();
  expect((await refresh).status()).toBe(200);
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(235_000));

  await page.context().setOffline(true);
  await button(page, 'Tháng này').click();
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText('—');
  await page.context().setOffline(false);
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(235_000));

  let release = () => {};
  let captured = () => {};
  const waiting = new Promise<void>(resolve => { captured = resolve; });
  const gate = new Promise<void>(resolve => { release = resolve; });
  await page.route(url => revenue(url) && url.searchParams.get('paymentMethod') === 'CASH', async route => {
    const result = await route.fetch();
    captured();
    await gate;
    await route.fulfill({ response: result }).catch(() => {});
  }, { times: 1 });
  try {
    const method = page.getByLabel('Phương thức thanh toán', { exact: true });
    await method.selectOption('CASH');
    await waiting;
    await method.selectOption('BANK_TRANSFER');
    await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(100_000));
  } finally { release(); }
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(100_000));

  const weekStart = new Date(Date.parse(businessDay + 'T00:00:00Z') - 6 * 86_400_000).toISOString().slice(0, 10);
  const timeoutRange = onRange(weekStart);
  let resumeRequests = () => {};
  const stalled = new Promise<void>(resolve => { resumeRequests = resolve; });
  await page.route(timeoutRange, async route => {
    await stalled;
    await route.continue().catch(() => {});
  });
  try {
    await button(page, '7 ngày').click();
    await expect(page.getByRole('alert')).toContainText('Yêu cầu hết thời gian chờ', { timeout: 25_000 });
    await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText('—');
  } finally {
    resumeRequests();
    await page.unroute(timeoutRange);
  }
  await button(page, 'Thử lại').click();
  await expect(kpi(page, 'Tổng Doanh Thu Hợp Lệ')).toHaveText(money(100_000));
});

test('cash checkout on another device updates the dashboard and the server report', async ({ page, browser }) => {
  const peer = await browser.newContext({ baseURL: frontend });
  try {
    const dashboard = await peer.newPage();
    await signIn(dashboard, peerAdmin);
    await expect(kpi(dashboard, 'Doanh Thu Hôm Nay')).toHaveText(money(235_000));
    const templates = await admin.get('/shift-templates');
    await admin.write('/shifts/open', { templateId: templates[0].id, openingCash: 0 });
    const product = await admin.write('/products', {
      code: 'QA7E-LIVE', name: 'Thanh toán trực tiếp 7E', category: 'COFFEE', price: 25_000, trackInventory: false,
    });
    const order = (await admin.write('/orders', { items: [{ productId: product.id, quantity: 1 }] })).order;
    await signIn(page);
    await page.goto('/pos?order=' + order.id);
    await page.getByLabel('Tiền khách đưa').fill('25000');
    await button(page, 'Thanh Toán & In Hóa Đơn').click();
    await expect(page.getByRole('dialog', { name: 'Hóa Đơn Thanh Toán Cafe Poker' })).toContainText(money(25_000));
    await dashboard.reload();
    await expect(kpi(dashboard, 'Doanh Thu Hôm Nay')).toHaveText(money(260_000));
    const report = await admin.get('/reports/revenue');
    expect(report).toMatchObject({ netRevenue: 260_000, cashRevenue: 160_000, paidOrderCount: 4 });
  } finally { await peer.close(); }
});
