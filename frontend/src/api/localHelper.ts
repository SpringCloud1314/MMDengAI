export type LocalHelperHealthResponse = {
  success: boolean;
  status: 'ONLINE';
  version: string;
  host: string;
  port: number;
  platform: string;
  profileBaseDir: string;
  browserPath?: string | null;
};

export type LocalHelperActionResponse = {
  success: boolean;
  launchMode?: string;
  profileKey?: string;
  profilePath?: string;
  browser?: string;
  browserPath?: string;
  pid?: number;
  message?: string;
  errorCode?: string;
};

type OpenHelperPayload = {
  profileKey: string;
  url: string;
  browser?: string;
  accountId?: number;
};

const HELPER_BASE_URL = 'http://127.0.0.1:36721';

async function helperRequest<T>(path: string, options?: RequestInit, timeoutMs = 2500): Promise<T> {
  const controller = new AbortController();
  const timer = window.setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(`${HELPER_BASE_URL}${path}`, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        ...(options?.headers || {}),
      },
      signal: controller.signal,
    });
    const data = await response.json();
    if (!response.ok || data.success === false) {
      throw new Error(data.message || '本地 Helper 请求失败');
    }
    return data as T;
  } catch (error: any) {
    if (error?.name === 'AbortError') {
      throw new Error('连接本地 Helper 超时，请确认它已经启动');
    }
    throw error;
  } finally {
    window.clearTimeout(timer);
  }
}

export function getLocalHelperHealth() {
  return helperRequest<LocalHelperHealthResponse>('/health', { method: 'GET' }, 1500);
}

export function openLoginWithLocalHelper(payload: OpenHelperPayload) {
  return helperRequest<LocalHelperActionResponse>('/browser/open-login', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function openCheckoutWithLocalHelper(payload: OpenHelperPayload) {
  return helperRequest<LocalHelperActionResponse>('/browser/open-checkout', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function resetLocalHelperProfile(profileKey: string) {
  return helperRequest<LocalHelperActionResponse>('/profile/reset', {
    method: 'POST',
    body: JSON.stringify({ profileKey }),
  });
}
