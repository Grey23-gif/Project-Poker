import {chromium,expect} from '@playwright/test';
import {readFile,writeFile} from 'node:fs/promises';
import {resolve} from 'node:path';
const directory=process.env.QA_OUTPUT_DIR;
if(!/^pj8qa[0-9a-f]{8}$/.test(process.env.COMPOSE_PROJECT_NAME??''))throw Error('Isolated QA required');
const evidence=JSON.parse(await readFile(resolve(directory,'production-smoke.json'),'utf8'));
const browser=await chromium.launch({channel:'chrome'});
const context=await browser.newContext({baseURL:'https://localhost:15200',ignoreHTTPSErrors:true});
const problems=[],checks=[];
try{
 const page=await context.newPage();
 page.on('pageerror',error=>problems.push(error.message));
 page.on('console',message=>{if(/Content Security Policy|violates.*directive/i.test(message.text()))problems.push(message.text());});
 const response=await page.goto('/login');
 expect(response.headers()['content-security-policy']).toContain("script-src 'self'");
 expect(response.headers()['strict-transport-security']).toContain('max-age=31536000');
 await page.getByLabel('Tên đăng nhập').fill('phase8admin');
 await page.locator('input[type=password]').fill(process.env.QA_PASSWORD);
 await page.locator('button[type=submit]').click();
 await expect(page).toHaveURL('https://localhost:15200/');
 for(const path of ['/accounts','/pos','/tours','/reports','/profile','/tours/clock/'+evidence.fixture.sessionId+'?view=clock']){
  await page.goto(path);await expect(page.locator('#main-content')).toBeVisible();
  await page.reload();await expect(page.locator('#main-content')).toBeVisible();checks.push(path);
 }
 await page.waitForTimeout(1000);
 expect(problems).toEqual([]);
 await writeFile(resolve(directory,'production-ui-headers.json'),JSON.stringify({checks,cspErrors:problems},null,2));
 console.log('Production static headers/CSP: login and six deep links passed');
}finally{await context.close();await browser.close();}
