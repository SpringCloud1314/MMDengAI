import { authHeaders, request } from './http';
import type { AccountHistoryItem, AccountPoolEnterResult, AccountTokenFileImportResult } from '../types/accounts';
import type { PageResult, Result } from '../types';

const BASE_URL = '/api/accounts';

export async function getAccountHistory(pageNum = 1, pageSize = 5): Promise<PageResult<AccountHistoryItem>> {
  const result = await request<PageResult<AccountHistoryItem>>(
    `${BASE_URL}/history?pageNum=${pageNum}&pageSize=${pageSize}`
  );
  return result.data;
}

export async function getValidAccounts(pageNum = 1, pageSize = 5): Promise<PageResult<AccountHistoryItem>> {
  const result = await request<PageResult<AccountHistoryItem>>(
    `${BASE_URL}/valid?pageNum=${pageNum}&pageSize=${pageSize}`
  );
  return result.data;
}

export async function getPooledAccounts(pageNum = 1, pageSize = 100): Promise<PageResult<AccountHistoryItem>> {
  const result = await request<PageResult<AccountHistoryItem>>(
    `${BASE_URL}/pool?pageNum=${pageNum}&pageSize=${pageSize}`
  );
  return result.data;
}

export async function enterAccountsToPool(accountIds: number[]): Promise<AccountPoolEnterResult> {
  const result = await request<AccountPoolEnterResult>(`${BASE_URL}/pool/enter`, {
    method: 'POST',
    body: JSON.stringify({ accountIds }),
  });
  return result.data;
}

export async function importTokenFilesToPool(files: File[]): Promise<AccountTokenFileImportResult> {
  const formData = new FormData();
  files.forEach((file) => formData.append('files', file));
  const result = await request<AccountTokenFileImportResult>(`${BASE_URL}/pool/import-files`, {
    method: 'POST',
    body: formData,
  });
  return result.data;
}

export async function downloadToken(id: number): Promise<void> {
  await downloadBlob(`${BASE_URL}/${id}/token`, `token_${id}.json`);
}

export async function downloadBulkTokens(accountIds: number[]): Promise<void> {
  const resp = await fetch(`${BASE_URL}/tokens/bulk`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...authHeaders(),
    },
    body: JSON.stringify({ accountIds }),
  });
  if (!resp.ok) {
    throw new Error('批量下载失败');
  }
  await triggerDownload(resp, 'tokens.zip');
}

async function downloadBlob(url: string, fallbackName: string): Promise<void> {
  const resp = await fetch(url, {
    headers: {
      ...authHeaders(),
    },
  });
  if (!resp.ok) {
    throw new Error('下载失败');
  }
  await triggerDownload(resp, fallbackName);
}

async function triggerDownload(resp: Response, fallbackName: string) {
  const blob = await resp.blob();
  const url = window.URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  const disposition = resp.headers.get('content-disposition');
  const match = disposition ? /filename=\"?([^\";]+)\"?/i.exec(disposition) : null;
  a.download = match?.[1] || fallbackName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.URL.revokeObjectURL(url);
}

export async function refreshToken(id: number, idempotentToken: string): Promise<string | null> {
  const resp = await fetch(`${BASE_URL}/${id}/refresh`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      ...authHeaders(),
    },
    body: JSON.stringify({ idempotentToken }),
  });
  const data: Result<{ expiresAt?: string | null }> = await resp.json();
  if (data.code !== 200) {
    throw new Error(data.message || '续期失败');
  }
  return data.data?.expiresAt ?? null;
}
