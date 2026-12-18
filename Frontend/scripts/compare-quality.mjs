import { readFile, readdir, writeFile } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';

// Use the PNG decoder shipped with the locked Playwright test runner.
const require = createRequire(import.meta.url);
const { PNG } = require(join(dirname(require.resolve('playwright-core/package.json')), 'lib/utilsBundle.js'));
const root = '../Backend/.local/7f-visual';
const cases = (await readdir(root+'/before')).filter(f=>f.endsWith('.png')).sort();
if (cases.length!==64) throw new Error('Expected 16 screens across four viewports');
const findings = [];
for (const file of cases) {
  const [a,b] = await Promise.all(['before','after'].map(async stage=>PNG.sync.read(await readFile(root+'/'+stage+'/'+file))));
  if (a.width!==b.width || a.height!==b.height) throw new Error(file+' viewport mismatch');
  let pixels=0, left=a.width, right=0, top=a.height, bottom=0;
  for(let y=0;y<a.height;y++) for(let x=0;x<a.width;x++) {
    const i=(y*a.width+x)*4;
    if([0,1,2].every(channel=>Math.abs(a.data[i+channel]-b.data[i+channel])<=24)) continue;
    pixels++;
    left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);
  }
  findings.push({file,pixels,total:a.width*a.height,bounds:pixels?[left,top,right,bottom]:null});
}
await writeFile(root+'/comparison.json',JSON.stringify(findings,null,2));
console.log(findings.filter(f=>f.pixels).length+' of '+cases.length+' pairs require review. See comparison.json.');
// Backend-generated identifiers/times and the two reviewed mobile differences
// are examined from the saved regions. Stable screens may not drift silently.
const unexpected=findings.filter(({file,pixels})=>pixels &&
  !/^\d+-(clock|player|players|shift)\.png$/.test(file) &&
  !['390-reports.png','390-payment.png'].includes(file));
// Only this exact reviewed pair has the 145-pixel text rasterization difference.
for (const {file} of unexpected) {
  const hash = createHash('sha256');
  for (const stage of ['before','after']) hash.update(await readFile(root+'/'+stage+'/'+file));
  if (file !== '1366-login.png' || hash.digest('hex') !== 'ac1883bb06a8ac5bb2211b251903c97e4dc27e7d66971a7b80bed1de38c18366') {
    throw new Error('Unexpected visual difference: '+file);
  }
}
