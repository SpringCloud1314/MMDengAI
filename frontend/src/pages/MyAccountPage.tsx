import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { getAccountHistory, downloadBulkTokens, downloadToken, enterAccountsToPool, importTokenFilesToPool, refreshToken } from '../api/accountsApi';
import { getRegistrationTaskBatchDetail, listRegistrationTaskBatches } from '../api/registrationApi';
import {
  fetchSyncAccounts,
  fetchImportLogs,
  fetchSyncToken,
  importSyncAccounts,
} from '../api/sync';
import type { SyncAccount, SyncImportLog, SyncTokenResponse } from '../api/sync';
import type { AccountHistoryItem, AccountTokenFileImportResult } from '../types/accounts';
import type { PageResult } from '../types';
import { formatDateTime, parseDateTime } from '../utils/dateTime';

type ToastType = 'success' | 'error' | 'info';
interface Toast {
  id: number;
  type: ToastType;
  message: string;
}
const EMOJI_MAP: Record<ToastType, string> = { success: '✅', error: '❌', info: 'ℹ️' };

export default function MyAccountPage() {
  const [history, setHistory] = useState<AccountHistoryItem[]>([]);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(0);
  const [totalRecords, setTotalRecords] = useState(0);
  const [selectedAccountIds, setSelectedAccountIds] = useState<number[]>([]);
  const [bulkDownloading, setBulkDownloading] = useState(false);
  const [poolEntering, setPoolEntering] = useState(false);
  const [selectingLatestBatch, setSelectingLatestBatch] = useState(false);
  const [syncAccounts, setSyncAccounts] = useState<SyncAccount[]>([]);
  const [syncLoading, setSyncLoading] = useState(false);
  const [importLogs, setImportLogs] = useState<SyncImportLog[]>([]);
  const [logsLoading, setLogsLoading] = useState(false);
  const [importing, setImporting] = useState(false);
  const [importEmails, setImportEmails] = useState('');
  const [syncToken, setSyncToken] = useState<SyncTokenResponse | null>(null);
  const [syncTokenLoading, setSyncTokenLoading] = useState(false);
  const [refreshingAccountId, setRefreshingAccountId] = useState<number | null>(null);
  const [selectedTokenFiles, setSelectedTokenFiles] = useState<File[]>([]);
  const [tokenFileImporting, setTokenFileImporting] = useState(false);
  const [tokenFileImportResult, setTokenFileImportResult] = useState<AccountTokenFileImportResult | null>(null);
  const tokenFileInputRef = useRef<HTMLInputElement | null>(null);

  const [toasts, setToasts] = useState<Toast[]>([]);
  const toastId = useRef(0);
  const showToast = useCallback((type: ToastType, message: string) => {
    const id = ++toastId.current;
    setToasts((prev) => [...prev, { id, type, message }]);
    setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), 3500);
  }, []);

  const fetchHistory = useCallback(async () => {
    setHistoryLoading(true);
    try {
      const data: PageResult<AccountHistoryItem> = await getAccountHistory(page, 5);
      setHistory(data.records || []);
      setTotalPages(data.pages || 0);
      setTotalRecords(data.total || 0);
    } catch (e: any) {
      showToast('error', e.message);
    } finally {
      setHistoryLoading(false);
    }
  }, [page, showToast]);

  useEffect(() => {
    fetchHistory();
  }, [fetchHistory]);

  const loadSyncAccounts = useCallback(async () => {
    setSyncLoading(true);
    try {
      const data = await fetchSyncAccounts();
      setSyncAccounts(data || []);
    } catch (e: any) {
      showToast('error', e.message || '同步账号加载失败');
    } finally {
      setSyncLoading(false);
    }
  }, [showToast]);

  const loadImportLogs = useCallback(async () => {
    setLogsLoading(true);
    try {
      const data = await fetchImportLogs(20);
      setImportLogs(data || []);
    } catch (e: any) {
      showToast('error', e.message || '导入日志加载失败');
    } finally {
      setLogsLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    loadSyncAccounts();
    loadImportLogs();
  }, [loadSyncAccounts, loadImportLogs]);

  const selectableHistory = useMemo(
    () => history.filter((item) => item.status !== 'FAILED'),
    [history]
  );

  const allSelectableOnPageSelected = selectableHistory.length > 0
    && selectableHistory.every((item) => selectedAccountIds.includes(item.id));

  const toggleSelectedAccount = (id: number) => {
    setSelectedAccountIds((prev) => (
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    ));
  };

  const toggleSelectAllOnPage = () => {
    if (allSelectableOnPageSelected) {
      setSelectedAccountIds((prev) => prev.filter((id) => !selectableHistory.some((item) => item.id === id)));
      return;
    }
    setSelectedAccountIds((prev) => {
      const next = new Set(prev);
      selectableHistory.forEach((item) => next.add(item.id));
      return Array.from(next);
    });
  };

  const handleBulkDownload = async () => {
    if (bulkDownloading) {
      return;
    }
    if (selectedAccountIds.length === 0) {
      showToast('info', '请先选择至少一个账号');
      return;
    }
    setBulkDownloading(true);
    try {
      if (selectedAccountIds.length === 1) {
        await downloadToken(selectedAccountIds[0]);
        showToast('success', '已开始下载 token');
      } else {
        await downloadBulkTokens(selectedAccountIds);
        showToast('success', `已开始打包下载 ${selectedAccountIds.length} 个 token`);
      }
    } catch (e: any) {
      showToast('error', e.message || '批量下载失败');
    } finally {
      setBulkDownloading(false);
    }
  };

  const handleEnterPool = async () => {
    if (poolEntering) {
      return;
    }
    if (selectedAccountIds.length === 0) {
      showToast('info', '请先选择至少一个账号');
      return;
    }
    setPoolEntering(true);
    try {
      const result = await enterAccountsToPool(selectedAccountIds);
      const message = `进池完成：新增 ${result.enteredCount}，已在池中 ${result.alreadyInPoolCount}，跳过 ${result.skippedCount}`;
      showToast(result.enteredCount > 0 ? 'success' : 'info', message);
      await fetchHistory();
    } catch (e: any) {
      showToast('error', e.message || '批量进池失败');
    } finally {
      setPoolEntering(false);
    }
  };

  const handleSelectLatestBatchSuccessAccounts = async () => {
    if (selectingLatestBatch) {
      return;
    }
    setSelectingLatestBatch(true);
    try {
      const batches = await listRegistrationTaskBatches(8);
      const today = new Date();
      const todayKey = `${today.getFullYear()}-${today.getMonth()}-${today.getDate()}`;
      const sameDayBatches = batches.filter((item) => {
        const parsed = parseDateTime(item.createdAt);
        if (!parsed || item.successCount <= 0) {
          return false;
        }
        const parsedKey = `${parsed.getFullYear()}-${parsed.getMonth()}-${parsed.getDate()}`;
        return parsedKey === todayKey;
      });
      const latestBatch = (sameDayBatches.length > 0 ? sameDayBatches : batches).find((item) => item.successCount > 0);
      if (!latestBatch) {
        showToast('info', '暂未找到最近成功的批量任务');
        return;
      }
      const detail = await getRegistrationTaskBatchDetail(latestBatch.batchId);
      const successIds = detail.tasks
        .filter((task) => task.status === 'SUCCESS' && typeof task.accountRecordId === 'number')
        .map((task) => task.accountRecordId as number);

      if (successIds.length === 0) {
        showToast('info', '最近批次暂无可下载 token 的成功账号');
        return;
      }

      const uniqueIds = Array.from(new Set(successIds));
      setSelectedAccountIds(uniqueIds);
      showToast('success', `已选中最近批次成功账号 ${uniqueIds.length} 个`);
    } catch (e: any) {
      showToast('error', e.message || '最近批次账号选择失败');
    } finally {
      setSelectingLatestBatch(false);
    }
  };

  const getTokenStatus = (expiresAt?: string | null) => {
    const parsed = parseDateTime(expiresAt);
    if (!parsed) {
      return { label: '未知', color: 'var(--text-muted)' };
    }
    if (parsed.getTime() <= Date.now()) {
      return { label: '已过期', color: 'var(--color-danger)' };
    }
    return { label: '有效', color: 'var(--color-success)' };
  };

  const handleImportAll = async () => {
    if (importing) {
      return;
    }
    setImporting(true);
    try {
      const result = await importSyncAccounts({ importAll: true });
      showToast('success', `导入完成：成功 ${result.imported}，跳过 ${result.skipped}，冲突 ${result.conflicts}`);
      await loadImportLogs();
    } catch (e: any) {
      showToast('error', e.message || '导入失败');
    } finally {
      setImporting(false);
    }
  };

  const handleImportByEmails = async () => {
    if (importing) {
      return;
    }
    const emails = importEmails
      .split(/[,\n;]/)
      .map((item) => item.trim())
      .filter((item) => item.length > 0);
    if (emails.length === 0) {
      showToast('info', '请输入需要导入的邮箱');
      return;
    }
    setImporting(true);
    try {
      const result = await importSyncAccounts({ importAll: false, emails });
      showToast('success', `导入完成：成功 ${result.imported}，跳过 ${result.skipped}，冲突 ${result.conflicts}`);
      await loadImportLogs();
    } catch (e: any) {
      showToast('error', e.message || '导入失败');
    } finally {
      setImporting(false);
    }
  };

  const handleFetchSyncToken = async () => {
    if (syncTokenLoading) {
      return;
    }
    setSyncTokenLoading(true);
    try {
      const data = await fetchSyncToken(false);
      setSyncToken(data);
      if (data.refreshed) {
        showToast('success', 'Token 已刷新');
      } else {
        showToast('success', 'Token 获取成功');
      }
      await fetchHistory();
    } catch (e: any) {
      showToast('error', e.message || '获取 Token 失败');
    } finally {
      setSyncTokenLoading(false);
    }
  };

  const handleForceRefreshSyncToken = async () => {
    if (syncTokenLoading) {
      return;
    }
    setSyncTokenLoading(true);
    try {
      const data = await fetchSyncToken(true);
      setSyncToken(data);
      showToast('success', data.refreshed ? 'Token 已强制刷新' : 'Token 获取成功');
      await fetchHistory();
    } catch (e: any) {
      showToast('error', e.message || '强制刷新 Token 失败');
    } finally {
      setSyncTokenLoading(false);
    }
  };

  const createIdempotentToken = () => {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID();
    }
    return `refresh_${Date.now()}_${Math.random().toString(36).slice(2)}`;
  };

  const handleRefreshAccount = async (accountId: number) => {
    if (refreshingAccountId === accountId) {
      return;
    }
    setRefreshingAccountId(accountId);
    try {
      const expiresAt = await refreshToken(accountId, createIdempotentToken());
      showToast('success', expiresAt ? `续期成功，新的过期时间：${formatDateTime(expiresAt)}` : '续期成功');
      await fetchHistory();
    } catch (e: any) {
      showToast('error', e.message || '续期失败');
    } finally {
      setRefreshingAccountId(null);
    }
  };

  const handleCopySyncToken = async () => {
    if (!syncToken?.accessToken) {
      showToast('info', '暂无可复制的 Token');
      return;
    }
    try {
      await navigator.clipboard.writeText(syncToken.accessToken);
      showToast('success', 'Token 已复制');
    } catch {
      showToast('error', '复制失败，请手动复制');
    }
  };

  const handleTokenFileSelection = (event: React.ChangeEvent<HTMLInputElement>) => {
    const nextFiles = Array.from(event.target.files || []);
    setSelectedTokenFiles(nextFiles);
  };

  const handleImportTokenFiles = async () => {
    if (tokenFileImporting) {
      return;
    }
    if (selectedTokenFiles.length === 0) {
      showToast('info', '请先选择至少一个 token.json 文件');
      return;
    }
    setTokenFileImporting(true);
    try {
      const result = await importTokenFilesToPool(selectedTokenFiles);
      setTokenFileImportResult(result);
      const message = `导入完成：新建 ${result.createdAccounts}，更新 ${result.updatedAccounts}，进池 ${result.enteredPoolCount}，跳过 ${result.skippedFiles}`;
      showToast((result.createdAccounts + result.updatedAccounts) > 0 ? 'success' : 'info', message);
      setSelectedTokenFiles([]);
      if (tokenFileInputRef.current) {
        tokenFileInputRef.current.value = '';
      }
      await fetchHistory();
    } catch (e: any) {
      showToast('error', e.message || '上传 token.json 失败');
    } finally {
      setTokenFileImporting(false);
    }
  };

  const formatPlanLabel = (planType?: string | null) => {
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
  };

  const buildPlanChips = (item: AccountHistoryItem) => {
    const plans = (item.tokenPlanTypes || []).filter(Boolean);
    if (plans.length > 0) {
      return plans;
    }
    if (item.primaryPlanType) {
      return [item.primaryPlanType];
    }
    return ['unknown'];
  };

  const getPoolStateMeta = (poolState?: string | null) => {
    const normalized = (poolState || '').trim().toUpperCase();
    if (normalized === 'ACTIVE') {
      return { label: '已进池', className: 'account-chip account-chip--success' };
    }
    if (normalized === 'DISABLED') {
      return { label: '已停用', className: 'account-chip account-chip--warning' };
    }
    if (normalized === 'ARCHIVED') {
      return { label: '已归档', className: 'account-chip account-chip--warning' };
    }
    return { label: '待进池', className: 'account-chip' };
  };

  return (
    <div className="app-container" style={{ paddingBottom: 48, maxWidth: 900 }}>
      <div className="toast-container">
        {toasts.map((t) => (
          <div key={t.id} className={`toast toast--${t.type}`}>
            <span>{EMOJI_MAP[t.type]}</span>
            <span>{t.message}</span>
          </div>
        ))}
      </div>

      <div className="card" style={{ padding: 40 }}>
        <h2 style={{ fontSize: 24, marginBottom: 8, display: 'flex', alignItems: 'center', gap: 10 }}>
          <span>👤</span> 我的账号
        </h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: 24, fontSize: 14 }}>
          查看历史注册账号、Token 类型、下载记录，并在需要时手动续期 token。
        </p>

        <div style={{ padding: 16, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)', marginBottom: 18 }}>
          <div style={{ fontWeight: 600, marginBottom: 8 }}>上传 token.json 并进池</div>
          <div style={{ fontSize: 12, color: 'var(--text-muted)', lineHeight: 1.7, marginBottom: 12 }}>
            支持上传一个或多个 `token.json` 文件。系统会自动识别邮箱、写入账号仓库，并自动投入号池，随后可直接在代理中心里作为候选账号使用。
          </div>
          <input
            ref={tokenFileInputRef}
            type="file"
            accept=".json,application/json"
            multiple
            onChange={handleTokenFileSelection}
            style={{ marginBottom: 12 }}
          />
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
            <button className="btn btn-primary btn-sm" onClick={handleImportTokenFiles} disabled={tokenFileImporting || selectedTokenFiles.length === 0}>
              {tokenFileImporting ? '导入中...' : '上传并进池'}
            </button>
            <button
              className="btn btn-ghost btn-sm"
              onClick={() => {
                setSelectedTokenFiles([]);
                if (tokenFileInputRef.current) {
                  tokenFileInputRef.current.value = '';
                }
              }}
              disabled={selectedTokenFiles.length === 0 || tokenFileImporting}
            >
              清空文件
            </button>
            <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>
              已选择 {selectedTokenFiles.length} 个文件
            </span>
          </div>
          {selectedTokenFiles.length > 0 && (
            <div style={{ marginTop: 10, fontSize: 12, color: 'var(--text-secondary)' }}>
              文件：{selectedTokenFiles.slice(0, 4).map((file) => file.name).join('、')}
              {selectedTokenFiles.length > 4 ? ` 等 ${selectedTokenFiles.length} 个` : ''}
            </div>
          )}
          {tokenFileImportResult && (
            <div style={{ marginTop: 12, fontSize: 12, color: 'var(--text-secondary)', lineHeight: 1.7 }}>
              上次结果：上传 {tokenFileImportResult.uploadedFiles}，新建 {tokenFileImportResult.createdAccounts}，更新 {tokenFileImportResult.updatedAccounts}，新进池 {tokenFileImportResult.enteredPoolCount}，已在池中 {tokenFileImportResult.alreadyInPoolCount}，跳过 {tokenFileImportResult.skippedFiles}
              {tokenFileImportResult.skippedFileNames && tokenFileImportResult.skippedFileNames.length > 0
                ? `；跳过文件：${tokenFileImportResult.skippedFileNames.join('、')}`
                : ''}
            </div>
          )}
        </div>

        <div className="account-toolbar">
          <div className="account-toolbar__selection">
            <label style={{ display: 'flex', alignItems: 'center', gap: 8, fontSize: 13, color: 'var(--text-secondary)' }}>
              <input
                type="checkbox"
                checked={allSelectableOnPageSelected}
                onChange={toggleSelectAllOnPage}
                disabled={selectableHistory.length === 0}
              />
              当前页全选
            </label>
            <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>
              已选择 {selectedAccountIds.length} 个账号
            </span>
          </div>
          <div className="account-toolbar__actions">
            <button
              className="btn btn-ghost btn-sm"
              onClick={handleSelectLatestBatchSuccessAccounts}
              disabled={selectingLatestBatch}
            >
              {selectingLatestBatch ? '查找中...' : '选中最近批次成功账号'}
            </button>
            <button className="btn btn-ghost btn-sm" onClick={() => setSelectedAccountIds([])} disabled={selectedAccountIds.length === 0}>
              清空选择
            </button>
            <button className="btn btn-primary btn-sm" onClick={handleEnterPool} disabled={poolEntering || selectedAccountIds.length === 0}>
              {poolEntering ? '进池中...' : '批量进池'}
            </button>
            <button className="btn btn-secondary btn-sm" onClick={handleBulkDownload} disabled={bulkDownloading || selectedAccountIds.length === 0}>
              {bulkDownloading ? '处理中...' : '下载 token'}
            </button>
          </div>
        </div>

        {historyLoading ? (
          <div style={{ display: 'flex', justifyContent: 'center', padding: 40 }}>
            <div className="spinner" />
          </div>
        ) : totalRecords === 0 ? (
          <div style={{ textAlign: 'center', padding: 40, color: 'var(--text-muted)' }}>暂无历史记录</div>
        ) : (
          <div className="account-grid">
            {history.map((item) => {
              const tokenStatus = getTokenStatus(item.expiresAt);
              const planChips = buildPlanChips(item);
              const poolStateMeta = getPoolStateMeta(item.poolState);
              return (
                <div key={item.id} className="account-card">
                  <div className="account-card__header">
                    <div style={{ display: 'flex', gap: 10, alignItems: 'flex-start', minWidth: 0 }}>
                      {item.status !== 'FAILED' && (
                        <input
                          type="checkbox"
                          checked={selectedAccountIds.includes(item.id)}
                          onChange={() => toggleSelectedAccount(item.id)}
                          style={{ marginTop: 4 }}
                        />
                      )}
                      <div style={{ minWidth: 0 }}>
                        <div className="account-card__title">{item.email || '未命名账号'}</div>
                        <div className="account-card__meta-row">
                          <span>ID: {item.id}</span>
                          {item.primaryTokenFamily && <span>来源: {item.primaryTokenFamily}</span>}
                          {typeof item.tokenCount === 'number' && <span>Token 数: {item.tokenCount}</span>}
                        </div>
                      </div>
                    </div>
                    <div className="account-card__status">
                      {item.status !== 'FAILED' && (
                        <div style={{ fontSize: 12, color: tokenStatus.color }}>
                          Token 状态: {tokenStatus.label}
                        </div>
                      )}
                      {item.status === 'FAILED' && <div className="account-chip account-chip--danger">失败</div>}
                    </div>
                  </div>

                  {item.status !== 'FAILED' && (
                    <div className="account-chip-row">
                      <span className={poolStateMeta.className}>{poolStateMeta.label}</span>
                      {planChips.map((plan) => (
                        <span key={`${item.id}_${plan}`} className="account-chip">
                          {formatPlanLabel(plan)}
                        </span>
                      ))}
                    </div>
                  )}

                  <div className="account-card__details">
                    <div className="account-card__detail">
                      账号 ID: {item.accountId || '-'}
                    </div>
                    <div className="account-card__detail">
                      密码: <span style={{ color: 'var(--text-primary)' }}>{item.password || '-'}</span>
                    </div>
                    <div className="account-card__detail">
                      过期时间: {formatDateTime(item.expiresAt)}
                    </div>
                    <div className="account-card__detail">
                      进池时间: {formatDateTime(item.poolEnteredAt)}
                    </div>
                    <div className="account-card__detail">
                      创建时间: {formatDateTime(item.createdAt)}
                    </div>
                  </div>
                  {item.status === 'FAILED' && (
                    <div style={{ fontSize: 12, color: 'var(--color-danger)' }}>
                      失败原因: {item.errorMessage || '注册失败'}（时间: {formatDateTime(item.finishedAt || item.createdAt)}）
                    </div>
                  )}
                  {item.status !== 'FAILED' && (
                    <div className="account-card__footer">
                      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, flexWrap: 'wrap', width: '100%' }}>
                        <span className="account-card__hint">
                          选择一个账号时将直接下载 `.json`，选择多个账号时将自动打包为 `.zip`。
                        </span>
                        <button
                          className="btn btn-ghost btn-sm"
                          onClick={() => handleRefreshAccount(item.id)}
                          disabled={refreshingAccountId === item.id}
                        >
                          {refreshingAccountId === item.id ? '续期中...' : '立即续期'}
                        </button>
                      </div>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}

        {totalRecords > 0 && (
          <div className="pagination" style={{ marginTop: 16 }}>
            <button
              className="pagination__btn"
              disabled={page <= 1}
              onClick={() => setPage(page - 1)}
            >
              ← 上一页
            </button>
            <span className="pagination__info">
              第 {page} / {totalPages || 1} 页 · 共 {totalRecords} 条
            </span>
            <button
              className="pagination__btn"
              disabled={page >= totalPages}
              onClick={() => setPage(page + 1)}
            >
              下一页 →
            </button>
          </div>
        )}
      </div>

      <div className="card" style={{ padding: 40, marginTop: 20 }}>
        <h2 style={{ fontSize: 22, marginBottom: 6, display: 'flex', alignItems: 'center', gap: 10 }}>
          <span>🔗</span> 同步账号中心
        </h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: 20, fontSize: 14 }}>
          管理同步账号、手动导入到业务账号，并获取可用的 access_token。
        </p>

        <div style={{ display: 'grid', gap: 16 }}>
          <div style={{ padding: 16, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)' }}>
            <div style={{ fontWeight: 600, marginBottom: 8 }}>获取 access_token</div>
            <div style={{ display: 'flex', gap: 12, alignItems: 'center', flexWrap: 'wrap' }}>
              <button className="btn btn-secondary btn-sm" onClick={handleFetchSyncToken} disabled={syncTokenLoading}>
                {syncTokenLoading ? '获取中...' : '获取 Token'}
              </button>
              <button className="btn btn-ghost btn-sm" onClick={handleForceRefreshSyncToken} disabled={syncTokenLoading}>
                {syncTokenLoading ? '处理中...' : '强制刷新 Token'}
              </button>
              <button className="btn btn-ghost btn-sm" onClick={handleCopySyncToken} disabled={!syncToken}>
                复制 Token
              </button>
              {syncToken?.expiresAt && (
                <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                  过期时间：{formatDateTime(syncToken.expiresAt)}
                </span>
              )}
            </div>
            {syncToken?.accessToken && (
              <div style={{ marginTop: 10 }}>
                <textarea
                  value={syncToken.accessToken}
                  readOnly
                  style={{ width: '100%', minHeight: 80, fontSize: 12, color: 'var(--text-primary)' }}
                />
              </div>
            )}
            <div style={{ marginTop: 10, fontSize: 12, color: 'var(--text-muted)' }}>
              常规获取会在 token 过期或缺失时自动续期；“强制刷新 Token”会主动走一次 refresh_token 流程。
            </div>
          </div>

          <div style={{ padding: 16, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)' }}>
            <div style={{ fontWeight: 600, marginBottom: 8 }}>同步账号列表</div>
            {syncLoading ? (
              <div style={{ textAlign: 'center', padding: 20 }}>
                <div className="spinner" />
              </div>
            ) : syncAccounts.length === 0 ? (
              <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>暂无同步账号</div>
            ) : (
              <div style={{ display: 'grid', gap: 8 }}>
                {syncAccounts.map((item) => (
                  <div
                    key={item.email}
                    style={{
                      padding: 10,
                      borderRadius: 8,
                      border: '1px solid var(--border-color)',
                      fontSize: 12,
                      display: 'flex',
                      justifyContent: 'space-between',
                      gap: 12,
                    }}
                  >
                    <div>
                      <div style={{ fontWeight: 600 }}>{item.email}</div>
                      <div style={{ color: 'var(--text-muted)' }}>状态: {item.status || '-'}</div>
                    </div>
                    <div style={{ color: 'var(--text-muted)' }}>{formatDateTime(item.createdAt)}</div>
                  </div>
                ))}
              </div>
            )}
            <div style={{ display: 'flex', gap: 8, marginTop: 12, flexWrap: 'wrap' }}>
              <button className="btn btn-secondary btn-sm" onClick={loadSyncAccounts} disabled={syncLoading}>
                刷新列表
              </button>
              <button className="btn btn-ghost btn-sm" onClick={handleImportAll} disabled={importing}>
                {importing ? '导入中...' : '导入全部'}
              </button>
            </div>
            <div style={{ marginTop: 12 }}>
              <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 6 }}>按邮箱导入</div>
              <textarea
                value={importEmails}
                onChange={(e) => setImportEmails(e.target.value)}
                placeholder="输入邮箱，多个用逗号或换行分隔"
                style={{ width: '100%', minHeight: 70, fontSize: 12 }}
              />
              <div style={{ marginTop: 6 }}>
                <button className="btn btn-secondary btn-sm" onClick={handleImportByEmails} disabled={importing}>
                  {importing ? '导入中...' : '按邮箱导入'}
                </button>
              </div>
            </div>
          </div>

          <div style={{ padding: 16, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)' }}>
            <div style={{ fontWeight: 600, marginBottom: 8 }}>导入日志</div>
            {logsLoading ? (
              <div style={{ textAlign: 'center', padding: 20 }}>
                <div className="spinner" />
              </div>
            ) : importLogs.length === 0 ? (
              <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>暂无日志</div>
            ) : (
              <div style={{ display: 'grid', gap: 8 }}>
                {importLogs.map((log) => (
                  <div
                    key={log.id}
                    style={{
                      padding: 10,
                      borderRadius: 8,
                      border: '1px solid var(--border-color)',
                      fontSize: 12,
                    }}
                  >
                    <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12 }}>
                      <div>
                        导入: {log.imported} · 跳过: {log.skipped} · 冲突: {log.conflicts}
                      </div>
                      <div style={{ color: 'var(--text-muted)' }}>{formatDateTime(log.createdAt)}</div>
                    </div>
                    {log.requestedEmails && (
                      <div style={{ color: 'var(--text-muted)', marginTop: 4 }}>
                        邮箱: {log.requestedEmails}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
            <div style={{ marginTop: 10 }}>
              <button className="btn btn-secondary btn-sm" onClick={loadImportLogs} disabled={logsLoading}>
                刷新日志
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
