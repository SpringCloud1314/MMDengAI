import { request } from './http';
import type { UserQuota } from '../types/quota';

const BASE_URL = '/api/quota';

export async function getCurrentQuota(): Promise<UserQuota> {
  const data = await request<UserQuota>(`${BASE_URL}/current`);
  return data.data;
}
