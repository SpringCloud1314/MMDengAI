import { request } from './http';
import type { WalletSummary } from '../types/wallet';

const BASE_URL = '/api/wallet';

export async function getWalletSummary(): Promise<WalletSummary> {
  const result = await request<WalletSummary>(`${BASE_URL}/summary`);
  return result.data as WalletSummary;
}

export async function redeemWalletKey(keyValue: string): Promise<WalletSummary> {
  const result = await request<WalletSummary>(`${BASE_URL}/redeem-key`, {
    method: 'POST',
    body: JSON.stringify({ keyValue }),
  });
  return result.data as WalletSummary;
}
