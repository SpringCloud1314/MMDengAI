import { request } from './http';
import type { Result } from '../types/index';

export interface AuthUser {
  id: number;
  username?: string | null;
  email?: string | null;
  avatarUrl?: string | null;
  role?: string | null;
  provider?: string | null;
}

export interface AuthResponse {
  token: string;
  user: AuthUser;
}

export async function sendCode(email: string, purpose: 'REGISTER' | 'LOGIN'): Promise<string | null> {
  const result = await request<{ debugCode?: string | null }>('/api/auth/send-code', {
    method: 'POST',
    body: JSON.stringify({ email, purpose }),
  });
  return result.data?.debugCode ?? null;
}

export async function register(params: {
  email: string;
  code: string;
  password: string;
  turnstileToken: string;
}): Promise<AuthResponse> {
  const result = await request<AuthResponse>('/api/auth/register', {
    method: 'POST',
    body: JSON.stringify(params),
  });
  return result.data as AuthResponse;
}

export async function login(email: string, password: string): Promise<AuthResponse> {
  const result = await request<AuthResponse>('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email, password }),
  });
  return result.data as AuthResponse;
}

export async function linuxDoLogin(params: {
  linuxDoId: string;
  username: string;
  avatarUrl?: string;
  turnstileToken: string;
}): Promise<AuthResponse> {
  const result = await request<AuthResponse>('/api/auth/linuxdo', {
    method: 'POST',
    body: JSON.stringify(params),
  });
  return result.data as AuthResponse;
}

export async function getMe(): Promise<AuthUser> {
  const result = await request<AuthUser>('/api/auth/me');
  return result.data as AuthUser;
}

export async function logout(): Promise<void> {
  await request<void>('/api/auth/logout', { method: 'POST' });
}

export async function getTurnstileSiteKey(): Promise<{ enabled: boolean; siteKey?: string | null }> {
  const result = await request<{ enabled: boolean; siteKey?: string | null }>('/api/auth/turnstile/site-key');
  return result.data || { enabled: false };
}
