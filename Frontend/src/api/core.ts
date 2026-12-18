import { useEffect, useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { api, ApiError, queryClient } from './client';
import { useAuthStore } from '../stores/authStore';

export interface Page<T> { items: T[]; page: number; size: number; totalElements: number }
export function useDebounce(value: string) {
  const [q, setQ] = useState(value);
  useEffect(() => { const timer = setTimeout(() => setQ(value.trim()), 250); return () => clearTimeout(timer); }, [value]);
  return q;
}
export function useRead<T>(path: string, filters: Record<string, string> = {}, enabled = true,
  interval?: number | ((data: T | undefined) => number | false)) {
  const user = useAuthStore(state => state.currentUser);
  const search = new URLSearchParams(Object.entries(filters).filter(([, v]) => v !== ''));
  return useQuery<T>({ queryKey: ['core', user?.id, path, filters], enabled: !!user && enabled,
    refetchInterval: typeof interval === 'function' ? query => interval(query.state.data) : interval,
    queryFn: ({ signal }) => api<T>(path + (search.size ? '?' + search : ''), { signal }) });
}
export interface Write { path: string; method: 'POST' | 'PATCH' | 'DELETE' | 'PUT'; body?: object; key?: string }
export function useWrite<T = void>(resources: string[], refreshOnConflict = false,
  reportsForWrite?: (write: Write, result: T) => readonly string[]) {
  const userId = useAuthStore(state => state.currentUser?.id);
  const invalidate = () => queryClient.invalidateQueries({ predicate: ({queryKey}) =>
      queryKey[0] === 'core' && queryKey[1] === userId && resources.some(resource =>
        queryKey[2] === resource || String(queryKey[2]).startsWith(resource + '/')) });
  return useMutation({
    mutationFn: ({ path, method, body, key }: Write) => api<T>(path, {
      method, body: body === undefined ? undefined : JSON.stringify(body),
      headers: key ? { 'Idempotency-Key': key } : undefined,
    }),
    onSuccess: (result, write) => {
      const reports = reportsForWrite?.(write, result);
      if (!reports?.length) return invalidate();
      return Promise.all([
        invalidate(),
        queryClient.invalidateQueries({ predicate: ({ queryKey }) =>
          queryKey[0] === 'reports' && queryKey[1] === userId && reports.includes(String(queryKey[2])) }),
      ]);
    },
    onError: error => {
      if (refreshOnConflict && error instanceof ApiError && error.status === 409) return invalidate();
    },
  });
}
