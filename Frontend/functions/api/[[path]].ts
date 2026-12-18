interface ProxyEnvironment {
  API_ORIGIN: string;
  PROXY_SHARED_SECRET: string;
}

/** Cloudflare supplies CF-Connecting-IP at its trusted edge. Spring accepts it only under our signature. */
export async function onRequest({request,env}:{request:Request;env:ProxyEnvironment}):Promise<Response> {
  const incoming=new URL(request.url);
  if (!incoming.pathname.startsWith('/api/v1/')) return new Response('Not found',{status:404});
  let origin:URL;
  try { origin=new URL(env.API_ORIGIN); } catch { return new Response('Service unavailable',{status:503}); }
  if (origin.protocol!=='https:' || !origin.hostname.endsWith('.run.app') || origin.username || origin.password ||
      (origin.port && origin.port!=='443') || origin.pathname!=='/' || origin.search || origin.hash ||
      !env.PROXY_SHARED_SECRET || env.PROXY_SHARED_SECRET.length<32) return new Response('Service unavailable',{status:503});
  const client=request.headers.get('CF-Connecting-IP');
  if (!client || !/^[0-9a-fA-F:.]+$/.test(client)) return new Response('Forbidden',{status:403});
  const timestamp=String(Math.floor(Date.now()/1000));
  const path=incoming.pathname+incoming.search;
  const key=await crypto.subtle.importKey('raw',new TextEncoder().encode(env.PROXY_SHARED_SECRET),
    {name:'HMAC',hash:'SHA-256'},false,['sign']);
  const payload=[timestamp,request.method,path,client].join('\n');
  const signature=await crypto.subtle.sign('HMAC',key,new TextEncoder().encode(payload));
  const headers=new Headers(request.headers);
  for(const name of [...headers.keys()]) {
    if (/^(host|connection|forwarded|x-forwarded-.*|cf-connecting-ip|x-pj-proxy-.*|x-pj-client-ip)$/i.test(name)) headers.delete(name);
  }
  headers.set('X-PJ-Proxy-Timestamp',timestamp);
  headers.set('X-PJ-Proxy-Signature',Array.from(new Uint8Array(signature),b=>b.toString(16).padStart(2,'0')).join(''));
  headers.set('X-PJ-Client-IP',client);
  try {
    const response=await fetch(new URL(path,origin),{
      method:request.method,headers,body:['GET','HEAD'].includes(request.method)?undefined:request.body,
      redirect:'manual',cache:'no-store',
    });
    const outgoing=new Headers(response.headers);
    outgoing.set('Cache-Control','no-store');
    outgoing.set('Strict-Transport-Security','max-age=31536000; includeSubDomains');
    outgoing.set('X-Content-Type-Options','nosniff');
    return new Response(response.body,{status:response.status,statusText:response.statusText,headers:outgoing});
  } catch { return new Response('Service unavailable',{status:502,headers:{'Cache-Control':'no-store'}}); }
}
