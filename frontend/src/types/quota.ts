export interface UserQuota {
  id: number;
  userId: number;
  quotaDate: string;
  maxCount: number;
  usedCount: number;
  remainingCount: number;
}

export interface KeyErrorStatus {
  errorCount: number;
  lockedUntil: string | null;
}

export interface KeyValidateResponse {
  valid: boolean;
  keyId: number;
}
