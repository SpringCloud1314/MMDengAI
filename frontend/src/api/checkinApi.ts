import { request } from './http';

const BASE_URL = '/api/checkin';

export interface CheckinResult {
  checkedIn: boolean;
  bonus: number;
  balance?: number;
  maxCount?: number;
  remainingCount?: number;
}

export async function checkin(): Promise<CheckinResult> {
  const data = await request<CheckinResult>(BASE_URL, { method: 'POST' });
  return data.data;
}
