import { request } from './http';

export type ProfileSessionResponse = {
  accountId: number;
  email?: string | null;
  profileKey?: string | null;
  profileStatus?: string | null;
  profilePath?: string | null;
  lastProfileUsedAt?: string | null;
  loginUrl?: string | null;
  launchMode?: string | null;
  launchSupported?: boolean | null;
  checkoutUrl?: string | null;
  helperRequired?: boolean | null;
  helperAction?: string | null;
  helperPayload?: Record<string, any> | null;
  message?: string | null;
};

export async function prepareProfileSession(accountId: number): Promise<ProfileSessionResponse> {
  const result = await request<ProfileSessionResponse>(`/api/profile-sessions/${accountId}/prepare`, {
    method: 'POST',
    body: JSON.stringify({}),
  });
  return result.data;
}

export async function getProfileSessionStatus(accountId: number): Promise<ProfileSessionResponse> {
  const result = await request<ProfileSessionResponse>(`/api/profile-sessions/${accountId}/status`);
  return result.data;
}

export async function resetProfileSession(accountId: number): Promise<ProfileSessionResponse> {
  const result = await request<ProfileSessionResponse>(`/api/profile-sessions/${accountId}/reset`, {
    method: 'POST',
    body: JSON.stringify({}),
  });
  return result.data;
}

export async function getProfileLoginEntry(accountId: number): Promise<ProfileSessionResponse> {
  const result = await request<ProfileSessionResponse>(`/api/profile-sessions/${accountId}/login-entry`, {
    method: 'POST',
    body: JSON.stringify({}),
  });
  return result.data;
}

export async function markProfileLoggedIn(accountId: number): Promise<ProfileSessionResponse> {
  const result = await request<ProfileSessionResponse>(`/api/profile-sessions/${accountId}/mark-logged-in`, {
    method: 'POST',
    body: JSON.stringify({}),
  });
  return result.data;
}

export async function getProfileTeamEntry(
  accountId: number,
  forceRefresh = false
): Promise<ProfileSessionResponse> {
  const result = await request<ProfileSessionResponse>(`/api/profile-sessions/${accountId}/team-entry`, {
    method: 'POST',
    body: JSON.stringify({ forceRefresh }),
  });
  return result.data;
}
