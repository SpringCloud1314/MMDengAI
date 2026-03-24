import { request } from './http';
import type { ProxyTestResponse, UserConfigDTO } from '../types/config';

const BASE_URL = '/api/config';

export async function getCurrentConfig(): Promise<UserConfigDTO> {
  const result = await request<UserConfigDTO>(`${BASE_URL}/current`);
  return result.data;
}

export async function saveConfig(config: UserConfigDTO): Promise<void> {
  await request<void>(`${BASE_URL}/save`, {
    method: 'POST',
    body: JSON.stringify(config),
  });
}

export async function resetConfig(): Promise<void> {
  await request<void>(`${BASE_URL}/reset`, {
    method: 'DELETE',
  });
}

export async function testProxy(proxyUrl: string): Promise<ProxyTestResponse> {
  const result = await request<ProxyTestResponse>(`${BASE_URL}/test-proxy`, {
    method: 'POST',
    body: JSON.stringify({ proxyUrl }),
  });
  return result.data;
}
