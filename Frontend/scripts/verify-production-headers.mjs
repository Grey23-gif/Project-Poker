import {readFile} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import assert from 'node:assert/strict';
const html=(await readFile('dist/index.html','utf8')).replace(/\r\n?/g,'\n');
const policy=await readFile('dist/_headers','utf8');
assert.ok(policy.includes("script-src 'self'"));
assert.ok(!/script-src[^;]*'unsafe-inline'/.test(policy),'Inline scripts must be authorized by exact hashes');
let count=0;
for(const match of html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/gi)){
 if(/\bsrc\s*=/.test(match[1]))continue;
 const hash=createHash('sha256').update(match[2]).digest('base64');
 assert.ok(policy.includes("'sha256-"+hash+"'"),'CSP hash must match the exact pre-render theme script');count++;
}
console.log('Static CSP verified against '+count+' inline script(s) in the production HTML');
