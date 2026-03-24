import { request } from './http';
import type { DefaultMailPoolConfig, DefaultMailPoolConfigSaveRequest } from '../types/defaultMailPool';

const BASE_URL = '/api/admin/default-mail-configs';

export async function listDefaultMailConfigs(): Promise<DefaultMailPoolConfig[]> {
  const result = await request<DefaultMailPoolConfig[]>(BASE_URL);
  return result.data || [];
}

export async function createDefaultMailConfig(payload: DefaultMailPoolConfigSaveRequest): Promise<DefaultMailPoolConfig> {
  const result = await request<DefaultMailPoolConfig>(BASE_URL, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
  return result.data;
}

export async function updateDefaultMailConfig(id: number, payload: DefaultMailPoolConfigSaveRequest): Promise<DefaultMailPoolConfig> {
  const result = await request<DefaultMailPoolConfig>(`${BASE_URL}/${id}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
  return result.data;
}

export async function updateDefaultMailConfigStatus(id: number, enabled: boolean): Promise<void> {
  await request<void>(`${BASE_URL}/${id}/status`, {
    method: 'PUT',
    body: JSON.stringify({ enabled }),
  });
}

export async function deleteDefaultMailConfig(id: number): Promise<void> {
  await request<void>(`${BASE_URL}/${id}`, {
    method: 'DELETE',
  });
}
