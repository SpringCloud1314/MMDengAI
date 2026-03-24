export type SyncAccount = {
  email: string;
  password?: string;
  status?: string;
  createdAt?: string;
};

export type SyncImportResult = {
  imported: number;
  skipped: number;
  conflicts: number;
};

export type SyncImportLog = {
  id: number;
  imported: number;
  skipped: number;
  conflicts: number;
  requestedEmails?: string | null;
  importAll: boolean;
  createdAt?: string | null;
};

export type SyncTokenResponse = {
  accountId: number;
  email: string;
  accessToken: string;
  expiresAt?: string | null;
  refreshed: boolean;
};

import { request } from './http';

const BASE = '/api/sync';

async function getData<T>(path: string, options: RequestInit = {}): Promise<T> {
  const result = await request<T>(`${BASE}${path}`, options);
  return result.data as T;
}

export function fetchSyncAccounts(): Promise<SyncAccount[]> {
  return getData<SyncAccount[]>('/accounts');
}

export function importSyncAccounts(payload: { importAll?: boolean; emails?: string[] }): Promise<SyncImportResult> {
  return getData<SyncImportResult>('/import', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function fetchImportLogs(limit = 20): Promise<SyncImportLog[]> {
  return getData<SyncImportLog[]>(`/import/logs?limit=${limit}`);
}

export function fetchSyncToken(forceRefresh = false): Promise<SyncTokenResponse> {
  return getData<SyncTokenResponse>('/token', {
    method: 'POST',
    body: JSON.stringify({ forceRefresh }),
  });
}
