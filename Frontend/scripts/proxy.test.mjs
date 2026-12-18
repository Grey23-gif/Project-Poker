import test from 'node:test';
import assert from 'node:assert/strict';
import {createHmac,randomUUID} from 'node:crypto';
import {onRequest} from '../functions/api/[[path]].ts';

test('Pages proxy signs a fixed upstream, preserves POST, CSV/cookies/status and never retries',async()=>{
  const secret=randomUUID();
  const original=globalThis.fetch;
  let calls=0;
  globalThis.fetch=async (url,init)=>{
    calls++;
    assert.equal(String(url),'https://service-example.run.app/api/v1/orders?q=tea');
    assert.equal(init.method,'POST');
    assert.equal(init.redirect,'manual');
    assert.equal(init.cache,'no-store');
    assert.equal(init.headers.get('Authorization'),'Bearer test-only');
    assert.equal(init.headers.get('Cookie'),'session=test-only');
    assert.equal(init.headers.get('X-CSRF-TOKEN'),'csrf-test-only');
    assert.equal(init.headers.get('X-Forwarded-For'),null);
    const timestamp=init.headers.get('X-PJ-Proxy-Timestamp');
    assert.equal(init.headers.get('X-PJ-Proxy-Signature'),createHmac('sha256',secret)
      .update([timestamp,'POST','/api/v1/orders?q=tea','203.0.113.8'].join('\n')).digest('hex'));
    assert.deepEqual(JSON.parse(await new Response(init.body).text()),{test:true});
    return new Response('\uFEFFa,b\r\n',{status:409,headers:{
      'Content-Type':'text/csv','Content-Disposition':'attachment; filename="test.csv"',
      'Set-Cookie':'refresh=test-only; HttpOnly; Secure; Path=/',
    }});
  };
  try {
    const response=await onRequest({env:{API_ORIGIN:'https://service-example.run.app',PROXY_SHARED_SECRET:secret},
      request:new Request('https://example.pages.dev/api/v1/orders?q=tea',{method:'POST',body:'{"test":true}',
        headers:{Authorization:'Bearer test-only',Cookie:'session=test-only','X-CSRF-TOKEN':'csrf-test-only',
          'CF-Connecting-IP':'203.0.113.8','X-Forwarded-For':'spoof'}})});
    assert.equal(response.status,409);
    assert.equal(response.headers.get('Cache-Control'),'no-store');
    assert.match(response.headers.get('Strict-Transport-Security'),/max-age=31536000/);
    assert.equal(response.headers.get('X-Content-Type-Options'),'nosniff');
    assert.match(response.headers.get('Set-Cookie'),/HttpOnly/);
    assert.match(response.headers.get('Content-Disposition'),/test.csv/);
    assert.deepEqual([...new Uint8Array(await response.arrayBuffer())].slice(0,3),[239,187,191]);
    assert.equal(calls,1);
  } finally {globalThis.fetch=original;}
});

test('Pages proxy rejects arbitrary upstreams, missing edge IP and paths outside API',async()=>{
  const env={API_ORIGIN:'http://169.254.169.254/',PROXY_SHARED_SECRET:randomUUID()};
  assert.equal((await onRequest({env,request:new Request('https://example.pages.dev/api/v1/users')})).status,503);
  env.API_ORIGIN='https://service-example.run.app';
  assert.equal((await onRequest({env,request:new Request('https://example.pages.dev/api/v1/users')})).status,403);
  assert.equal((await onRequest({env,request:new Request('https://example.pages.dev/')})).status,404);
});
