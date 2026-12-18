import { QueryClient } from '@tanstack/react-query';

export const queryClient = new QueryClient({
  defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
});

const base = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '');
let access = '';
let generation = 0;
let pending: Promise<void> | undefined;
const channel = new BroadcastChannel('pj-poker-session');
const events = new EventTarget();

// Used only to prevent an in-flight request from being replayed under a different account.
// Spring validates the JWT and authorizes every request.
function subject(token: string): string {
  const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
  return JSON.parse(atob(payload)).sub;
}

function invalidate() {
  generation++;
  access = '';
  queryClient.clear();
  events.dispatchEvent(new Event('ended'));
}
channel.onmessage = ({ data }) => {
  if (data === 'ended' || data === 'changed') invalidate();
};
export function onSessionEnd(callback: () => void) {
  events.addEventListener('ended', callback);
  return () => events.removeEventListener('ended', callback);
}

export class ApiError extends Error {
  constructor(readonly status: number, message: string, readonly requestId: string,
    readonly fields: Record<string, string> = {}, readonly code?: string) { super(message); }
  override toString() {
    const details = Object.entries(this.fields || {}).map(([field, reason]) => field + ': ' + reason);
    return [this.status || undefined, this.message, ...details].filter(Boolean).join(' · ');
  }
}

async function send<T>(path: string, init: RequestInit = {}, bearer = '',
  decode: (response: Response) => Promise<T> = response => response.json()): Promise<T> {
  if (!path.startsWith('/') || path.startsWith('//')) throw new Error('Invalid API path');
  const headers = new Headers(init.headers);
  const id = crypto.randomUUID();
  headers.set('X-Request-ID', id);
  if (init.body) headers.set('Content-Type', 'application/json');
  if (bearer) headers.set('Authorization', 'Bearer ' + bearer);
  const timeout = AbortSignal.timeout(15000);
  const signal = init.signal ? AbortSignal.any([init.signal, timeout]) : timeout;
  try {
    const response = await fetch(base + path, { ...init, headers, signal, credentials: 'include', redirect: 'error', cache: 'no-store' });
    if (!response.ok) {
      const body = await response.json().catch(() => ({}));
      throw new ApiError(response.status, body.message || response.statusText,
        body.requestId || id, body.fields, body.code);
    }
    return response.status === 204 ? undefined as T : await decode(response);
  } catch (error) {
    if (error instanceof ApiError || init.signal?.aborted) throw error;
    throw new ApiError(0, timeout.aborted ? 'Yêu cầu hết thời gian chờ' : 'Không thể kết nối máy chủ', id);
  }
}

async function cookiePost<T>(path: string, body?: object) {
  const csrf = await send<{ headerName: string; token: string }>('/auth/csrf');
  return send<T>(path, { method: 'POST', headers: { [csrf.headerName]: csrf.token }, body: JSON.stringify(body) });
}

// All tabs share one rotating HttpOnly cookie. Hold this lock until Set-Cookie has been processed.
function sessionLock<T>(operation: () => Promise<T>) {
  if (!navigator.locks) {
    return Promise.reject(new Error('Trình duyệt cần hỗ trợ Web Locks qua HTTPS hoặc localhost để đăng nhập an toàn.'));
  }
  return navigator.locks.request('pj-poker-auth-cookie', operation);
}
export async function login(username: string, password: string) {
  await sessionLock(async () => {
    const result = await cookiePost<{ accessToken: string }>('/auth/login', { username, password });
    invalidate();
    access = result.accessToken;
    channel.postMessage('changed');
  });
}
export function refresh() {
  if (!pending) {
    const started = generation;
    pending = sessionLock(async () => {
      if (started !== generation) throw new Error('Phiên đăng nhập đã thay đổi');
      try {
        const result = await cookiePost<{ accessToken: string }>('/auth/refresh');
        if (started !== generation) throw new Error('Phiên đăng nhập đã thay đổi');
        if (access && subject(access) !== subject(result.accessToken)) {
          invalidate();
          throw new Error('Tài khoản đã thay đổi');
        }
        access = result.accessToken;
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) invalidate();
        throw error;
      }
    }).finally(() => { pending = undefined; });
  }
  return pending;
}
async function authenticatedRequest<T>(path: string, init?: RequestInit,
  decode?: (response: Response) => Promise<T>): Promise<T> {
  const started = generation;
  const sent = access;
  if (!sent) throw new ApiError(401, 'Cần đăng nhập', '');
  try {
    const result = await send<T>(path, init, sent, decode);
    if (generation !== started) throw new Error('Phiên đăng nhập đã thay đổi');
    return result;
  } catch (error) {
    if (!(error instanceof ApiError) || error.status !== 401 || started !== generation) throw error;
    if (access === sent) await refresh();
    if (started !== generation) throw error;
    try {
      const result = await send<T>(path, init, access, decode);
      if (generation !== started) throw error;
      return result;
    } catch (retryError) {
      if (generation === started && retryError instanceof ApiError && retryError.status === 401) invalidate();
      throw retryError;
    }
  }
}
export function api<T>(path: string, init?: RequestInit): Promise<T> {
  return authenticatedRequest<T>(path, init);
}

export function apiCsv(path: string, signal: AbortSignal) {
  return authenticatedRequest(path, { signal, headers: { Accept: 'text/csv, application/json' } }, async response => {
    if (!/^text\/csv(?:;|$)/i.test(response.headers.get('Content-Type') || '')) {
      throw new ApiError(response.status, 'Máy chủ chưa trả về tệp CSV.', response.headers.get('X-Request-ID') || '');
    }
    return { blob: await response.blob(), disposition: response.headers.get('Content-Disposition') };
  });
}
export async function endSession(action: 'logout' | 'logout-all' | 'change-password', body?: object) {
  // Refresh bearer before acquiring the cookie lock to avoid recursive locking.
  if (action !== 'logout') await refresh();
  await sessionLock(async () => {
    if (action === 'logout') await cookiePost('/auth/logout');
    else await send('/auth/' + action, { method: 'POST', body: JSON.stringify(body) }, access);
    invalidate();
    channel.postMessage('ended');
  });
}
