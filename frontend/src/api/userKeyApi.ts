import type { Result } from '../types/index';
import { authHeaders, request } from './http';
import { clearAuthToken } from '../auth';
import type { KeyErrorStatus, KeyValidateResponse } from '../types/quota';

const BASE_URL = '/api/key';

export async function getErrorStatus(): Promise<KeyErrorStatus> {
  const data = await request<KeyErrorStatus>(`${BASE_URL}/error-status`);
  return data.data;
}

export async function validateUserKey(keyValue: string): Promise<KeyValidateResponse> {
  const resp = await fetch(`${BASE_URL}/validate`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...authHeaders() },
    body: JSON.stringify({ keyValue }),
  });
  if (resp.status === 401) {
    clearAuthToken();
    window.location.href = '/login';
    throw new Error('未登录');
  }
  const data: Result<KeyValidateResponse> = await resp.json();
  // 423是被封禁或锁定的特殊返回码
  if (data.code !== 200) {
    const error: any = new Error(data.message);
    error.code = data.code;
    throw error;
  }
  return data.data;
}
