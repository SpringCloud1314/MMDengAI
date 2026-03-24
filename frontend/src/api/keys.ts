import { request } from './http';
import type { PageResult, ActivationKey, KeyStats, KeyGenerateRequest } from '../types';

const BASE_URL = '/api/admin/keys';

/** 批量生成 Key */
export async function generateKeys(req: KeyGenerateRequest): Promise<ActivationKey[]> {
  const result = await request<ActivationKey[]>(`${BASE_URL}/generate`, {
    method: 'POST',
    body: JSON.stringify(req),
  });
  return result.data;
}

/** 分页查询 Key 列表 */
export async function listKeys(
  pageNum: number = 1,
  pageSize: number = 10,
  status?: number
): Promise<PageResult<ActivationKey>> {
  const params = new URLSearchParams({
    pageNum: String(pageNum),
    pageSize: String(pageSize),
  });
  if (status !== undefined && status !== -1) {
    params.append('status', String(status));
  }
  const result = await request<PageResult<ActivationKey>>(`${BASE_URL}/list?${params}`);
  return result.data;
}

/** 废弃 Key */
export async function revokeKey(id: number): Promise<void> {
  await request<void>(`${BASE_URL}/${id}/revoke`, { method: 'PUT' });
}

/** Key 统计 */
export async function getKeyStats(): Promise<KeyStats> {
  const result = await request<KeyStats>(`${BASE_URL}/stats`);
  return result.data;
}
