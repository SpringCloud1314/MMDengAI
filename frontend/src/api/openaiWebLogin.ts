import { request } from './http';

export type OpenAiWebLoginStartResponse = {
  state: string;
  authUrl: string;
  expiresAt?: string | null;
};

export type OpenAiWebLoginStatusResponse = {
  state: string;
  status: 'PENDING' | 'SUCCESS' | 'ERROR' | 'EXPIRED';
  email?: string | null;
  accountId?: string | null;
  recordId?: number | null;
  persisted?: boolean | null;
  enteredPool?: boolean | null;
  poolState?: string | null;
  errorMessage?: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
  expiresAt?: string | null;
};

export async function startOpenAiWebLogin(): Promise<OpenAiWebLoginStartResponse> {
  const result = await request<OpenAiWebLoginStartResponse>('/api/openai/web-login/start', {
    method: 'POST',
    body: JSON.stringify({}),
  });
  return result.data;
}

export async function getOpenAiWebLoginStatus(state: string): Promise<OpenAiWebLoginStatusResponse> {
  const result = await request<OpenAiWebLoginStatusResponse>(`/api/openai/web-login/status/${encodeURIComponent(state)}`);
  return result.data;
}

export async function submitOpenAiWebLoginCallback(
  state: string,
  redirectUrl: string
): Promise<OpenAiWebLoginStatusResponse> {
  const result = await request<OpenAiWebLoginStatusResponse>('/api/openai/web-login/submit', {
    method: 'POST',
    body: JSON.stringify({ state, redirectUrl }),
  });
  return result.data;
}
