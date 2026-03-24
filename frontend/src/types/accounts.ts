export interface AccountHistoryItem {
  id: number;
  email: string;
  password: string;
  accountId: string | null;
  expiresAt?: string | null;
  createdAt: string;
  poolState?: string | null;
  poolEnteredAt?: string | null;
  poolSource?: string | null;
  profileKey?: string | null;
  profileStatus?: string | null;
  lastProfileUsedAt?: string | null;
  profilePath?: string | null;
  helperRequired?: boolean | null;
  status?: 'SUCCESS' | 'FAILED';
  errorMessage?: string | null;
  finishedAt?: string | null;
  primaryPlanType?: string | null;
  primaryTokenFamily?: string | null;
  tokenCount?: number | null;
  tokenPlanTypes?: string[] | null;
}

export interface AccountPoolEnterResult {
  requestedCount: number;
  enteredCount: number;
  alreadyInPoolCount: number;
  skippedCount: number;
  pooledAccountIds: number[];
}

export interface AccountTokenFileImportResult {
  uploadedFiles: number;
  createdAccounts: number;
  updatedAccounts: number;
  skippedFiles: number;
  enteredPoolCount: number;
  alreadyInPoolCount: number;
  importedAccountIds: number[];
  skippedFileNames?: string[] | null;
}
