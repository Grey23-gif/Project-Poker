import { chromium, expect } from '@playwright/test';
import { preview } from 'vite';
import { mkdir, writeFile } from 'node:fs/promises';
import { randomUUID } from 'node:crypto';

const stage = process.argv[2];
if (!['before', 'after','interaction'].includes(stage) || !/^pj7qa[a-f0-9]{8}$/.test(process.env.COMPOSE_PROJECT_NAME || '')) {
  throw new Error('Run verify-quality.ps1 against a fresh QA database');
}
const folder = '../Backend/.local/7f-visual/' + stage;
await mkdir(folder, { recursive: true });
const baseURL = 'http://127.0.0.1:15191';
const server = await preview({ build: { outDir: stage === 'before' ? '../Backend/.local/7f-baseline-dist' : 'dist' },
  preview: { host: '127.0.0.1', port: 15191, strictPort: true } });
const browser = await chromium.launch({ channel: 'chrome' });
const rows = [];
try {
  const context = await browser.newContext({ baseURL, timezoneId: 'Asia/Ho_Chi_Minh', reducedMotion: 'reduce' });
  const playerContext = await browser.newContext({ baseURL, timezoneId: 'Asia/Ho_Chi_Minh', reducedMotion: 'reduce' });
  const page = await context.newPage();
  const player = await playerContext.newPage();
  const password = randomUUID();
  const api = context.request;
  const csrf = await (await api.get('/api/v1/auth/csrf')).json();
  const auth = await api.post('/api/v1/auth/login', { headers: { [csrf.headerName]: csrf.token }, data: {
    username: process.env.BOOTSTRAP_USERNAME, password: process.env.BOOTSTRAP_PASSWORD
  } });
  const headers = { Authorization: 'Bearer ' + (await auth.json()).accessToken };
  async function post(path, data) {
    const response = await api.post('/api/v1' + path, { headers, data });
    if (!response.ok()) throw new Error(path + ' ' + response.status());
    return response.json();
  }
  await post('/users', { username: 'visualplayer', password, fullName: 'QA Player', email: 'player@example.test', phone: '', role: 'PLAYER' });
  await post('/products', {code:'VISUAL', name:'QA Coffee', category:'COFFEE', price:35000, trackInventory:false});
  const shifts = await (await api.get('/api/v1/shift-templates',{headers})).json();
  await post('/shifts/open', {templateId:shifts[0].id, openingCash:100000});
  const template = await post('/tournament-templates',{code:'VISUAL',name:'QA Tournament',configuration:{buyInPoints:100,maxPlayers:9,structure:{
    startingChips:10000,rebuyLimit:1,lateRegistrationLevel:1,buyInCloseBreakId:'br',stages:[
      {id:'level1',stageType:'LEVEL',level:1,durationMinutes:20,smallBlind:50,bigBlind:100,ante:0},
      {id:'br',stageType:'BREAK',durationMinutes:5,smallBlind:0,bigBlind:0,ante:0,label:'Break'}
    ]},prizeConfiguration:{guaranteedPoints:100,entriesThreshold:5,additionalPointsPerEntry:10,positions:[{place:1,percentage:100}]}}});
  const tour = await post('/tournaments',{templateId:template.id});
  const button = (tab,name) => tab.getByRole('button',{name,exact:true});
  await player.goto('/login');
  await player.getByLabel('Tên đăng nhập').fill('visualplayer');
  await player.locator('input[type=password]').fill(password);
  await player.locator('button[type=submit]').click();
  await expect(player).not.toHaveURL(/login$/);
  await page.goto('/pos');
  await button(page,'Thêm QA Coffee vào đơn hàng').click();
  await expect(page).toHaveURL(/order=/);
  const orderPath = new URL(page.url()).search;
  await button(page,'Chuyển khoản').click();
  await button(page,'Tạo yêu cầu chuyển khoản').click();
  await expect(page.getByText('Chờ xác nhận chuyển khoản',{exact:true})).toBeVisible();
  const clock = '/tours/clock/' + tour.session.id + '?view=clock';
  const screens = [
    ['dashboard','/'],['accounts','/accounts'],['permissions','/permissions'],['players','/accounts',['Hồ sơ hội viên']],
    ['products','/pos',['Quản lý món và kho']],['inventory','/pos',['Quản lý món và kho','Tồn kho']],
    ['pos','/pos'],['shift','/shifts'],['payment','/pos'+orderPath,['Xem chuyển khoản']],['tournaments','/tours'],
    ['clock',clock],['leaderboard','/leaderboard'],['points','/points'],['reports','/reports'],['player','/player/portal'],['login','/login']
  ];
  for (const [width,height] of [[1920,1080],[1366,768],[768,1024],[390,844]]) {
    const guest = await browser.newContext({baseURL,viewport:{width,height},reducedMotion:'reduce'});
    const login = await guest.newPage();
    for (const [name,path,buttons=[]] of screens) {
      if(stage==='interaction' && !['payment','dashboard','login'].includes(name)) continue;
      const tab = name==='login' ? login : name==='player' ? player : page;
      await tab.setViewportSize({width,height});
      await tab.addInitScript(() => {
        const NativeDate = Date;
        window.Date = class extends NativeDate {
          constructor(...args) { super(...(args.length ? args : ['2026-11-27T05:00:00Z'])); }
        };
      });
      const start = performance.now();
      await tab.goto(path);
      await tab.locator(name==='login' ? 'input[type=password]' : '#main-content').waitFor();
      await expect(tab).toHaveURL(url=>url.pathname===new URL(path,baseURL).pathname);
      for (const label of buttons) await button(tab,label).click();
      await tab.waitForLoadState('networkidle');
      await tab.evaluate(()=>document.fonts.ready);
      const metrics = await tab.evaluate(()=>({
        overflow:document.documentElement.scrollWidth-innerWidth,
        overflowElements:document.documentElement.scrollWidth>innerWidth ? [...document.querySelectorAll('main *')].filter(el=>el.getBoundingClientRect().right>innerWidth+0.5).slice(0,12).map(el=>[el.tagName,el.getAttribute('class')?.slice(0,90)]) : [],
        transfer:performance.getEntriesByType('resource').reduce((sum,r)=>sum+r.transferSize,0),
        api:performance.getEntriesByType('resource').filter(r=>new URL(r.name).pathname.startsWith('/api/')).length,
        loadMs:Math.round(performance.getEntriesByType('navigation')[0].loadEventEnd)
      }));
      rows.push({name,width,...metrics,readyMs:Math.round(performance.now()-start)});
      if (stage!=='before' && metrics.overflow>0) throw new Error(name+' overflow at '+width+'px');
      await tab.screenshot({path:folder+'/'+width+'-'+name+'.png',animations:'disabled',caret:'hide'});
      if (stage!=='before' && name==='payment') {
        const dialog=tab.getByRole('dialog');
        await expect(dialog).toBeVisible();
        await tab.keyboard.press('Tab');
        if (!await dialog.evaluate(el=>el.contains(document.activeElement))) throw new Error('Payment modal lost keyboard focus');
        await tab.keyboard.press('Escape');
        await expect(dialog).not.toBeVisible();
      }
      if (stage!=='before' && name==='dashboard' && width<1024) {
        const menu=button(tab,'Mở điều hướng');
        await menu.focus();
        await tab.keyboard.press('Enter');
        await tab.keyboard.press('Escape');
        await expect(menu).toBeFocused();
      }
      if (stage!=='before' && name==='login') {
        const username=tab.getByLabel('Tên đăng nhập');
        await username.focus();
        await tab.keyboard.press('Tab');
        await expect(tab.locator('input[type=password]')).toBeFocused();
      }
    }
    if (width>=1366) {
      await page.goto('/');
      const link=page.locator('a[href="/reports"]:visible').first();
      await link.waitFor();
      await page.waitForLoadState('networkidle');
      const start=performance.now();
      await link.click();
      await page.getByRole('navigation',{name:'Nhóm báo cáo'}).waitFor();
      await page.waitForLoadState('networkidle');
      rows.push({name:'dashboard-to-reports',width,readyMs:Math.round(performance.now()-start)});
    }
    await guest.close();
  }
} finally {
  await writeFile(folder+'/metrics.json', JSON.stringify(rows,null,2));
  await browser.close();
  await new Promise(resolve=>server.httpServer.close(resolve));
}
