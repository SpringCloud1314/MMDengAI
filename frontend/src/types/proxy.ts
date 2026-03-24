export interface ProxyApiKey {
  id: number;
  name: string;
  keyPrefix: string;
  status?: string | null;
  poolStatus?: string | null;
  quotaTotal?: number | null;
  quotaUsed?: number | null;
  quotaRemaining?: number | null;
  quotaCurrency?: string | null;
  stickyStrategy?: string | null;
  providerScope?: string | null;
  expiresAt?: string | null;
  lastUsedAt?: string | null;
  createdAt?: string | null;
  updatedAt?: string | null;
}

export interface ProxyApiKeyDetail extends ProxyApiKey {
  modelLimitsJson?: string | null;
  rateLimitPerMinute?: number | null;
  maxConcurrency?: number | null;
  lastUsedIp?: string | null;
}

export interface ProxyApiKeyCreatePayload {
  name: string;
  expiresAt?: string;
  quotaTotal?: number;
  providerScope?: string;
  modelLimitsJson?: string;
  rateLimitPerMinute?: number;
  maxConcurrency?: number;
}

export interface ProxyApiKeyUpdatePayload {
  name?: string;
  expiresAt?: string;
  quotaTotal?: number;
  providerScope?: string;
  modelLimitsJson?: string;
  rateLimitPerMinute?: number;
  maxConcurrency?: number;
}

export interface ProxyApiKeyCreateResult {
  id: number;
  rawKey: string;
  keyPrefix: string;
  status?: string | null;
  poolStatus?: string | null;
  quotaTotal?: number | null;
  quotaRemaining?: number | null;
  expiresAt?: string | null;
}

export interface ProxyPoolBinding {
  id: number;
  proxyApiKeyId: number;
  userAccountId: number;
  accountTokenId?: number | null;
  providerCode?: string | null;
  bindingRole?: string | null;
  priority?: number | null;
  status?: string | null;
  stickyWeight?: number | null;
  failureCountWindow?: number | null;
  assignedAt?: string | null;
  unassignedAt?: string | null;
  lastFailureAt?: string | null;
  lastSuccessAt?: string | null;
}

export interface UpstreamAccountRuntime {
  id: number;
  userAccountId: number;
  providerCode?: string | null;
  providerAccountRef?: string | null;
  runtimeStatus?: string | null;
  healthScore?: number | null;
  currentConcurrency?: number | null;
  currentKeyCount?: number | null;
  recentSuccessCount?: number | null;
  recentSoftFailCount?: number | null;
  recentHardFailCount?: number | null;
  recent429Count?: number | null;
  recentTimeoutCount?: number | null;
  coolingUntil?: string | null;
  disabledReason?: string | null;
  egressGroupCode?: string | null;
  lastRefreshAt?: string | null;
  lastRefreshStatus?: string | null;
  updatedAt?: string | null;
}

export interface ProxyPoolDetail {
  bindings: ProxyPoolBinding[];
  runtimes: UpstreamAccountRuntime[];
}

export interface ProxyPoolMutationPayload {
  userAccountIds: number[];
  providerCode?: string;
  reason?: string;
}

export interface ProxyPoolBindingCreatePayload {
  userAccountIds: number[];
  providerCode?: string;
}

export interface ProxyPoolBindingUpdatePayload {
  providerCode?: string;
  bindingRole?: string;
  priority?: number;
  stickyWeight?: number;
  status?: string;
}

export interface ProxyTokenImportConfig {
  configured: boolean;
  rootDirectoryExists: boolean;
  merchantDirectoryExists: boolean;
  tokenImportDir?: string | null;
  merchantDirectory?: string | null;
  expectedLayout?: string | null;
}

export interface ProxyTokenImportPreviewItem {
  relativePath?: string | null;
  fileName?: string | null;
  importable: boolean;
  action?: string | null;
  email?: string | null;
  reason?: string | null;
  existingAccountId?: number | null;
  currentPoolState?: string | null;
  alreadyInPool?: boolean;
  tokenFamily?: string | null;
  planType?: string | null;
  expiresAt?: string | null;
}

export interface ProxyTokenImportPreview {
  configured: boolean;
  rootDirectoryExists: boolean;
  merchantDirectoryExists: boolean;
  merchantDirectory?: string | null;
  scannedFiles: number;
  importableFiles: number;
  creatableAccounts: number;
  updatableAccounts: number;
  skippedFiles: number;
  items: ProxyTokenImportPreviewItem[];
}

export interface ProxyTokenImportResult {
  configured: boolean;
  rootDirectoryExists: boolean;
  merchantDirectoryExists: boolean;
  merchantDirectory?: string | null;
  scannedFiles: number;
  createdAccounts: number;
  updatedAccounts: number;
  skippedFiles: number;
  enteredPoolCount: number;
  alreadyInPoolCount: number;
  importedAccountIds: number[];
}
