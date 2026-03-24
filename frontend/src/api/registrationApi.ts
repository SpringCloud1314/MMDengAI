import { request } from './http';

const BASE_URL = '/api/register/tasks';

export async function submitRegistrationTask(
  options?: { autoTeamCheckout?: boolean; batchCount?: number }
): Promise<{ taskId: number; taskIds: number[]; batchCount: number; batchId?: number | null }> {
  const result = await request<{ taskId: number; taskIds: number[]; batchCount: number; batchId?: number | null }>(BASE_URL, {
    method: 'POST',
    body: JSON.stringify({
      autoTeamCheckout: options?.autoTeamCheckout ?? false,
      batchCount: options?.batchCount ?? 1,
    }),
  });
  return result.data as { taskId: number; taskIds: number[]; batchCount: number; batchId?: number | null };
}

export interface RegistrationTaskStatus {
  id: number;
  status: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED';
  email?: string | null;
  errorMessage?: string | null;
  accountRecordId?: number | null;
  registrationLogId?: number | null;
  durationMs?: number | null;
  teamCheckoutUrl?: string | null;
  teamCheckoutError?: string | null;
  createdAt?: string | null;
  startedAt?: string | null;
  finishedAt?: string | null;
}

export interface RegistrationTaskBatchStatus {
  batchId?: number | null;
  status?: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'PARTIAL_SUCCESS' | 'UNKNOWN';
  totalCount: number;
  autoTeamCheckout?: boolean;
  totalCost?: number;
  pendingCount: number;
  runningCount: number;
  successCount: number;
  failedCount: number;
  createdAt?: string | null;
  updatedAt?: string | null;
  taskIds?: number[];
  tasks: RegistrationTaskStatus[];
}

export interface RegistrationTaskBatchSummary {
  batchId: number;
  status: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'PARTIAL_SUCCESS';
  batchCount: number;
  autoTeamCheckout: boolean;
  totalCost: number;
  pendingCount: number;
  runningCount: number;
  successCount: number;
  failedCount: number;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export async function getRegistrationTaskStatus(id: number): Promise<RegistrationTaskStatus> {
  const result = await request<RegistrationTaskStatus>(`${BASE_URL}/${id}`);
  return result.data as RegistrationTaskStatus;
}

export async function getRegistrationTaskBatchStatus(ids: number[]): Promise<RegistrationTaskBatchStatus> {
  const params = new URLSearchParams();
  params.set('ids', ids.join(','));
  const result = await request<RegistrationTaskBatchStatus>(`${BASE_URL}/batch/status?${params.toString()}`);
  return result.data as RegistrationTaskBatchStatus;
}

export async function listRegistrationTaskBatches(limit = 8): Promise<RegistrationTaskBatchSummary[]> {
  const params = new URLSearchParams();
  params.set('limit', String(limit));
  const result = await request<RegistrationTaskBatchSummary[]>(`${BASE_URL}/batches?${params.toString()}`);
  return result.data as RegistrationTaskBatchSummary[];
}

export async function getRegistrationTaskBatchDetail(batchId: number): Promise<RegistrationTaskBatchStatus> {
  const result = await request<RegistrationTaskBatchStatus>(`${BASE_URL}/batches/${batchId}`);
  return result.data as RegistrationTaskBatchStatus;
}
