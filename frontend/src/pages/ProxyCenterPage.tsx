import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { getPooledAccounts } from '../api/accountsApi';
import {
  assignProxyPool,
  bindProxyPool,
  confirmProxyTokenImport,
  createProxyKey,
  disableProxyKey,
  enableProxyKey,
  getProxyKeyDetail,
  getProxyPoolDetail,
  getProxyTokenImportConfig,
  listProxyKeys,
  listProxyPoolBindings,
  listUpstreamRuntimes,
  previewProxyTokenImport,
  rebuildProxyPool,
  removeProxyPoolBinding,
  updateProxyKey,
  updateProxyPoolBinding,
} from '../api/proxy';
import type { PageResult } from '../types';
import type { AccountHistoryItem } from '../types/accounts';
import type {
  ProxyApiKey,
  ProxyApiKeyCreatePayload,
  ProxyApiKeyCreateResult,
  ProxyApiKeyDetail,
  ProxyPoolBinding,
  ProxyApiKeyUpdatePayload,
  ProxyPoolDetail,
  ProxyTokenImportConfig,
  ProxyTokenImportPreview,
  ProxyTokenImportPreviewItem,
  ProxyTokenImportResult,
  UpstreamAccountRuntime,
} from '../types/proxy';
import { formatDateTime, parseDateTime } from '../utils/dateTime';

type ToastType = 'success' | 'error' | 'info';

interface Toast {
  id: number;
  type: ToastType;
  message: string;
}

type PoolAction = 'assign' | 'rebuild' | 'bind' | 'auto_bind' | null;
type CandidateGroupKey = 'recommended' | 'available' | 'caution';

interface CandidateRecommendation {
  account: AccountHistoryItem;
  runtime?: UpstreamAccountRuntime;
  group: CandidateGroupKey;
  score: number;
  notes: string[];
  warnings: string[];
  alreadyBound: boolean;
}

const EMOJI_MAP: Record<ToastType, string> = {
  success: '✅',
  error: '❌',
  info: 'ℹ️',
};

const INITIAL_CREATE_FORM = {
  name: '',
  expiresAt: '',
  quotaTotal: '',
  providerScope: 'codex',
  modelLimitsJson: '',
  rateLimitPerMinute: '60',
  maxConcurrency: '4',
};

const INITIAL_POOL_FORM = {
  providerCode: 'codex',
  reason: 'manual_rebuild',
};

const CANDIDATE_GROUP_META: Record<CandidateGroupKey, { title: string; description: string; tone: 'success' | 'warning' | 'danger' }> = {
  recommended: {
    title: '推荐加入',
    description: '优先补池或继续保留的账号',
    tone: 'success',
  },
  available: {
    title: '可用但一般',
    description: '可以投入，但建议结合额度和用途再挑选',
    tone: 'warning',
  },
  caution: {
    title: '谨慎处理',
    description: '存在过期、冷却或失败风险，默认不建议加入',
    tone: 'danger',
  },
};

function normalizeDateTimeInput(value: string) {
  const trimmed = value.trim();
  if (!trimmed) {
    return undefined;
  }
  return trimmed.length === 16 ? `${trimmed}:00` : trimmed;
}

function toDateTimeLocalValue(value?: string | null) {
  const parsed = parseDateTime(value);
  if (!parsed) {
    return '';
  }
  const year = parsed.getFullYear();
  const month = String(parsed.getMonth() + 1).padStart(2, '0');
  const date = String(parsed.getDate()).padStart(2, '0');
  const hours = String(parsed.getHours()).padStart(2, '0');
  const minutes = String(parsed.getMinutes()).padStart(2, '0');
  return `${year}-${month}-${date}T${hours}:${minutes}`;
}

function parseOptionalPositiveInt(value: string) {
  const trimmed = value.trim();
  if (!trimmed) {
    return undefined;
  }
  const parsed = Number(trimmed);
  if (!Number.isFinite(parsed) || parsed < 0) {
    throw new Error('请输入合法的数字');
  }
  return parsed;
}

function buildKeyFormState(detail?: Partial<ProxyApiKeyDetail> | null) {
  return {
    name: detail?.name || '',
    expiresAt: toDateTimeLocalValue(detail?.expiresAt),
    quotaTotal: detail?.quotaTotal != null ? String(detail.quotaTotal) : '',
    providerScope: detail?.providerScope || '',
    modelLimitsJson: detail?.modelLimitsJson || '',
    rateLimitPerMinute: detail?.rateLimitPerMinute != null ? String(detail.rateLimitPerMinute) : '',
    maxConcurrency: detail?.maxConcurrency != null ? String(detail.maxConcurrency) : '',
  };
}

function trimToUndefined(value: string) {
  const trimmed = value.trim();
  return trimmed ? trimmed : undefined;
}

function getBadgeTone(status?: string | null): 'success' | 'warning' | 'danger' {
  const normalized = (status || '').trim().toUpperCase();
  if (['ACTIVE', 'HEALTHY', 'SUCCESS', 'READY'].includes(normalized)) {
    return 'success';
  }
  if (['DEGRADED', 'COOLING', 'PENDING', 'RUNNING'].includes(normalized)) {
    return 'warning';
  }
  return 'danger';
}

function formatPlanLabel(planType?: string | null) {
  if (!planType) {
    return 'Unknown';
  }
  const normalized = planType.trim().toLowerCase();
  const labelMap: Record<string, string> = {
    free: 'Free',
    team: 'Team',
    plus: 'Plus',
    pro: 'Pro',
    unknown: 'Unknown',
  };
  return labelMap[normalized] || normalized.toUpperCase();
}

function getTokenStateLabel(expiresAt?: string | null) {
  const parsed = parseDateTime(expiresAt);
  if (!parsed) {
    return '未知';
  }
  return parsed.getTime() <= Date.now() ? '已过期' : '有效';
}

function getImportActionTone(action?: string | null): 'success' | 'warning' | 'danger' {
  const normalized = (action || '').trim().toUpperCase();
  if (normalized === 'CREATE') {
    return 'success';
  }
  if (normalized === 'UPDATE') {
    return 'warning';
  }
  return 'danger';
}

function formatImportActionLabel(action?: string | null) {
  const normalized = (action || '').trim().toUpperCase();
  if (normalized === 'CREATE') {
    return '将新建';
  }
  if (normalized === 'UPDATE') {
    return '将更新';
  }
  return '跳过';
}

function formatPoolStateLabel(poolState?: string | null) {
  const normalized = (poolState || '').trim().toUpperCase();
  if (normalized === 'ACTIVE') {
    return '已在号池';
  }
  if (normalized === 'INBOX') {
    return '待入池';
  }
  return '未入池';
}

function formatBindingRoleLabel(bindingRole?: string | null) {
  const normalized = (bindingRole || '').trim().toUpperCase();
  if (normalized === 'PRIMARY') {
    return '主路由';
  }
  if (normalized === 'SECONDARY') {
    return '备路由';
  }
  if (normalized === 'HOT_STANDBY') {
    return '热备';
  }
  return bindingRole || '-';
}

function formatBindingStatusLabel(status?: string | null) {
  const normalized = (status || '').trim().toUpperCase();
  if (normalized === 'ACTIVE') {
    return '活跃';
  }
  if (normalized === 'COOLING') {
    return '冷却';
  }
  if (normalized === 'DRAINING') {
    return '排空';
  }
  return status || '-';
}

function compareBindingPriority(left: ProxyPoolBinding, right: ProxyPoolBinding) {
  const priorityDiff = (right.priority || 0) - (left.priority || 0);
  if (priorityDiff !== 0) {
    return priorityDiff;
  }
  return left.id - right.id;
}

function describeBindingAccount(binding: ProxyPoolBinding | null | undefined, accountMap: Map<number, AccountHistoryItem>) {
  if (!binding) {
    return '暂无';
  }
  const account = accountMap.get(binding.userAccountId);
  return `${account?.email || `账号 #${binding.userAccountId}`} · ID ${binding.userAccountId}`;
}

function compareCandidatePriority(left: CandidateRecommendation, right: CandidateRecommendation) {
  if (left.alreadyBound !== right.alreadyBound) {
    return left.alreadyBound ? -1 : 1;
  }
  if (left.score !== right.score) {
    return right.score - left.score;
  }
  return (left.account.email || '').localeCompare(right.account.email || '');
}

function buildCandidateRecommendation(
  account: AccountHistoryItem,
  runtime: UpstreamAccountRuntime | undefined,
  alreadyBound: boolean
): CandidateRecommendation {
  let score = 0;
  const notes: string[] = [];
  const warnings: string[] = [];
  const normalizedPlan = (account.primaryPlanType || 'unknown').trim().toLowerCase();

  if (alreadyBound) {
    score += 2;
    notes.push('已在当前子池');
  }

  if (normalizedPlan === 'team' || normalizedPlan === 'pro') {
    score += 3;
    notes.push(`${formatPlanLabel(account.primaryPlanType)} 套餐`);
  } else if (normalizedPlan === 'plus') {
    score += 2;
    notes.push('Plus 套餐');
  } else if (normalizedPlan === 'free') {
    notes.push('Free 套餐');
  } else {
    warnings.push('套餐信息未知');
  }

  const expiresAt = parseDateTime(account.expiresAt);
  if (!expiresAt) {
    warnings.push('未识别到过期时间');
    score -= 1;
  } else if (expiresAt.getTime() <= Date.now()) {
    warnings.push('token 已过期');
    score -= 6;
  } else {
    const remainingDays = (expiresAt.getTime() - Date.now()) / (24 * 60 * 60 * 1000);
    if (remainingDays <= 3) {
      warnings.push('token 3 天内到期');
      score -= 2;
    } else {
      score += 1;
      notes.push('token 仍有效');
    }
  }

  if (!runtime) {
    score += 1;
    notes.push('尚无异常 runtime');
  } else {
    const runtimeStatus = (runtime.runtimeStatus || '').trim().toUpperCase();
    if (runtimeStatus === 'ACTIVE') {
      score += 2;
      notes.push('runtime 活跃');
    } else if (runtimeStatus === 'COOLING') {
      score -= 4;
      warnings.push('runtime 冷却中');
    } else if (runtimeStatus === 'DISABLED') {
      score -= 5;
      warnings.push('runtime 已禁用');
    } else if (runtimeStatus && runtimeStatus !== 'READY') {
      score -= 2;
      warnings.push(`runtime ${runtimeStatus}`);
    }

    if (typeof runtime.healthScore === 'number' && runtime.healthScore >= 80) {
      score += 1;
      notes.push(`健康度 ${runtime.healthScore}`);
    } else if (typeof runtime.healthScore === 'number' && runtime.healthScore < 60) {
      score -= 2;
      warnings.push(`健康度偏低 ${runtime.healthScore}`);
    }

    if ((runtime.recent429Count || 0) >= 3) {
      score -= 2;
      warnings.push(`近期 429 ${runtime.recent429Count} 次`);
    }
    if ((runtime.recentHardFailCount || 0) >= 2) {
      score -= 2;
      warnings.push(`硬失败 ${runtime.recentHardFailCount} 次`);
    }
    if ((runtime.recentTimeoutCount || 0) >= 2) {
      score -= 1;
      warnings.push(`超时 ${runtime.recentTimeoutCount} 次`);
    }
    if ((runtime.currentKeyCount || 0) >= 2) {
      score -= 1;
      warnings.push(`已绑定 ${runtime.currentKeyCount} 个 key`);
    }
    if ((runtime.currentConcurrency || 0) >= 3) {
      score -= 1;
      warnings.push(`并发较高 ${runtime.currentConcurrency}`);
    }
  }

  let group: CandidateGroupKey = 'available';
  if (
    score <= -1
    || warnings.some((item) => item.includes('已过期') || item.includes('禁用') || item.includes('冷却'))
    || warnings.some((item) => item.includes('429') || item.includes('硬失败'))
  ) {
    group = 'caution';
  } else if (score >= 4) {
    group = 'recommended';
  }

  return {
    account,
    runtime,
    group,
    score,
    notes,
    warnings,
    alreadyBound,
  };
}

export default function ProxyCenterPage() {
  const location = useLocation();

  const [keys, setKeys] = useState<ProxyApiKey[]>([]);
  const [allBindings, setAllBindings] = useState<ProxyPoolBinding[]>([]);
  const [selectedKeyId, setSelectedKeyId] = useState<number | null>(null);
  const [selectedKeyDetail, setSelectedKeyDetail] = useState<ProxyApiKeyDetail | null>(null);
  const [selectedPool, setSelectedPool] = useState<ProxyPoolDetail | null>(null);
  const [allRuntimes, setAllRuntimes] = useState<UpstreamAccountRuntime[]>([]);
  const [accounts, setAccounts] = useState<AccountHistoryItem[]>([]);
  const [importConfig, setImportConfig] = useState<ProxyTokenImportConfig | null>(null);
  const [importPreview, setImportPreview] = useState<ProxyTokenImportPreview | null>(null);
  const [importResult, setImportResult] = useState<ProxyTokenImportResult | null>(null);

  const [pageLoading, setPageLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [creating, setCreating] = useState(false);
  const [createdKey, setCreatedKey] = useState<ProxyApiKeyCreateResult | null>(null);
  const [showEditModal, setShowEditModal] = useState(false);
  const [editLoading, setEditLoading] = useState(false);
  const [savingEdit, setSavingEdit] = useState(false);
  const [editingKeyId, setEditingKeyId] = useState<number | null>(null);
  const [editForm, setEditForm] = useState(INITIAL_CREATE_FORM);
  const [showBindingModal, setShowBindingModal] = useState(false);
  const [editingBinding, setEditingBinding] = useState<ProxyPoolBinding | null>(null);
  const [bindingSaving, setBindingSaving] = useState(false);
  const [bindingMutatingId, setBindingMutatingId] = useState<number | null>(null);
  const [togglingKeyId, setTogglingKeyId] = useState<number | null>(null);
  const [poolAction, setPoolAction] = useState<PoolAction>(null);
  const [importPreviewing, setImportPreviewing] = useState(false);
  const [importConfirming, setImportConfirming] = useState(false);

  const [createForm, setCreateForm] = useState(INITIAL_CREATE_FORM);
  const [bindingForm, setBindingForm] = useState({
    providerCode: 'codex',
    bindingRole: 'PRIMARY',
    priority: '100',
    stickyWeight: '100',
    status: 'ACTIVE',
  });
  const [poolForm, setPoolForm] = useState(INITIAL_POOL_FORM);
  const [accountSearch, setAccountSearch] = useState('');
  const [selectedAccountIds, setSelectedAccountIds] = useState<number[]>([]);
  const [autoPickCount, setAutoPickCount] = useState('3');

  const [toasts, setToasts] = useState<Toast[]>([]);
  const toastId = useRef(0);

  const showToast = useCallback((type: ToastType, message: string) => {
    const id = ++toastId.current;
    setToasts((prev) => [...prev, { id, type, message }]);
    window.setTimeout(() => {
      setToasts((prev) => prev.filter((item) => item.id !== id));
    }, 3500);
  }, []);

  const copyText = useCallback(async (text: string, successMessage: string) => {
    try {
      await navigator.clipboard.writeText(text);
      showToast('success', successMessage);
    } catch {
      showToast('error', '复制失败，请手动复制');
    }
  }, [showToast]);

  const loadProxyCenter = useCallback(async () => {
    setPageLoading(true);
    try {
      const [keyItems, runtimeItems, tokenImportConfig, accountPage, bindingItems] = await Promise.all([
        listProxyKeys(),
        listUpstreamRuntimes(),
        getProxyTokenImportConfig(),
        getPooledAccounts(1, 100),
        listProxyPoolBindings(),
      ]);

      const nextAccounts = ((accountPage as PageResult<AccountHistoryItem>).records || [])
        .filter((item) => item.status !== 'FAILED');

      setKeys(keyItems || []);
      setAllRuntimes(runtimeItems || []);
      setImportConfig(tokenImportConfig);
      setAccounts(nextAccounts);
      setAllBindings(bindingItems || []);
      setSelectedKeyId((current) => {
        if (!keyItems || keyItems.length === 0) {
          return null;
        }
        if (current && keyItems.some((item) => item.id === current)) {
          return current;
        }
        return keyItems[0].id;
      });
    } catch (e: any) {
      showToast('error', e.message || '代理中心数据加载失败');
    } finally {
      setPageLoading(false);
    }
  }, [showToast]);

  const loadSelectedKey = useCallback(async (keyId: number) => {
    setDetailLoading(true);
    try {
      const [detail, pool] = await Promise.all([
        getProxyKeyDetail(keyId),
        getProxyPoolDetail(keyId),
      ]);
      setSelectedKeyDetail(detail);
      setSelectedPool(pool);
      setSelectedAccountIds(pool.bindings.map((item) => item.userAccountId));
    } catch (e: any) {
      showToast('error', e.message || '代理 key 详情加载失败');
    } finally {
      setDetailLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    void loadProxyCenter();
  }, [loadProxyCenter]);

  useEffect(() => {
    if (!selectedKeyId) {
      setSelectedKeyDetail(null);
      setSelectedPool(null);
      setSelectedAccountIds([]);
      return;
    }
    void loadSelectedKey(selectedKeyId);
  }, [loadSelectedKey, selectedKeyId]);

  useEffect(() => {
    if (!location.hash) {
      return;
    }
    const id = location.hash.replace('#', '');
    window.setTimeout(() => {
      document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }, 0);
  }, [location.hash]);

  const accountMap = useMemo(() => {
    return new Map(accounts.map((item) => [item.id, item]));
  }, [accounts]);

  const runtimeMap = useMemo(() => {
    return new Map(allRuntimes.map((item) => [item.userAccountId, item]));
  }, [allRuntimes]);

  const keyNameMap = useMemo(() => {
    return new Map(keys.map((item) => [item.id, item.name]));
  }, [keys]);

  const keyBindingsMap = useMemo(() => {
    const grouped = new Map<number, ProxyPoolBinding[]>();
    allBindings.forEach((binding) => {
      const items = grouped.get(binding.proxyApiKeyId) || [];
      items.push(binding);
      grouped.set(binding.proxyApiKeyId, items);
    });
    grouped.forEach((items, keyId) => {
      grouped.set(keyId, [...items].sort(compareBindingPriority));
    });
    return grouped;
  }, [allBindings]);

  const accountBindingsMap = useMemo(() => {
    const grouped = new Map<number, ProxyPoolBinding[]>();
    allBindings.forEach((binding) => {
      const items = grouped.get(binding.userAccountId) || [];
      items.push(binding);
      grouped.set(binding.userAccountId, items);
    });
    grouped.forEach((items, accountId) => {
      grouped.set(accountId, [...items].sort(compareBindingPriority));
    });
    return grouped;
  }, [allBindings]);

  const currentBindingAccountIds = useMemo(() => {
    return new Set((selectedPool?.bindings || []).map((item) => item.userAccountId));
  }, [selectedPool]);

  const defaultPreferredBinding = useMemo(() => {
    const bindings = selectedPool?.bindings || [];
    if (bindings.length === 0) {
      return null;
    }
    return [...bindings].sort(compareBindingPriority)[0] || null;
  }, [selectedPool]);

  const latestSuccessfulBinding = useMemo(() => {
    const bindings = (selectedPool?.bindings || []).filter((item) => Boolean(parseDateTime(item.lastSuccessAt)));
    if (bindings.length === 0) {
      return null;
    }
    return [...bindings].sort((left, right) => {
      const leftTime = parseDateTime(left.lastSuccessAt)?.getTime() || 0;
      const rightTime = parseDateTime(right.lastSuccessAt)?.getTime() || 0;
      if (rightTime !== leftTime) {
        return rightTime - leftTime;
      }
      return compareBindingPriority(left, right);
    })[0] || null;
  }, [selectedPool]);

  const filteredAccounts = useMemo(() => {
    const keyword = accountSearch.trim().toLowerCase();
    return accounts.filter((item) => {
      if (!keyword) {
        return true;
      }
      return item.email?.toLowerCase().includes(keyword) || String(item.id).includes(keyword);
    });
  }, [accountSearch, accounts]);

  const candidateGroups = useMemo(() => {
    const grouped: Record<CandidateGroupKey, CandidateRecommendation[]> = {
      recommended: [],
      available: [],
      caution: [],
    };

    filteredAccounts.forEach((account) => {
      const recommendation = buildCandidateRecommendation(
        account,
        runtimeMap.get(account.id),
        currentBindingAccountIds.has(account.id)
      );
      grouped[recommendation.group].push(recommendation);
    });

    return (Object.keys(CANDIDATE_GROUP_META) as CandidateGroupKey[])
      .map((key) => ({
        key,
        ...CANDIDATE_GROUP_META[key],
        items: grouped[key].sort(compareCandidatePriority),
      }))
      .filter((group) => group.items.length > 0);
  }, [filteredAccounts, runtimeMap, currentBindingAccountIds]);

  const rankedAutoCandidates = useMemo(() => {
    const orderedGroups: CandidateGroupKey[] = ['recommended', 'available', 'caution'];
    return orderedGroups.flatMap((groupKey) => {
      const group = candidateGroups.find((item) => item.key === groupKey);
      return group?.items || [];
    });
  }, [candidateGroups]);

  const importablePreviewItems = useMemo(() => {
    return (importPreview?.items || []).filter(
      (item): item is ProxyTokenImportPreviewItem & { relativePath: string } => Boolean(item.importable && item.relativePath)
    );
  }, [importPreview]);

  const selectedPoolAccountCount = selectedPool?.bindings.length || 0;
  const healthyPoolCount = keys.filter((item) => (item.poolStatus || '').toUpperCase() === 'HEALTHY').length;
  const activeRuntimeCount = allRuntimes.filter((item) => (item.runtimeStatus || '').toUpperCase() === 'ACTIVE').length;

  const accountRelationRows = useMemo(() => {
    return [...accounts]
      .sort((left, right) => {
        const bindingDiff = (accountBindingsMap.get(right.id)?.length || 0) - (accountBindingsMap.get(left.id)?.length || 0);
        if (bindingDiff !== 0) {
          return bindingDiff;
        }
        return (left.email || '').localeCompare(right.email || '');
      })
      .map((account) => ({
        account,
        runtime: runtimeMap.get(account.id),
        bindings: accountBindingsMap.get(account.id) || [],
      }));
  }, [accountBindingsMap, accounts, runtimeMap]);

  const handleCreateKey = async () => {
    if (creating) {
      return;
    }
    if (!createForm.name.trim()) {
      showToast('info', '请输入代理 key 名称');
      return;
    }

    let payload: ProxyApiKeyCreatePayload;
    try {
      payload = {
        name: createForm.name.trim(),
        expiresAt: normalizeDateTimeInput(createForm.expiresAt),
        quotaTotal: parseOptionalPositiveInt(createForm.quotaTotal),
        providerScope: trimToUndefined(createForm.providerScope),
        modelLimitsJson: trimToUndefined(createForm.modelLimitsJson),
        rateLimitPerMinute: parseOptionalPositiveInt(createForm.rateLimitPerMinute),
        maxConcurrency: parseOptionalPositiveInt(createForm.maxConcurrency),
      };
    } catch (error: any) {
      showToast('error', error.message || '代理 key 参数不合法');
      return;
    }

    setCreating(true);
    try {
      const result = await createProxyKey(payload);
      setCreatedKey(result);
      showToast('success', '代理 key 创建成功');
      await loadProxyCenter();
      setSelectedKeyId(result.id);
    } catch (e: any) {
      showToast('error', e.message || '代理 key 创建失败');
    } finally {
      setCreating(false);
    }
  };

  const closeCreateModal = () => {
    if (creating) {
      return;
    }
    setShowCreateModal(false);
    setCreatedKey(null);
    setCreateForm(INITIAL_CREATE_FORM);
  };

  const openEditModal = async (keyId: number) => {
    setShowEditModal(true);
    setEditLoading(true);
    setEditingKeyId(keyId);
    try {
      const detail = selectedKeyDetail?.id === keyId
        ? selectedKeyDetail
        : await getProxyKeyDetail(keyId);
      setEditForm(buildKeyFormState(detail));
    } catch (e: any) {
      showToast('error', e.message || '代理 key 编辑信息加载失败');
      setShowEditModal(false);
      setEditingKeyId(null);
    } finally {
      setEditLoading(false);
    }
  };

  const closeEditModal = () => {
    if (savingEdit) {
      return;
    }
    setShowEditModal(false);
    setEditingKeyId(null);
    setEditForm(INITIAL_CREATE_FORM);
  };

  const handleUpdateKey = async () => {
    if (!editingKeyId || savingEdit) {
      return;
    }

    let payload: ProxyApiKeyUpdatePayload;
    try {
      payload = {
        name: editForm.name.trim() || undefined,
        expiresAt: normalizeDateTimeInput(editForm.expiresAt),
        quotaTotal: parseOptionalPositiveInt(editForm.quotaTotal),
        providerScope: editForm.providerScope,
        modelLimitsJson: editForm.modelLimitsJson,
        rateLimitPerMinute: parseOptionalPositiveInt(editForm.rateLimitPerMinute),
        maxConcurrency: parseOptionalPositiveInt(editForm.maxConcurrency),
      };
    } catch (error: any) {
      showToast('error', error.message || '代理 key 参数不合法');
      return;
    }

    setSavingEdit(true);
    try {
      const detail = await updateProxyKey(editingKeyId, payload);
      showToast('success', '代理 key 更新成功');
      setSelectedKeyDetail((current) => (current?.id === editingKeyId ? detail : current));
      await loadProxyCenter();
      if (selectedKeyId === editingKeyId) {
        await loadSelectedKey(editingKeyId);
      }
      setShowEditModal(false);
      setEditingKeyId(null);
      setEditForm(INITIAL_CREATE_FORM);
    } catch (e: any) {
      showToast('error', e.message || '代理 key 更新失败');
    } finally {
      setSavingEdit(false);
    }
  };

  const handleToggleKey = async (key: ProxyApiKey) => {
    if (!key?.id || togglingKeyId === key.id) {
      return;
    }
    setTogglingKeyId(key.id);
    try {
      const disabled = (key.status || '').toUpperCase() === 'DISABLED';
      if (disabled) {
        await enableProxyKey(key.id);
        showToast('success', '代理 key 已启用');
      } else {
        await disableProxyKey(key.id);
        showToast('success', '代理 key 已禁用');
      }
      await loadProxyCenter();
      if (selectedKeyId === key.id) {
        await loadSelectedKey(key.id);
      }
    } catch (e: any) {
      showToast('error', e.message || '状态切换失败');
    } finally {
      setTogglingKeyId(null);
    }
  };

  const toggleAccountSelection = (accountId: number) => {
    setSelectedAccountIds((prev) => (
      prev.includes(accountId)
        ? prev.filter((item) => item !== accountId)
        : [...prev, accountId]
    ));
  };

  const pickAutoSelectedAccountIds = useCallback((desiredCount: number) => {
    const preferred = rankedAutoCandidates.filter((item) => !item.alreadyBound && item.group !== 'caution');
    const fallback = rankedAutoCandidates.filter((item) => !item.alreadyBound);
    const source = preferred.length >= desiredCount ? preferred : fallback;
    return source.slice(0, desiredCount).map((item) => item.account.id);
  }, [rankedAutoCandidates]);

  const handleAssignPool = async () => {
    if (!selectedKeyId || poolAction) {
      return;
    }
    if (selectedAccountIds.length === 0) {
      showToast('info', '请先选择至少一个账号投入子池');
      return;
    }
    setPoolAction('assign');
    try {
      const detail = await assignProxyPool(selectedKeyId, {
        userAccountIds: selectedAccountIds,
        providerCode: trimToUndefined(poolForm.providerCode),
      });
      setSelectedPool(detail);
      showToast('success', '子池分配完成');
      await loadProxyCenter();
      await loadSelectedKey(selectedKeyId);
    } catch (e: any) {
      showToast('error', e.message || '子池分配失败');
    } finally {
      setPoolAction(null);
    }
  };

  const handleBindPool = async () => {
    if (!selectedKeyId || poolAction) {
      return;
    }
    if (selectedAccountIds.length === 0) {
      showToast('info', '请先选择至少一个账号投入子池');
      return;
    }
    setPoolAction('bind');
    try {
      const detail = await bindProxyPool(selectedKeyId, {
        userAccountIds: selectedAccountIds,
        providerCode: trimToUndefined(poolForm.providerCode),
      });
      setSelectedPool(detail);
      showToast('success', '子池绑定已追加');
      await loadProxyCenter();
      await loadSelectedKey(selectedKeyId);
    } catch (e: any) {
      showToast('error', e.message || '追加绑定失败');
    } finally {
      setPoolAction(null);
    }
  };

  const handleAutoBindPool = async () => {
    if (!selectedKeyId || poolAction) {
      return;
    }
    let desiredCount = 0;
    try {
      desiredCount = Math.max(parseOptionalPositiveInt(autoPickCount) || 0, 0);
    } catch (error: any) {
      showToast('error', error.message || '自动分配数量不合法');
      return;
    }
    if (desiredCount <= 0) {
      showToast('info', '请输入大于 0 的自动分配数量');
      return;
    }
    const autoAccountIds = pickAutoSelectedAccountIds(desiredCount);
    if (autoAccountIds.length === 0) {
      showToast('info', '当前没有可自动补池的候选账号');
      return;
    }
    setPoolAction('auto_bind');
    try {
      const detail = await bindProxyPool(selectedKeyId, {
        userAccountIds: autoAccountIds,
        providerCode: trimToUndefined(poolForm.providerCode),
      });
      setSelectedAccountIds((prev) => Array.from(new Set([...prev, ...autoAccountIds])));
      setSelectedPool(detail);
      showToast('success', `自动补池完成，本次投入 ${autoAccountIds.length} 个账号`);
      await loadProxyCenter();
      await loadSelectedKey(selectedKeyId);
    } catch (e: any) {
      showToast('error', e.message || '自动补池失败');
    } finally {
      setPoolAction(null);
    }
  };

  const handleRebuildPool = async () => {
    if (!selectedKeyId || poolAction) {
      return;
    }
    if (selectedAccountIds.length === 0) {
      showToast('info', '请先选择至少一个账号投入子池');
      return;
    }
    setPoolAction('rebuild');
    try {
      const detail = await rebuildProxyPool(selectedKeyId, {
        userAccountIds: selectedAccountIds,
        providerCode: trimToUndefined(poolForm.providerCode),
        reason: trimToUndefined(poolForm.reason),
      });
      setSelectedPool(detail);
      showToast('success', '子池重建完成');
      await loadProxyCenter();
      await loadSelectedKey(selectedKeyId);
    } catch (e: any) {
      showToast('error', e.message || '子池重建失败');
    } finally {
      setPoolAction(null);
    }
  };

  const openBindingModal = (binding: ProxyPoolBinding) => {
    setEditingBinding(binding);
    setBindingForm({
      providerCode: binding.providerCode || 'codex',
      bindingRole: binding.bindingRole || 'PRIMARY',
      priority: binding.priority != null ? String(binding.priority) : '100',
      stickyWeight: binding.stickyWeight != null ? String(binding.stickyWeight) : '100',
      status: binding.status || 'ACTIVE',
    });
    setShowBindingModal(true);
  };

  const closeBindingModal = () => {
    if (bindingSaving) {
      return;
    }
    setShowBindingModal(false);
    setEditingBinding(null);
    setBindingForm({
      providerCode: 'codex',
      bindingRole: 'PRIMARY',
      priority: '100',
      stickyWeight: '100',
      status: 'ACTIVE',
    });
  };

  const handleSaveBinding = async () => {
    if (!selectedKeyId || !editingBinding || bindingSaving) {
      return;
    }

    let priority: number | undefined;
    let stickyWeight: number | undefined;
    try {
      priority = parseOptionalPositiveInt(bindingForm.priority);
      stickyWeight = parseOptionalPositiveInt(bindingForm.stickyWeight);
    } catch (error: any) {
      showToast('error', error.message || '绑定参数不合法');
      return;
    }

    setBindingSaving(true);
    try {
      const detail = await updateProxyPoolBinding(selectedKeyId, editingBinding.id, {
        providerCode: trimToUndefined(bindingForm.providerCode),
        bindingRole: trimToUndefined(bindingForm.bindingRole),
        priority,
        stickyWeight,
        status: trimToUndefined(bindingForm.status),
      });
      setSelectedPool(detail);
      showToast('success', '子池绑定已更新');
      await loadProxyCenter();
      await loadSelectedKey(selectedKeyId);
      setShowBindingModal(false);
      setEditingBinding(null);
      setBindingForm({
        providerCode: 'codex',
        bindingRole: 'PRIMARY',
        priority: '100',
        stickyWeight: '100',
        status: 'ACTIVE',
      });
    } catch (e: any) {
      showToast('error', e.message || '子池绑定更新失败');
    } finally {
      setBindingSaving(false);
    }
  };

  const handleRemoveBinding = async (binding: ProxyPoolBinding) => {
    if (!selectedKeyId || bindingMutatingId === binding.id) {
      return;
    }
    const account = accountMap.get(binding.userAccountId);
    const confirmed = window.confirm(`确认将 ${account?.email || `账号 #${binding.userAccountId}`} 从当前子池中移除吗？`);
    if (!confirmed) {
      return;
    }
    setBindingMutatingId(binding.id);
    try {
      const detail = await removeProxyPoolBinding(selectedKeyId, binding.id);
      setSelectedPool(detail);
      showToast('success', '子池绑定已移除');
      await loadProxyCenter();
      await loadSelectedKey(selectedKeyId);
    } catch (e: any) {
      showToast('error', e.message || '子池绑定移除失败');
    } finally {
      setBindingMutatingId(null);
    }
  };

  const handlePreviewImport = async () => {
    if (importPreviewing) {
      return;
    }
    setImportPreviewing(true);
    try {
      const preview = await previewProxyTokenImport();
      setImportPreview(preview);
      if (preview.importableFiles > 0) {
        showToast(
          'success',
          `预扫描完成：可导入 ${preview.importableFiles} 个文件，新建 ${preview.creatableAccounts}，更新 ${preview.updatableAccounts}`
        );
      } else {
        showToast('info', preview.scannedFiles > 0 ? '预扫描完成，但当前没有可导入文件' : '目录中暂无可扫描的 token.json');
      }
    } catch (e: any) {
      showToast('error', e.message || '预扫描失败');
    } finally {
      setImportPreviewing(false);
    }
  };

  const handleConfirmImport = async () => {
    if (importConfirming) {
      return;
    }
    if (importablePreviewItems.length === 0) {
      showToast('info', '请先预扫描并确认至少一个可导入文件');
      return;
    }
    setImportConfirming(true);
    try {
      const result = await confirmProxyTokenImport(importablePreviewItems.map((item) => item.relativePath));
      setImportResult(result);
      setImportPreview(null);
      showToast(
        'success',
        `确认导入完成：新建 ${result.createdAccounts}，更新 ${result.updatedAccounts}，新进池 ${result.enteredPoolCount}`
      );
      await loadProxyCenter();
      if (selectedKeyId) {
        await loadSelectedKey(selectedKeyId);
      }
    } catch (e: any) {
      showToast('error', e.message || '确认导入失败');
    } finally {
      setImportConfirming(false);
    }
  };

  const renderStatusBadge = (status?: string | null) => {
    const tone = getBadgeTone(status);
    return (
      <span className={`badge badge--${tone}`}>
        {status || 'UNKNOWN'}
      </span>
    );
  };

  const renderBindingAccount = (binding: ProxyPoolBinding) => {
    const account = accountMap.get(binding.userAccountId);
    const isPreferred = defaultPreferredBinding?.id === binding.id;
    const isLatestSuccess = latestSuccessfulBinding?.id === binding.id;
    return (
      <div className="proxy-binding-account">
        <div className="proxy-binding-account__title">
          {account?.email || `账号 #${binding.userAccountId}`}
        </div>
        <div className="proxy-binding-account__meta">
          <span>ID {binding.userAccountId}</span>
          {isPreferred && <span className="badge badge--warning">默认首选</span>}
          {isLatestSuccess && <span className="badge badge--success">最近成功</span>}
        </div>
      </div>
    );
  };

  if (pageLoading) {
    return (
      <div style={{ display: 'flex', justifyContent: 'center', padding: 80 }}>
        <div className="spinner" />
      </div>
    );
  }

  return (
    <div className="app-container" style={{ paddingBottom: 48, maxWidth: 1280 }}>
      <div className="toast-container">
        {toasts.map((toast) => (
          <div key={toast.id} className={`toast toast--${toast.type}`}>
            <span>{EMOJI_MAP[toast.type]}</span>
            <span>{toast.message}</span>
          </div>
        ))}
      </div>

      <section className="hero proxy-hero">
        <div className="hero__content">
          <div className="hero__eyebrow">Proxy Workspace · Inspired by CLIProxyAPI / New API</div>
          <h1 className="hero__title">代理中心</h1>
          <p className="hero__subtitle">
            把代理 key、子池编排、运行账号和 `token.json` 目录导入放进同一个前台入口，让商户侧像控制台一样直接操作。
          </p>
          <div className="hero__chips">
            <span className="hero__chip">代理 Key {keys.length}</span>
            <span className="hero__chip">Healthy 子池 {healthyPoolCount}</span>
            <span className="hero__chip">Active Runtime {activeRuntimeCount}</span>
            <span className="hero__chip">候选账号 {accounts.length}</span>
          </div>
          <div className="proxy-hero__actions">
            <button className="btn btn-primary" onClick={() => setShowCreateModal(true)}>
              <span>✨</span>
              <span>新建代理 Key</span>
            </button>
            <button
              className="btn btn-ghost"
              onClick={handlePreviewImport}
              disabled={importPreviewing || importConfirming}
            >
              <span>{importPreviewing ? '预扫描中...' : '预扫描 token.json 目录'}</span>
            </button>
          </div>
        </div>
        <div className="hero__panel">
          <div className="hero__panel-title">推荐操作流</div>
          <ul className="hero__panel-list">
            <li>先配置 `APP_PROXY_POOL_TOKEN_IMPORT_DIR`，把 `token.json` 放到商户目录下。</li>
            <li>先做“预扫描”，确认将新建 / 更新 / 跳过的文件，再执行导入。</li>
            <li>创建代理 Key，再到“子池编排”里挑账号分配或重建。</li>
          </ul>
          <div className="proxy-section-nav">
            <a href="#proxy-keys-section" className="proxy-section-nav__item">Key 管理</a>
            <a href="#proxy-pool-section" className="proxy-section-nav__item">子池编排</a>
            <a href="#proxy-import-section" className="proxy-section-nav__item">目录导入</a>
          </div>
        </div>
      </section>

      <div className="stats-grid">
        <div className="stat-card stat-card--blue">
          <div className="stat-card__label">代理 Key</div>
          <div className="stat-card__value">{keys.length}</div>
        </div>
        <div className="stat-card stat-card--green">
          <div className="stat-card__label">Healthy 子池</div>
          <div className="stat-card__value">{healthyPoolCount}</div>
        </div>
        <div className="stat-card stat-card--purple">
          <div className="stat-card__label">Active Runtime</div>
          <div className="stat-card__value">{activeRuntimeCount}</div>
        </div>
        <div className="stat-card stat-card--blue">
          <div className="stat-card__label">当前子池账号</div>
          <div className="stat-card__value">{selectedPoolAccountCount}</div>
        </div>
      </div>

      <div className="proxy-layout">
        <section id="proxy-keys-section" className="card proxy-card">
          <div className="card-header">
            <div>
              <h2 className="card-title">🔐 代理 Key 管理</h2>
              <p className="proxy-card__sub">
                用 `new-api` 式的概览列表展示每个 key 的额度、状态和子池健康度，点选即可切到右侧详情。
              </p>
            </div>
            <button className="btn btn-secondary btn-sm" onClick={() => setShowCreateModal(true)}>
              新建 Key
            </button>
          </div>

          {keys.length === 0 ? (
            <div className="empty-state">
              <div className="empty-state__icon">🧭</div>
              <div className="empty-state__text">还没有代理 Key</div>
              <div className="empty-state__sub">先创建一个代理 Key，再去编排子池账号。</div>
            </div>
	          ) : (
	            <div className="proxy-key-list">
	              {keys.map((key) => {
	                const keyBindings = keyBindingsMap.get(key.id) || [];
	                const preferredBinding = keyBindings[0];
	                return (
	                  <button
	                    key={key.id}
	                    type="button"
	                    className={`proxy-key-row ${selectedKeyId === key.id ? 'proxy-key-row--active' : ''}`}
	                    onClick={() => setSelectedKeyId(key.id)}
	                  >
	                    <div className="proxy-key-row__main">
	                      <div className="proxy-key-row__title">{key.name}</div>
	                      <div className="proxy-key-row__meta">
	                        <span>{key.keyPrefix}</span>
	                        <span>{key.providerScope || 'codex'}</span>
	                        <span>绑定 {keyBindings.length} 个账号</span>
	                        <span>剩余额度 {key.quotaRemaining ?? '-'}</span>
	                      </div>
	                      {preferredBinding && (
	                        <div className="proxy-key-row__sub">
	                          首选账号：{accountMap.get(preferredBinding.userAccountId)?.email || `账号 #${preferredBinding.userAccountId}`}
	                        </div>
	                      )}
	                    </div>
	                    <div className="proxy-key-row__status">
	                      {renderStatusBadge(key.status)}
	                      {renderStatusBadge(key.poolStatus)}
	                    </div>
	                  </button>
	                );
	              })}
	            </div>
	          )}

          <div className="proxy-key-table">
            <div className="table-wrapper">
              <table>
                <thead>
	                  <tr>
	                    <th>名称</th>
	                    <th>Key 前缀</th>
	                    <th>子池账号</th>
	                    <th>Key 状态</th>
	                    <th>池状态</th>
	                    <th>剩余额度</th>
                    <th>最近使用</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
	                  {keys.map((key) => {
	                    const keyBindings = keyBindingsMap.get(key.id) || [];
	                    return (
	                      <tr key={`table_${key.id}`}>
	                        <td>{key.name}</td>
	                        <td><span className="key-value">{key.keyPrefix}</span></td>
	                        <td>{keyBindings.length}</td>
	                        <td>{renderStatusBadge(key.status)}</td>
	                        <td>{renderStatusBadge(key.poolStatus)}</td>
	                        <td>{key.quotaRemaining ?? '-'}</td>
	                        <td>{formatDateTime(key.lastUsedAt)}</td>
	                        <td>
	                          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
	                            <button className="btn btn-ghost btn-sm" onClick={() => setSelectedKeyId(key.id)}>
	                              查看详情
	                            </button>
	                            <button className="btn btn-ghost btn-sm" onClick={() => void openEditModal(key.id)}>
	                              编辑
	                            </button>
	                            <button
	                              className="btn btn-ghost btn-sm"
	                              disabled={togglingKeyId === key.id}
	                              onClick={() => void handleToggleKey(key)}
	                            >
	                              {togglingKeyId === key.id
	                                ? '处理中...'
	                                : (key.status || '').toUpperCase() === 'DISABLED' ? '启用' : '禁用'}
	                            </button>
	                          </div>
	                        </td>
	                      </tr>
	                    );
	                  })}
	                </tbody>
	              </table>
	            </div>
          </div>
        </section>

        <aside className="proxy-side-stack">
          <section className="card proxy-card">
            <div className="card-header">
              <div>
                <h2 className="card-title">🧾 Key 详情</h2>
                <p className="proxy-card__sub">选中某个代理 Key 后，右侧展示限流、并发、模型范围和运行状态。</p>
              </div>
	              {selectedKeyDetail && (
	                <div className="proxy-inline-actions">
	                  <button
	                    className="btn btn-ghost btn-sm"
	                    onClick={() => void copyText(selectedKeyDetail.keyPrefix, 'Key 前缀已复制')}
	                  >
	                    复制前缀
	                  </button>
	                  <button
	                    className="btn btn-ghost btn-sm"
	                    onClick={() => void openEditModal(selectedKeyDetail.id)}
	                  >
	                    编辑 Key
	                  </button>
	                </div>
	              )}
            </div>

            {detailLoading ? (
              <div style={{ display: 'flex', justifyContent: 'center', padding: 48 }}>
                <div className="spinner" />
              </div>
            ) : !selectedKeyDetail ? (
              <div className="empty-state" style={{ padding: 40 }}>
                <div className="empty-state__icon">📌</div>
                <div className="empty-state__text">请先选择一个代理 Key</div>
              </div>
            ) : (
              <>
                <div className="proxy-detail-grid">
                  <div className="proxy-detail-item">
                    <span>名称</span>
                    <strong>{selectedKeyDetail.name}</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>Key 前缀</span>
                    <strong>{selectedKeyDetail.keyPrefix}</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>Provider Scope</span>
                    <strong>{selectedKeyDetail.providerScope || 'codex'}</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>限流 / 并发</span>
                    <strong>{selectedKeyDetail.rateLimitPerMinute || '-'} rpm / {selectedKeyDetail.maxConcurrency || '-'} 并发</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>Key 状态</span>
                    <strong>{selectedKeyDetail.status || '-'}</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>池状态</span>
                    <strong>{selectedKeyDetail.poolStatus || '-'}</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>额度剩余</span>
                    <strong>{selectedKeyDetail.quotaRemaining ?? '-'}</strong>
                  </div>
	                  <div className="proxy-detail-item">
	                    <span>过期时间</span>
	                    <strong>{formatDateTime(selectedKeyDetail.expiresAt)}</strong>
	                  </div>
	                  <div className="proxy-detail-item">
	                    <span>子池账号数</span>
	                    <strong>{(keyBindingsMap.get(selectedKeyDetail.id) || []).length}</strong>
	                  </div>
	                  <div className="proxy-detail-item">
	                    <span>共享账号数</span>
	                    <strong>
	                      {(keyBindingsMap.get(selectedKeyDetail.id) || []).filter((binding) => (accountBindingsMap.get(binding.userAccountId)?.length || 0) > 1).length}
	                    </strong>
	                  </div>
	                </div>

                <div className="proxy-routing-summary">
                  <div className="proxy-routing-card proxy-routing-card--warning">
                    <span>默认首选账号</span>
                    <strong>{describeBindingAccount(defaultPreferredBinding, accountMap)}</strong>
                    <small>
                      {defaultPreferredBinding
                        ? `${formatBindingRoleLabel(defaultPreferredBinding.bindingRole)} · 优先级 ${defaultPreferredBinding.priority ?? '-'}`
                        : '当前还没有绑定账号，先去下方“子池编排”做初始分配。'}
                    </small>
                  </div>
                  <div className="proxy-routing-card proxy-routing-card--success">
                    <span>最近成功账号</span>
                    <strong>{describeBindingAccount(latestSuccessfulBinding, accountMap)}</strong>
                    <small>
                      {latestSuccessfulBinding
                        ? `${formatDateTime(latestSuccessfulBinding.lastSuccessAt)} · 实际命中会受模型、重试与故障切换影响`
                        : '当前还没有成功请求记录，暂时无法判断最近实际命中账号。'}
                    </small>
                  </div>
                </div>

                <div className="proxy-routing-hint">
                  同一个 Key 并不是永久固定在单一账号上。系统会按优先级、模型粘性和失败切换来选择子池中的账号，
                  所以上面展示的是“默认首选账号”和“最近成功账号”两个最实用的判断视角。
                </div>

                {selectedKeyDetail.modelLimitsJson && (
                  <div className="proxy-code-block">
                    <div className="proxy-code-block__title">模型限制</div>
                    <pre>{selectedKeyDetail.modelLimitsJson}</pre>
                  </div>
                )}
              </>
            )}
          </section>

          <section id="proxy-import-section" className="card proxy-card">
            <div className="card-header">
              <div>
                <h2 className="card-title">📥 token.json 目录导入</h2>
                <p className="proxy-card__sub">借鉴 CLIProxyAPI 的文件目录思路，把目录里的账号批量投入本项目账号池。</p>
              </div>
              <button className="btn btn-ghost btn-sm" onClick={() => void loadProxyCenter()}>
                刷新配置
              </button>
            </div>

            <div className="proxy-import-grid">
              <div className="proxy-import-item">
                <span>根目录</span>
                <strong>{importConfig?.tokenImportDir || '未配置'}</strong>
              </div>
              <div className="proxy-import-item">
                <span>商户目录</span>
                <strong>{importConfig?.merchantDirectory || '未生成'}</strong>
              </div>
              <div className="proxy-import-item">
                <span>目录布局</span>
                <strong>{importConfig?.expectedLayout || '-'}</strong>
              </div>
              <div className="proxy-import-item">
                <span>状态</span>
                <strong>
                  {importConfig?.configured
                    ? (importConfig.merchantDirectoryExists ? '可扫描' : '待创建商户目录')
                    : '待配置环境变量'}
                </strong>
              </div>
            </div>

            <div className="proxy-inline-actions">
              {importConfig?.merchantDirectory && (
                <button
                  className="btn btn-ghost btn-sm"
                  onClick={() => void copyText(importConfig.merchantDirectory || '', '商户目录已复制')}
                >
                  复制商户目录
                </button>
              )}
              <button
                className="btn btn-secondary btn-sm"
                onClick={handlePreviewImport}
                disabled={importPreviewing || importConfirming}
              >
                {importPreviewing ? '预扫描中...' : '预扫描'}
              </button>
              <button
                className="btn btn-primary btn-sm"
                onClick={handleConfirmImport}
                disabled={importConfirming || importablePreviewItems.length === 0}
              >
                {importConfirming ? '导入中...' : `确认导入${importablePreviewItems.length > 0 ? ` (${importablePreviewItems.length})` : ''}`}
              </button>
            </div>

            {importPreview && (
              <>
                <div className="proxy-panel-title-row" style={{ marginTop: 18 }}>
                  <h3>预扫描结果</h3>
                  <span>{importPreview.scannedFiles} 个文件</span>
                </div>
                <div className="proxy-import-result">
                  <div>扫描文件：{importPreview.scannedFiles}</div>
                  <div>可导入：{importPreview.importableFiles}</div>
                  <div>将新建：{importPreview.creatableAccounts}</div>
                  <div>将更新：{importPreview.updatableAccounts}</div>
                  <div>将跳过：{importPreview.skippedFiles}</div>
                </div>
                <div className="proxy-preview-list">
                  {importPreview.items.map((item, index) => (
                    <div
                      key={`${item.relativePath || item.fileName || 'preview'}-${index}`}
                      className={`proxy-preview-card proxy-preview-card--${getImportActionTone(item.action)}`}
                    >
                      <div className="proxy-preview-card__header">
                        <div className="proxy-preview-card__title">
                          <strong>{item.fileName || item.relativePath || '未命名文件'}</strong>
                          <span>{item.relativePath || '-'}</span>
                        </div>
                        <span className={`badge badge--${getImportActionTone(item.action)}`}>
                          {formatImportActionLabel(item.action)}
                        </span>
                      </div>
                      <div className="proxy-preview-card__meta">
                        {item.email && <span>{item.email}</span>}
                        {item.existingAccountId && <span>账号 #{item.existingAccountId}</span>}
                        {item.alreadyInPool && <span>已在号池</span>}
                        {!item.alreadyInPool && item.currentPoolState && <span>{formatPoolStateLabel(item.currentPoolState)}</span>}
                        {item.planType && <span>{formatPlanLabel(item.planType)}</span>}
                        {item.tokenFamily && <span>{item.tokenFamily}</span>}
                        {item.expiresAt && <span>过期 {formatDateTime(item.expiresAt)}</span>}
                        {item.reason && <span>{item.reason}</span>}
                      </div>
                    </div>
                  ))}
                </div>
              </>
            )}

            {importResult && (
              <div className="proxy-import-result" style={{ marginTop: 18 }}>
                <div>确认文件：{importResult.scannedFiles}</div>
                <div>新建账号：{importResult.createdAccounts}</div>
                <div>更新账号：{importResult.updatedAccounts}</div>
                <div>新进池：{importResult.enteredPoolCount}</div>
                <div>已在池中：{importResult.alreadyInPoolCount}</div>
                <div>跳过文件：{importResult.skippedFiles}</div>
              </div>
            )}
          </section>
        </aside>
      </div>

      <section id="proxy-pool-section" className="card proxy-card" style={{ marginTop: 22 }}>
        <div className="card-header">
          <div>
            <h2 className="card-title">🧠 子池编排</h2>
            <p className="proxy-card__sub">
              像 CLIProxyAPI Business 一样，把可用账号挑进指定 key 的子池，支持初始分配与手动重建。
            </p>
          </div>
          {selectedKeyDetail && (
            <div className="proxy-selected-key">
              当前 Key：<strong>{selectedKeyDetail.name}</strong>
            </div>
          )}
        </div>

        {!selectedKeyId ? (
          <div className="empty-state">
            <div className="empty-state__icon">🧩</div>
            <div className="empty-state__text">暂无可操作的代理 Key</div>
          </div>
	        ) : (
	          <>
	            <div className="proxy-toolbar">
	              <div className="proxy-toolbar__fields">
                <label className="form-label" style={{ marginBottom: 0 }}>
                  Provider Code
                </label>
                <input
                  className="form-input"
                  style={{ width: 160 }}
                  value={poolForm.providerCode}
                  onChange={(e) => setPoolForm((prev) => ({ ...prev, providerCode: e.target.value }))}
                  placeholder="codex"
                />
                <label className="form-label" style={{ marginBottom: 0 }}>
                  重建原因
                </label>
	                <input
	                  className="form-input"
	                  style={{ minWidth: 220 }}
	                  value={poolForm.reason}
	                  onChange={(e) => setPoolForm((prev) => ({ ...prev, reason: e.target.value }))}
	                  placeholder="manual_rebuild"
	                />
	                <label className="form-label" style={{ marginBottom: 0 }}>
	                  自动补池数
	                </label>
	                <input
	                  className="form-input"
	                  style={{ width: 100 }}
	                  value={autoPickCount}
	                  onChange={(e) => setAutoPickCount(e.target.value)}
	                  placeholder="3"
	                />
	              </div>
	              <div className="proxy-toolbar__actions">
	                <button className="btn btn-ghost btn-sm" onClick={() => setSelectedAccountIds(filteredAccounts.map((item) => item.id))}>
	                  全选筛选结果
	                </button>
	                <button className="btn btn-ghost btn-sm" onClick={() => setSelectedAccountIds([])}>
	                  清空选择
	                </button>
	                {(selectedPool?.bindings.length || 0) === 0 && (
	                  <button className="btn btn-secondary btn-sm" onClick={handleAssignPool} disabled={poolAction !== null}>
	                    {poolAction === 'assign' ? '分配中...' : '初始分配'}
	                  </button>
	                )}
	                <button className="btn btn-secondary btn-sm" onClick={handleBindPool} disabled={poolAction !== null}>
	                  {poolAction === 'bind' ? '追加中...' : '追加绑定'}
	                </button>
	                <button className="btn btn-ghost btn-sm" onClick={handleAutoBindPool} disabled={poolAction !== null}>
	                  {poolAction === 'auto_bind' ? '自动补池中...' : '自动补池'}
	                </button>
	                <button className="btn btn-primary btn-sm" onClick={handleRebuildPool} disabled={poolAction !== null}>
	                  {poolAction === 'rebuild' ? '重建中...' : '手动重建子池'}
	                </button>
	              </div>
	            </div>

            <div className="proxy-pool-grid">
              <div className="proxy-pool-candidates">
                <div className="proxy-panel-title-row">
                  <h3>候选账号</h3>
                  <span>已选 {selectedAccountIds.length} 个</span>
                </div>
                <div className="proxy-inline-actions" style={{ marginBottom: 12 }}>
                  <input
                    className="form-input"
                    value={accountSearch}
                    onChange={(e) => setAccountSearch(e.target.value)}
                    placeholder="按邮箱 / 账号 ID 搜索"
                  />
                </div>
                <div className="proxy-account-list">
                  {candidateGroups.map((group) => (
                    <div key={group.key} className="proxy-candidate-group">
                      <div className="proxy-candidate-group__header">
                        <div>
                          <strong>{group.title}</strong>
                          <p>{group.description}</p>
                        </div>
                        <span className={`badge badge--${group.tone}`}>{group.items.length}</span>
                      </div>
	                      <div className="proxy-candidate-group__list">
	                        {group.items.map((recommendation) => {
	                          const { account, runtime } = recommendation;
	                          const relatedBindings = accountBindingsMap.get(account.id) || [];
	                          return (
	                            <label
	                              key={account.id}
                              className={`proxy-account-card proxy-account-card--${recommendation.group} ${selectedAccountIds.includes(account.id) ? 'proxy-account-card--selected' : ''}`}
                            >
                              <input
                                type="checkbox"
                                checked={selectedAccountIds.includes(account.id)}
                                onChange={() => toggleAccountSelection(account.id)}
                              />
                              <div className="proxy-account-card__body">
                                <div className="proxy-account-card__header">
                                  <div className="proxy-account-card__title">{account.email}</div>
                                  {recommendation.alreadyBound && (
                                    <span className="badge badge--success">当前已绑定</span>
                                  )}
                                </div>
	                                <div className="proxy-account-card__meta">
	                                  <span>ID {account.id}</span>
	                                  <span>{getTokenStateLabel(account.expiresAt)}</span>
	                                  <span>{formatPlanLabel(account.primaryPlanType)}</span>
	                                  <span>{formatPoolStateLabel(account.poolState)}</span>
	                                  <span>已绑 {relatedBindings.length} 个 Key</span>
	                                </div>
	                                <div className="proxy-account-card__meta">
	                                  <span>过期：{formatDateTime(account.expiresAt)}</span>
	                                  <span>{runtime?.runtimeStatus ? `Runtime ${runtime.runtimeStatus}` : '未建立 runtime'}</span>
	                                  {typeof runtime?.healthScore === 'number' && <span>健康度 {runtime.healthScore}</span>}
                                  {(runtime?.recent429Count || 0) > 0 && <span>429 {runtime?.recent429Count}</span>}
                                </div>
                                <div className="proxy-account-card__signals">
                                  {recommendation.notes.slice(0, 3).map((note) => (
                                    <span key={`${account.id}-${note}`} className="proxy-signal proxy-signal--positive">
                                      {note}
                                    </span>
                                  ))}
                                  {recommendation.warnings.slice(0, 3).map((warning) => (
                                    <span
                                      key={`${account.id}-${warning}`}
                                      className={`proxy-signal proxy-signal--${recommendation.group === 'caution' ? 'danger' : 'warning'}`}
                                    >
	                                      {warning}
	                                    </span>
	                                  ))}
	                                </div>
	                                {relatedBindings.length > 0 && (
	                                  <div className="proxy-account-card__signals">
	                                    {relatedBindings.slice(0, 4).map((binding) => (
	                                      <span key={`${account.id}-${binding.id}`} className="proxy-signal proxy-signal--neutral">
	                                        {keyNameMap.get(binding.proxyApiKeyId) || `Key #${binding.proxyApiKeyId}`}
	                                      </span>
	                                    ))}
	                                    {relatedBindings.length > 4 && (
	                                      <span className="proxy-signal proxy-signal--neutral">+{relatedBindings.length - 4}</span>
	                                    )}
	                                  </div>
	                                )}
	                              </div>
	                            </label>
	                          );
                        })}
                      </div>
                    </div>
                  ))}
                  {candidateGroups.length === 0 && (
                    <div className="empty-state" style={{ padding: 32 }}>
                      <div className="empty-state__text">没有匹配的账号</div>
                    </div>
                  )}
                </div>
              </div>

              <div className="proxy-pool-state">
                <div className="proxy-panel-title-row">
                  <h3>当前绑定</h3>
                  <span>{selectedPool?.bindings.length || 0} 个账号</span>
                </div>
                <div className="table-wrapper">
	                  <table>
	                    <thead>
	                      <tr>
	                        <th>账号</th>
	                        <th>角色</th>
	                        <th>状态</th>
	                        <th>定位</th>
	                        <th>Provider</th>
	                        <th>失败窗</th>
	                        <th>最近成功</th>
	                        <th>操作</th>
	                      </tr>
	                    </thead>
	                    <tbody>
                      {(selectedPool?.bindings || []).map((binding) => {
                        const isPreferred = defaultPreferredBinding?.id === binding.id;
                        const isLatestSuccess = latestSuccessfulBinding?.id === binding.id;
                        return (
                        <tr
                          key={binding.id}
                          className={[
                            isPreferred ? 'proxy-binding-row--preferred' : '',
                            isLatestSuccess ? 'proxy-binding-row--recent' : '',
                          ].filter(Boolean).join(' ')}
	                        >
	                          <td>{renderBindingAccount(binding)}</td>
	                          <td>{`${formatBindingRoleLabel(binding.bindingRole)} / P${binding.priority ?? '-'}`}</td>
	                          <td>{renderStatusBadge(binding.status)}</td>
	                          <td>
	                            <div className="proxy-binding-markers">
	                              {isPreferred && <span className="badge badge--warning">默认首选</span>}
	                              {isLatestSuccess && <span className="badge badge--success">最近成功</span>}
	                              {!isPreferred && !isLatestSuccess && <span className="proxy-binding-markers__empty">-</span>}
	                            </div>
	                          </td>
	                          <td>{binding.providerCode || '-'}</td>
	                          <td>{binding.failureCountWindow ?? 0}</td>
	                          <td>{formatDateTime(binding.lastSuccessAt)}</td>
	                          <td>
	                            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
	                              <button className="btn btn-ghost btn-sm" onClick={() => openBindingModal(binding)}>
	                                编辑
	                              </button>
	                              <button
	                                className="btn btn-ghost btn-sm"
	                                disabled={bindingMutatingId === binding.id}
	                                onClick={() => void handleRemoveBinding(binding)}
	                              >
	                                {bindingMutatingId === binding.id ? '移除中...' : '移除'}
	                              </button>
	                            </div>
	                          </td>
	                        </tr>
	                        );
	                      })}
	                      {(selectedPool?.bindings || []).length === 0 && (
	                        <tr>
	                          <td colSpan={8} style={{ color: 'var(--text-muted)' }}>当前 key 还没有分配任何账号</td>
	                        </tr>
	                      )}
	                    </tbody>
	                  </table>
                </div>

                <div className="proxy-panel-title-row" style={{ marginTop: 18 }}>
                  <h3>运行状态</h3>
                  <span>{selectedPool?.runtimes.length || 0} 条 runtime</span>
                </div>
                <div className="table-wrapper">
                  <table>
                    <thead>
                      <tr>
                        <th>账号 ID</th>
                        <th>状态</th>
                        <th>健康度</th>
                        <th>并发</th>
                        <th>429</th>
                        <th>更新时间</th>
                      </tr>
                    </thead>
                    <tbody>
                      {(selectedPool?.runtimes || []).map((runtime) => (
                        <tr key={runtime.id}>
                          <td>{runtime.userAccountId}</td>
                          <td>{renderStatusBadge(runtime.runtimeStatus)}</td>
                          <td>{runtime.healthScore ?? '-'}</td>
                          <td>{runtime.currentConcurrency ?? 0}</td>
                          <td>{runtime.recent429Count ?? 0}</td>
                          <td>{formatDateTime(runtime.updatedAt)}</td>
                        </tr>
                      ))}
                      {(selectedPool?.runtimes || []).length === 0 && (
                        <tr>
                          <td colSpan={6} style={{ color: 'var(--text-muted)' }}>当前 key 暂无 runtime 数据</td>
                        </tr>
                      )}
	                    </tbody>
	                  </table>
	                </div>

	                <div className="proxy-panel-title-row" style={{ marginTop: 18 }}>
	                  <h3>号池与子池关系</h3>
	                  <span>{accountRelationRows.length} 个池账号</span>
	                </div>
	                <div className="table-wrapper">
	                  <table>
	                    <thead>
	                      <tr>
	                        <th>账号</th>
	                        <th>套餐 / Pool</th>
	                        <th>Runtime</th>
	                        <th>已绑定 Key</th>
	                        <th>操作</th>
	                      </tr>
	                    </thead>
	                    <tbody>
	                      {accountRelationRows.map(({ account, runtime, bindings }) => (
	                        <tr key={`relation_${account.id}`}>
	                          <td>
	                            <div className="proxy-binding-account">
	                              <div className="proxy-binding-account__title">{account.email}</div>
	                              <div className="proxy-binding-account__meta">
	                                <span>ID {account.id}</span>
	                                <span>过期 {formatDateTime(account.expiresAt)}</span>
	                              </div>
	                            </div>
	                          </td>
	                          <td>
	                            <div className="proxy-binding-markers">
	                              <span>{formatPlanLabel(account.primaryPlanType)}</span>
	                              <span>{formatPoolStateLabel(account.poolState)}</span>
	                            </div>
	                          </td>
	                          <td>{runtime?.runtimeStatus || '未建立 runtime'}</td>
	                          <td>
	                            <div className="proxy-binding-markers">
	                              {bindings.length > 0 ? bindings.map((binding) => (
	                                <span key={`relation_binding_${binding.id}`} className="badge badge--warning">
	                                  {(keyNameMap.get(binding.proxyApiKeyId) || `Key #${binding.proxyApiKeyId}`)}
	                                </span>
	                              )) : <span className="proxy-binding-markers__empty">未绑定任何子池</span>}
	                            </div>
	                          </td>
	                          <td>
	                            <button className="btn btn-ghost btn-sm" onClick={() => toggleAccountSelection(account.id)}>
	                              {selectedAccountIds.includes(account.id) ? '取消选择' : '加入选择'}
	                            </button>
	                          </td>
	                        </tr>
	                      ))}
	                      {accountRelationRows.length === 0 && (
	                        <tr>
	                          <td colSpan={5} style={{ color: 'var(--text-muted)' }}>当前还没有已进池账号</td>
	                        </tr>
	                      )}
	                    </tbody>
	                  </table>
	                </div>
	              </div>
	            </div>
	          </>
        )}
      </section>

	      {showCreateModal && (
	        <div className="modal-overlay" onClick={closeCreateModal}>
	          <div className="modal proxy-modal" onClick={(e) => e.stopPropagation()}>
            <div className="modal-title">✨ 新建代理 Key</div>
            {!createdKey ? (
              <>
                <div className="form-group">
                  <label className="form-label">Key 名称</label>
                  <input
                    className="form-input"
                    value={createForm.name}
                    onChange={(e) => setCreateForm((prev) => ({ ...prev, name: e.target.value }))}
                    placeholder="例如：Team 池 - 华东"
                  />
                </div>
                <div className="form-row">
                  <div className="form-group">
                    <label className="form-label">额度总量</label>
                    <input
                      className="form-input"
                      value={createForm.quotaTotal}
                      onChange={(e) => setCreateForm((prev) => ({ ...prev, quotaTotal: e.target.value }))}
                      placeholder="可留空"
                    />
                  </div>
                  <div className="form-group">
                    <label className="form-label">Provider Scope</label>
                    <input
                      className="form-input"
                      value={createForm.providerScope}
                      onChange={(e) => setCreateForm((prev) => ({ ...prev, providerScope: e.target.value }))}
                      placeholder="codex"
                    />
                  </div>
                </div>
                <div className="form-row">
                  <div className="form-group">
                    <label className="form-label">每分钟限流</label>
                    <input
                      className="form-input"
                      value={createForm.rateLimitPerMinute}
                      onChange={(e) => setCreateForm((prev) => ({ ...prev, rateLimitPerMinute: e.target.value }))}
                    />
                  </div>
                  <div className="form-group">
                    <label className="form-label">最大并发</label>
                    <input
                      className="form-input"
                      value={createForm.maxConcurrency}
                      onChange={(e) => setCreateForm((prev) => ({ ...prev, maxConcurrency: e.target.value }))}
                    />
                  </div>
                </div>
                <div className="form-group">
                  <label className="form-label">过期时间</label>
                  <input
                    type="datetime-local"
                    className="form-input"
                    value={createForm.expiresAt}
                    onChange={(e) => setCreateForm((prev) => ({ ...prev, expiresAt: e.target.value }))}
                  />
                </div>
                <div className="form-group">
                  <label className="form-label">模型限制 JSON</label>
                  <textarea
                    className="form-input"
                    style={{ minHeight: 96, resize: 'vertical' }}
                    value={createForm.modelLimitsJson}
                    onChange={(e) => setCreateForm((prev) => ({ ...prev, modelLimitsJson: e.target.value }))}
                    placeholder='例如：{"gpt-4o-mini": 200000}'
                  />
                </div>

                <div className="modal-actions">
                  <button className="btn btn-ghost" onClick={closeCreateModal}>取消</button>
                  <button className="btn btn-primary" onClick={handleCreateKey} disabled={creating}>
                    {creating ? '创建中...' : '创建代理 Key'}
                  </button>
                </div>
              </>
            ) : (
              <>
                <div className="proxy-created-key">
                  <div className="proxy-created-key__label">请立即保存新生成的 raw key</div>
                  <code>{createdKey.rawKey}</code>
                </div>
                <div className="proxy-detail-grid" style={{ marginTop: 16 }}>
                  <div className="proxy-detail-item">
                    <span>Key 前缀</span>
                    <strong>{createdKey.keyPrefix}</strong>
                  </div>
                  <div className="proxy-detail-item">
                    <span>额度剩余</span>
                    <strong>{createdKey.quotaRemaining ?? '-'}</strong>
                  </div>
                </div>
                <div className="modal-actions">
                  <button
                    className="btn btn-ghost"
                    onClick={() => void copyText(createdKey.rawKey, 'Raw key 已复制')}
                  >
                    复制 Raw Key
                  </button>
                  <button className="btn btn-primary" onClick={closeCreateModal}>完成</button>
                </div>
              </>
            )}
	          </div>
	        </div>
	      )}

	      {showEditModal && (
	        <div className="modal-overlay" onClick={closeEditModal}>
	          <div className="modal proxy-modal" onClick={(e) => e.stopPropagation()}>
	            <div className="modal-title">🛠 编辑代理 Key</div>
	            {editLoading ? (
	              <div style={{ display: 'flex', justifyContent: 'center', padding: 48 }}>
	                <div className="spinner" />
	              </div>
	            ) : (
	              <>
	                <div className="form-group">
	                  <label className="form-label">Key 名称</label>
	                  <input
	                    className="form-input"
	                    value={editForm.name}
	                    onChange={(e) => setEditForm((prev) => ({ ...prev, name: e.target.value }))}
	                    placeholder="例如：Team 池 - 华东"
	                  />
	                </div>
	                <div className="form-row">
	                  <div className="form-group">
	                    <label className="form-label">额度总量</label>
	                    <input
	                      className="form-input"
	                      value={editForm.quotaTotal}
	                      onChange={(e) => setEditForm((prev) => ({ ...prev, quotaTotal: e.target.value }))}
	                      placeholder="留空则保持原值"
	                    />
	                  </div>
	                  <div className="form-group">
	                    <label className="form-label">Provider Scope</label>
	                    <input
	                      className="form-input"
	                      value={editForm.providerScope}
	                      onChange={(e) => setEditForm((prev) => ({ ...prev, providerScope: e.target.value }))}
	                      placeholder="codex"
	                    />
	                  </div>
	                </div>
	                <div className="form-row">
	                  <div className="form-group">
	                    <label className="form-label">每分钟限流</label>
	                    <input
	                      className="form-input"
	                      value={editForm.rateLimitPerMinute}
	                      onChange={(e) => setEditForm((prev) => ({ ...prev, rateLimitPerMinute: e.target.value }))}
	                    />
	                  </div>
	                  <div className="form-group">
	                    <label className="form-label">最大并发</label>
	                    <input
	                      className="form-input"
	                      value={editForm.maxConcurrency}
	                      onChange={(e) => setEditForm((prev) => ({ ...prev, maxConcurrency: e.target.value }))}
	                    />
	                  </div>
	                </div>
	                <div className="form-group">
	                  <label className="form-label">过期时间</label>
	                  <input
	                    type="datetime-local"
	                    className="form-input"
	                    value={editForm.expiresAt}
	                    onChange={(e) => setEditForm((prev) => ({ ...prev, expiresAt: e.target.value }))}
	                  />
	                </div>
	                <div className="form-group">
	                  <label className="form-label">模型限制 JSON</label>
	                  <textarea
	                    className="form-input"
	                    style={{ minHeight: 96, resize: 'vertical' }}
	                    value={editForm.modelLimitsJson}
	                    onChange={(e) => setEditForm((prev) => ({ ...prev, modelLimitsJson: e.target.value }))}
	                    placeholder='例如：{"gpt-4o-mini": 200000}'
	                  />
	                </div>

	                <div className="modal-actions">
	                  <button className="btn btn-ghost" onClick={closeEditModal}>取消</button>
	                  <button className="btn btn-primary" onClick={handleUpdateKey} disabled={savingEdit}>
	                    {savingEdit ? '保存中...' : '保存修改'}
	                  </button>
	                </div>
	              </>
	            )}
	          </div>
	        </div>
	      )}

	      {showBindingModal && editingBinding && (
	        <div className="modal-overlay" onClick={closeBindingModal}>
	          <div className="modal proxy-modal proxy-modal--narrow" onClick={(e) => e.stopPropagation()}>
	            <div className="modal-title">🧷 编辑子池绑定</div>
	            <div className="proxy-detail-grid" style={{ marginBottom: 16 }}>
	              <div className="proxy-detail-item">
	                <span>账号</span>
	                <strong>{accountMap.get(editingBinding.userAccountId)?.email || `账号 #${editingBinding.userAccountId}`}</strong>
	              </div>
	              <div className="proxy-detail-item">
	                <span>绑定 ID</span>
	                <strong>{editingBinding.id}</strong>
	              </div>
	            </div>
	            <div className="form-row">
	              <div className="form-group">
	                <label className="form-label">Provider Code</label>
	                <input
	                  className="form-input"
	                  value={bindingForm.providerCode}
	                  onChange={(e) => setBindingForm((prev) => ({ ...prev, providerCode: e.target.value }))}
	                />
	              </div>
	              <div className="form-group">
	                <label className="form-label">角色</label>
	                <select
	                  className="form-input"
	                  value={bindingForm.bindingRole}
	                  onChange={(e) => setBindingForm((prev) => ({ ...prev, bindingRole: e.target.value }))}
	                >
	                  <option value="PRIMARY">PRIMARY</option>
	                  <option value="SECONDARY">SECONDARY</option>
	                  <option value="HOT_STANDBY">HOT_STANDBY</option>
	                </select>
	              </div>
	            </div>
	            <div className="form-row">
	              <div className="form-group">
	                <label className="form-label">优先级</label>
	                <input
	                  className="form-input"
	                  value={bindingForm.priority}
	                  onChange={(e) => setBindingForm((prev) => ({ ...prev, priority: e.target.value }))}
	                />
	              </div>
	              <div className="form-group">
	                <label className="form-label">粘性权重</label>
	                <input
	                  className="form-input"
	                  value={bindingForm.stickyWeight}
	                  onChange={(e) => setBindingForm((prev) => ({ ...prev, stickyWeight: e.target.value }))}
	                />
	              </div>
	            </div>
	            <div className="form-group">
	              <label className="form-label">状态</label>
	              <select
	                className="form-input"
	                value={bindingForm.status}
	                onChange={(e) => setBindingForm((prev) => ({ ...prev, status: e.target.value }))}
	              >
	                <option value="ACTIVE">{formatBindingStatusLabel('ACTIVE')}</option>
	                <option value="COOLING">{formatBindingStatusLabel('COOLING')}</option>
	                <option value="DRAINING">{formatBindingStatusLabel('DRAINING')}</option>
	              </select>
	            </div>
	            <div className="modal-actions">
	              <button className="btn btn-ghost" onClick={closeBindingModal}>取消</button>
	              <button className="btn btn-primary" onClick={handleSaveBinding} disabled={bindingSaving}>
	                {bindingSaving ? '保存中...' : '保存绑定'}
	              </button>
	            </div>
	          </div>
	        </div>
	      )}
	    </div>
	  );
	}
