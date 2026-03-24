import { request } from './http';
import type {
  ProxyApiKey,
  ProxyApiKeyCreatePayload,
  ProxyApiKeyCreateResult,
  ProxyApiKeyDetail,
  ProxyApiKeyUpdatePayload,
  ProxyPoolBinding,
  ProxyPoolBindingCreatePayload,
  ProxyPoolBindingUpdatePayload,
  ProxyPoolDetail,
  ProxyPoolMutationPayload,
  ProxyTokenImportConfig,
  ProxyTokenImportPreview,
  ProxyTokenImportResult,
  UpstreamAccountRuntime,
} from '../types/proxy';

const KEYS_BASE = '/api/proxy-keys';

async function getData<T>(url: string, options?: RequestInit): Promise<T> {
  const result = await request<T>(url, options);
  return result.data as T;
}

export function listProxyKeys(): Promise<ProxyApiKey[]> {
  return getData<ProxyApiKey[]>(KEYS_BASE);
}

export function createProxyKey(payload: ProxyApiKeyCreatePayload): Promise<ProxyApiKeyCreateResult> {
  return getData<ProxyApiKeyCreateResult>(KEYS_BASE, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function getProxyKeyDetail(id: number): Promise<ProxyApiKeyDetail> {
  return getData<ProxyApiKeyDetail>(`${KEYS_BASE}/${id}`);
}

export function updateProxyKey(id: number, payload: ProxyApiKeyUpdatePayload): Promise<ProxyApiKeyDetail> {
  return getData<ProxyApiKeyDetail>(`${KEYS_BASE}/${id}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}

export function enableProxyKey(id: number): Promise<void> {
  return getData<void>(`${KEYS_BASE}/${id}/enable`, {
    method: 'POST',
  });
}

export function disableProxyKey(id: number): Promise<void> {
  return getData<void>(`${KEYS_BASE}/${id}/disable`, {
    method: 'POST',
  });
}

export function getProxyPoolDetail(id: number): Promise<ProxyPoolDetail> {
  return getData<ProxyPoolDetail>(`${KEYS_BASE}/${id}/pool`);
}

export function assignProxyPool(id: number, payload: ProxyPoolMutationPayload): Promise<ProxyPoolDetail> {
  return getData<ProxyPoolDetail>(`${KEYS_BASE}/${id}/pool/assign`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function rebuildProxyPool(id: number, payload: ProxyPoolMutationPayload): Promise<ProxyPoolDetail> {
  return getData<ProxyPoolDetail>(`${KEYS_BASE}/${id}/pool/rebuild`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function bindProxyPool(id: number, payload: ProxyPoolBindingCreatePayload): Promise<ProxyPoolDetail> {
  return getData<ProxyPoolDetail>(`${KEYS_BASE}/${id}/pool/bind`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function updateProxyPoolBinding(
  keyId: number,
  bindingId: number,
  payload: ProxyPoolBindingUpdatePayload
): Promise<ProxyPoolDetail> {
  return getData<ProxyPoolDetail>(`${KEYS_BASE}/${keyId}/pool/bindings/${bindingId}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}

export function removeProxyPoolBinding(keyId: number, bindingId: number): Promise<ProxyPoolDetail> {
  return getData<ProxyPoolDetail>(`${KEYS_BASE}/${keyId}/pool/bindings/${bindingId}`, {
    method: 'DELETE',
  });
}

export function listProxyPoolBindings(): Promise<ProxyPoolBinding[]> {
  return getData<ProxyPoolBinding[]>('/api/proxy-pool/bindings');
}

export function listUpstreamRuntimes(): Promise<UpstreamAccountRuntime[]> {
  return getData<UpstreamAccountRuntime[]>('/api/upstream-accounts/runtime');
}

export function getProxyTokenImportConfig(): Promise<ProxyTokenImportConfig> {
  return getData<ProxyTokenImportConfig>('/api/proxy-pool/token-import/config');
}

export function previewProxyTokenImport(): Promise<ProxyTokenImportPreview> {
  return getData<ProxyTokenImportPreview>('/api/proxy-pool/token-import/preview', {
    method: 'POST',
  });
}

export function confirmProxyTokenImport(relativePaths?: string[]): Promise<ProxyTokenImportResult> {
  return getData<ProxyTokenImportResult>('/api/proxy-pool/token-import/confirm', {
    method: 'POST',
    body: JSON.stringify({
      relativePaths: relativePaths || [],
    }),
  });
}

export function scanProxyTokenImport(): Promise<ProxyTokenImportResult> {
  return getData<ProxyTokenImportResult>('/api/proxy-pool/token-import/scan', {
    method: 'POST',
  });
}
