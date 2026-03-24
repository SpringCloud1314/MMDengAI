import { clearAuthToken, getAuthToken } from '../auth';
import type { Result } from '../types/index';

function buildHeaders(options?: RequestInit): Headers {
  const headers = new Headers(options?.headers || {});
  const token = getAuthToken();
  if (token) {
    headers.set('Authorization', `Bearer ${token}`);
  }
  if (!headers.has('Content-Type') && !(options?.body instanceof FormData)) {
    headers.set('Content-Type', 'application/json');
  }
  return headers;
}

export async function request<T>(url: string, options?: RequestInit): Promise<Result<T>> {
  const resp = await fetch(url, {
    ...options,
    headers: buildHeaders(options),
  });

  if (resp.status === 401) {
    clearAuthToken();
    window.location.href = '/login';
    throw new Error('未登录');
  }

  const data: Result<T> = await resp.json();
  if (data.code !== 200) {
    throw new Error(data.message || '请求失败');
  }
  return data;
}

export function authHeaders(): Record<string, string> {
  const token = getAuthToken();
  return token ? { Authorization: `Bearer ${token}` } : {};
}
