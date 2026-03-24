import { request } from './http';

export type PaymentCheckoutResponse = {
  url: string;
};

export type PaymentCheckoutRequest = {
  accountId?: number;
  email?: string;
  forceRefresh?: boolean;
};

async function postCheckout(path: string, payload: PaymentCheckoutRequest): Promise<PaymentCheckoutResponse> {
  const result = await request<PaymentCheckoutResponse>(`/api/payments${path}`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
  return result.data;
}

export function createPlusCheckout(payload: PaymentCheckoutRequest): Promise<PaymentCheckoutResponse> {
  return postCheckout('/plus', payload);
}

export function createTeamCheckout(payload: PaymentCheckoutRequest): Promise<PaymentCheckoutResponse> {
  return postCheckout('/team', payload);
}
