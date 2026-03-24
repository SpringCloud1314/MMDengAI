import { useCallback, useEffect, useRef, useState } from 'react';
import { getValidAccounts } from '../api/accountsApi';
import {
  startOpenAiWebLogin,
  submitOpenAiWebLoginCallback,
  type OpenAiWebLoginStatusResponse,
} from '../api/openaiWebLogin';
import { createPlusCheckout, createTeamCheckout } from '../api/payments';
import {
  getProfileLoginEntry,
  getProfileSessionStatus,
  getProfileTeamEntry,
  markProfileLoggedIn,
  prepareProfileSession,
  resetProfileSession,
  type ProfileSessionResponse,
} from '../api/profileSessions';
import {
  getLocalHelperHealth,
  openCheckoutWithLocalHelper,
  openLoginWithLocalHelper,
  resetLocalHelperProfile,
  type LocalHelperHealthResponse,
} from '../api/localHelper';
import type { AccountHistoryItem } from '../types/accounts';
import type { PageResult } from '../types';
import { formatDateTime } from '../utils/dateTime';

type ToastType = 'success' | 'error' | 'info';

interface Toast {
  id: number;
  type: ToastType;
  message: string;
}

type LoadingMap = Record<number, boolean>;
type CheckoutPopup = Window | null;
type CheckoutType = 'plus' | 'team';

type AuthSession = OpenAiWebLoginStatusResponse & {
  authUrl: string;
  callbackInput: string;
};

type AuthSessionMap = Record<number, AuthSession>;
type ProfileSessionMap = Record<number, ProfileSessionResponse>;
type LocalHelperStatus = 'checking' | 'online' | 'offline';

type LocalHelperState = {
  status: LocalHelperStatus;
  message: string;
  version?: string;
  browserPath?: string | null;
  profileBaseDir?: string;
  platform?: string;
};

const EMOJI_MAP: Record<ToastType, string> = { success: '✅', error: '❌', info: 'ℹ️' };
// TODO: 独立 helper / 自定义协议方案放到后续版本升级再继续，这一版先回退到普通 Web Team 流程。
const HELPER_EXPERIMENT_ENABLED = false;

export default function UpgradePage() {
  const [accounts, setAccounts] = useState<AccountHistoryItem[]>([]);
  const [loading, setLoading] = useState(false);
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(0);
  const [totalRecords, setTotalRecords] = useState(0);
  const [plusLoading, setPlusLoading] = useState<LoadingMap>({});
  const [teamLoading, setTeamLoading] = useState<LoadingMap>({});
  const [teamPrepareLoading, setTeamPrepareLoading] = useState<LoadingMap>({});
  const [teamLoginEntryLoading, setTeamLoginEntryLoading] = useState<LoadingMap>({});
  const [teamResetLoading, setTeamResetLoading] = useState<LoadingMap>({});
  const [teamMarkLoggedInLoading, setTeamMarkLoggedInLoading] = useState<LoadingMap>({});
  const [authLoginLoading, setAuthLoginLoading] = useState<LoadingMap>({});
  const [authSubmitLoading, setAuthSubmitLoading] = useState<LoadingMap>({});
  const [authSessions, setAuthSessions] = useState<AuthSessionMap>({});
  const [profileSessions, setProfileSessions] = useState<ProfileSessionMap>({});
  const [authDialogAccount, setAuthDialogAccount] = useState<AccountHistoryItem | null>(null);
  const [teamDialogAccount, setTeamDialogAccount] = useState<AccountHistoryItem | null>(null);
  const [localHelperState, setLocalHelperState] = useState<LocalHelperState>({
    status: 'checking',
    message: '正在检测本机 Helper...',
  });

  const [toasts, setToasts] = useState<Toast[]>([]);
  const toastId = useRef(0);

  const showToast = useCallback((type: ToastType, message: string) => {
    const id = ++toastId.current;
    setToasts((prev) => [...prev, { id, type, message }]);
    setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), 3500);
  }, []);

  const fetchAccounts = useCallback(async () => {
    setLoading(true);
    try {
      const data: PageResult<AccountHistoryItem> = await getValidAccounts(page, 6);
      setAccounts(data.records || []);
      setTotalPages(data.pages || 0);
      setTotalRecords(data.total || 0);
    } catch (e: any) {
      showToast('error', e.message || '加载失败');
    } finally {
      setLoading(false);
    }
  }, [page, showToast]);

  useEffect(() => {
    fetchAccounts();
  }, [fetchAccounts]);

  const detectLocalHelper = useCallback(async (silent = true) => {
    if (!silent) {
      setLocalHelperState((prev) => ({
        ...prev,
        status: 'checking',
        message: '正在检测本机 Helper...',
      }));
    }
    try {
      const health: LocalHelperHealthResponse = await getLocalHelperHealth();
      setLocalHelperState({
        status: 'online',
        message: '本机 Helper 已连接',
        version: health.version,
        browserPath: health.browserPath,
        profileBaseDir: health.profileBaseDir,
        platform: health.platform,
      });
      if (!silent) {
        showToast('success', '本机 Helper 已连接');
      }
      return health;
    } catch (error: any) {
      setLocalHelperState({
        status: 'offline',
        message: error?.message || '未检测到本机 Helper',
      });
      if (!silent) {
        showToast('info', error?.message || '未检测到本机 Helper');
      }
      return null;
    }
  }, [showToast]);

  useEffect(() => {
    if (HELPER_EXPERIMENT_ENABLED) {
      detectLocalHelper(true);
    }
  }, [detectLocalHelper]);

  const updateAuthSession = (accountId: number, updater: (prev?: AuthSession) => AuthSession) => {
    setAuthSessions((prev) => ({
      ...prev,
      [accountId]: updater(prev[accountId]),
    }));
  };

  const updateProfileSession = (
    accountId: number,
    updater: (prev?: ProfileSessionResponse) => ProfileSessionResponse
  ) => {
    setProfileSessions((prev) => ({
      ...prev,
      [accountId]: updater(prev[accountId]),
    }));
  };

  const openPendingWindow = (title: string, text = '页面加载中，请稍候...'): CheckoutPopup => {
    const popup = window.open('', '_blank');
    if (!popup) {
      showToast('info', '浏览器阻止了新标签页，请检查弹窗设置');
      return null;
    }
    try {
      popup.document.title = title;
      popup.document.body.innerHTML = `
        <div style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',sans-serif;padding:24px;color:#111827;line-height:1.7">
          <div style="font-size:18px;font-weight:600;margin-bottom:8px;">${title}</div>
          <div style="font-size:14px;color:#4b5563;">${text}</div>
        </div>
      `;
    } catch (error) {
      console.warn('初始化窗口失败', error);
    }
    return popup;
  };

  const closePopup = (popup: CheckoutPopup) => {
    if (popup && !popup.closed) {
      popup.close();
    }
  };

  const openGeneratedLink = (popup: CheckoutPopup, url: string) => {
    if (popup && !popup.closed) {
      popup.location.replace(url);
      return true;
    }
    const win = window.open(url, '_blank');
    if (!win) {
      showToast('info', '浏览器阻止了新标签页，请检查弹窗设置后重试');
      return false;
    }
    return true;
  };

  const openExternalUrl = (url: string, title = '新窗口') => {
    const popup = openPendingWindow(title, '新页面即将打开，请稍候...');
    const opened = openGeneratedLink(popup, url);
    if (!opened) {
      closePopup(popup);
    }
    return opened;
  };

  const copyText = async (text: string, successMessage: string) => {
    try {
      await navigator.clipboard.writeText(text);
      showToast('success', successMessage);
    } catch (error) {
      console.warn('复制失败', error);
      showToast('error', '复制失败，请检查浏览器权限');
    }
  };

  const createCheckoutWithFallback = async (type: CheckoutType, account: AccountHistoryItem) => {
    const setLoadingState = type === 'plus' ? setPlusLoading : setTeamLoading;
    const loadingState = type === 'plus' ? plusLoading : teamLoading;
    if (loadingState[account.id]) {
      return;
    }

    const popupTitle = type === 'plus' ? 'Plus 支付' : 'Team 支付';
    const popup = openPendingWindow(popupTitle, '正在生成付款入口，请稍候...');
    setLoadingState((prev) => ({ ...prev, [account.id]: true }));
    try {
      const payload = { accountId: account.id, forceRefresh: false };
      const res = type === 'plus'
        ? await createPlusCheckout(payload)
        : await createTeamCheckout(payload);
      if (res.url) {
        const opened = openGeneratedLink(popup, res.url);
        if (opened) {
          showToast('success', '已打开付款入口');
        }
        return;
      }
      throw new Error('未返回支付链接');
    } catch (e: any) {
      try {
        const payload = { accountId: account.id, forceRefresh: true };
        const res = type === 'plus'
          ? await createPlusCheckout(payload)
          : await createTeamCheckout(payload);
        if (res.url) {
          const opened = openGeneratedLink(popup, res.url);
          if (opened) {
            showToast('success', '已刷新 Token 并打开付款入口');
          }
          return;
        }
        throw new Error('未返回支付链接');
      } catch (err: any) {
        closePopup(popup);
        showToast('error', err.message || '生成付款入口失败');
      }
    } finally {
      setLoadingState((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const openAuthDialog = (account: AccountHistoryItem) => {
    setAuthDialogAccount(account);
  };

  const closeAuthDialog = () => {
    setAuthDialogAccount(null);
  };

  const syncAccountProfileFields = (accountId: number, profile: ProfileSessionResponse) => {
    setAccounts((prev) =>
      prev.map((item) =>
        item.id === accountId
          ? {
              ...item,
              profileKey: profile.profileKey ?? item.profileKey ?? null,
              profileStatus: profile.profileStatus ?? item.profileStatus ?? null,
              profilePath: profile.profilePath ?? item.profilePath ?? null,
              lastProfileUsedAt: profile.lastProfileUsedAt ?? item.lastProfileUsedAt ?? null,
            }
          : item
      )
    );
  };

  const loadProfileSession = async (account: AccountHistoryItem, mode: 'prepare' | 'status' = 'prepare') => {
    setTeamPrepareLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const profile = mode === 'prepare'
        ? await prepareProfileSession(account.id)
        : await getProfileSessionStatus(account.id);
      updateProfileSession(account.id, () => profile);
      syncAccountProfileFields(account.id, profile);
      return profile;
    } catch (e: any) {
      showToast('error', e.message || '获取 profile 状态失败');
      return null;
    } finally {
      setTeamPrepareLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const openTeamDialog = async (account: AccountHistoryItem) => {
    setTeamDialogAccount(account);
    if (HELPER_EXPERIMENT_ENABLED) {
      await Promise.all([
        loadProfileSession(account, profileSessions[account.id] ? 'status' : 'prepare'),
        detectLocalHelper(true),
      ]);
    }
  };

  const closeTeamDialog = () => {
    setTeamDialogAccount(null);
  };

  const refreshTeamProfileStatus = async (account: AccountHistoryItem) => {
    await loadProfileSession(account, 'status');
  };

  const openProfileLoginEntry = async (account: AccountHistoryItem) => {
    if (!HELPER_EXPERIMENT_ENABLED) {
      const opened = openExternalUrl('https://chatgpt.com/', 'ChatGPT 登录');
      if (opened) {
        showToast('info', '已打开 ChatGPT 登录页');
      }
      return;
    }
    if (teamLoginEntryLoading[account.id]) {
      return;
    }
    setTeamLoginEntryLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const profile = await getProfileLoginEntry(account.id);
      updateProfileSession(account.id, () => profile);
      syncAccountProfileFields(account.id, profile);
      const helperOnline = localHelperState.status === 'online';
      if (profile.loginUrl) {
        if (helperOnline && profile.profileKey) {
          const helperPayload = (profile.helperPayload || {}) as Record<string, any>;
          const result = await openLoginWithLocalHelper({
            profileKey: String(helperPayload.profileKey || profile.profileKey),
            url: String(helperPayload.url || profile.loginUrl),
            browser: typeof helperPayload.browser === 'string' ? helperPayload.browser : 'chrome',
            accountId: profile.accountId,
          });
          showToast('success', result.message || '已通过本机 Helper 打开独立登录环境');
        } else {
          if (profile.message) {
            showToast(profile.launchSupported ? 'success' : 'info', profile.message);
          }
          const opened = openExternalUrl(profile.loginUrl, 'ChatGPT 登录');
          if (opened) {
            showToast(profile.launchSupported ? 'success' : 'info', '已打开登录入口');
          }
        }
      } else {
        throw new Error('未返回登录入口');
      }
    } catch (e: any) {
      showToast('error', e.message || '打开独立登录入口失败');
    } finally {
      setTeamLoginEntryLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const markTeamProfileLoggedIn = async (account: AccountHistoryItem) => {
    if (teamMarkLoggedInLoading[account.id]) {
      return;
    }
    setTeamMarkLoggedInLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const profile = await markProfileLoggedIn(account.id);
      updateProfileSession(account.id, () => profile);
      syncAccountProfileFields(account.id, profile);
      showToast('success', profile.message || '已标记为登录完成');
    } catch (e: any) {
      showToast('error', e.message || '更新登录状态失败');
    } finally {
      setTeamMarkLoggedInLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const resetTeamProfileSession = async (account: AccountHistoryItem) => {
    if (teamResetLoading[account.id]) {
      return;
    }
    setTeamResetLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const profile = await resetProfileSession(account.id);
      updateProfileSession(account.id, () => profile);
      syncAccountProfileFields(account.id, profile);
      if (localHelperState.status === 'online' && profile.profileKey) {
        try {
          await resetLocalHelperProfile(profile.profileKey);
          showToast('success', '服务端与本机 Helper 的 profile 都已重置');
        } catch (helperError: any) {
          showToast('info', `服务端 profile 已重置，但本机 Helper 重置失败：${helperError?.message || '未知错误'}`);
        }
      } else {
        showToast('success', profile.message || 'profile 已重置');
      }
    } catch (e: any) {
      showToast('error', e.message || '重置 profile 失败');
    } finally {
      setTeamResetLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const openTeamCheckoutViaProfile = async (account: AccountHistoryItem) => {
    if (!HELPER_EXPERIMENT_ENABLED) {
      await createCheckoutWithFallback('team', account);
      return;
    }
    if (teamLoading[account.id]) {
      return;
    }

    setTeamLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const profile = await getProfileTeamEntry(account.id, false);
      updateProfileSession(account.id, () => profile);
      syncAccountProfileFields(account.id, profile);
      const helperOnline = localHelperState.status === 'online';

      if (profile.message) {
        showToast(helperOnline || profile.launchSupported ? 'success' : 'info', profile.message);
      }
      if (!profile.checkoutUrl) {
        throw new Error('未返回 Team 支付链接');
      }
      if (helperOnline && profile.profileKey) {
        const helperPayload = (profile.helperPayload || {}) as Record<string, any>;
        const result = await openCheckoutWithLocalHelper({
          profileKey: String(helperPayload.profileKey || profile.profileKey),
          url: String(helperPayload.url || profile.checkoutUrl),
          browser: typeof helperPayload.browser === 'string' ? helperPayload.browser : 'chrome',
          accountId: profile.accountId,
        });
        showToast('success', result.message || '已通过本机 Helper 打开 Team 入口');
      } else {
        const popup = openPendingWindow('Team 支付', '正在打开 Team 入口，请稍候...');
        const opened = openGeneratedLink(popup, profile.checkoutUrl);
        if (opened) {
          showToast('success', profile.launchSupported ? '已在独立环境打开 Team 入口' : '已在当前浏览器打开 Team 入口');
        }
      }
    } catch (e: any) {
      try {
        const profile = await getProfileTeamEntry(account.id, true);
        updateProfileSession(account.id, () => profile);
        syncAccountProfileFields(account.id, profile);
        if (!profile.checkoutUrl) {
          throw new Error('未返回 Team 支付链接');
        }
        if (localHelperState.status === 'online' && profile.profileKey) {
          const helperPayload = (profile.helperPayload || {}) as Record<string, any>;
          const result = await openCheckoutWithLocalHelper({
            profileKey: String(helperPayload.profileKey || profile.profileKey),
            url: String(helperPayload.url || profile.checkoutUrl),
            browser: typeof helperPayload.browser === 'string' ? helperPayload.browser : 'chrome',
            accountId: profile.accountId,
          });
          showToast('success', result.message || '已刷新 Token 并通过本机 Helper 打开 Team 入口');
        } else {
          const popup = openPendingWindow('Team 支付', '正在刷新 Token 并打开 Team 入口...');
          const opened = openGeneratedLink(popup, profile.checkoutUrl);
          if (opened) {
            showToast('success', '已刷新 Token 并打开 Team 入口');
          }
        }
      } catch (err: any) {
        showToast('error', err.message || '生成 Team 入口失败');
      }
    } finally {
      setTeamLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const startAuthorization = async (account: AccountHistoryItem) => {
    if (authLoginLoading[account.id]) {
      return;
    }
    setAuthLoginLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const result = await startOpenAiWebLogin();
      updateAuthSession(account.id, () => ({
        state: result.state,
        authUrl: result.authUrl,
        callbackInput: '',
        status: 'PENDING',
        expiresAt: result.expiresAt,
      }));
      setAuthDialogAccount(account);
      const opened = openExternalUrl(result.authUrl, 'OpenAI 授权登录');
      if (opened) {
        showToast('info', '授权页已打开。登录后请复制完整 localhost 回调 URL 并提交。');
      }
    } catch (e: any) {
      showToast('error', e.message || '生成授权链接失败');
    } finally {
      setAuthLoginLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const updateCallbackInput = (accountId: number, value: string) => {
    updateAuthSession(accountId, (prev) => ({
      ...(prev || {
        state: '',
        status: 'EXPIRED',
        authUrl: '',
        callbackInput: '',
      }),
      callbackInput: value,
    }));
  };

  const submitCallbackUrl = async (account: AccountHistoryItem) => {
    const session = authSessions[account.id];
    if (!session?.state) {
      showToast('info', '请先点击“授权登录”生成授权链接');
      return;
    }
    if (!session.callbackInput.trim()) {
      showToast('info', '请先粘贴完整回调 URL');
      return;
    }
    if (authSubmitLoading[account.id]) {
      return;
    }

    setAuthSubmitLoading((prev) => ({ ...prev, [account.id]: true }));
    try {
      const status = await submitOpenAiWebLoginCallback(session.state, session.callbackInput.trim());
      updateAuthSession(account.id, (prev) => ({
        ...(prev || session),
        ...status,
        authUrl: prev?.authUrl || session.authUrl,
        callbackInput: prev?.callbackInput || session.callbackInput,
      }));
      if (status.status === 'SUCCESS') {
        if (status.enteredPool) {
          showToast('success', status.email ? `授权成功并已进池：${status.email}` : '授权成功并已进池');
        } else if (status.persisted) {
          showToast('success', status.email ? `授权成功并已写入系统：${status.email}` : '授权成功并已写入系统');
        } else {
          showToast('success', status.email ? `授权成功：${status.email}` : '授权成功');
        }
        await fetchAccounts();
      } else {
        showToast('error', status.errorMessage || '授权未完成');
      }
    } catch (e: any) {
      showToast('error', e.message || '提交回调 URL 失败');
    } finally {
      setAuthSubmitLoading((prev) => ({ ...prev, [account.id]: false }));
    }
  };

  const getAuthBadge = (session?: AuthSession) => {
    if (!session) {
      return { text: '未授权', color: '#64748b', bg: '#e2e8f0' };
    }
    if (session.status === 'SUCCESS') {
      return { text: '授权成功', color: '#166534', bg: '#dcfce7' };
    }
    if (session.status === 'PENDING') {
      return { text: '等待提交回调', color: '#1d4ed8', bg: '#dbeafe' };
    }
    return { text: '授权失败', color: '#991b1b', bg: '#fee2e2' };
  };

  const activeAuthSession = authDialogAccount ? authSessions[authDialogAccount.id] : undefined;
  const activeAuthBadge = getAuthBadge(activeAuthSession);
  const activeTeamProfile = teamDialogAccount ? profileSessions[teamDialogAccount.id] : undefined;
  const activeTeamProfileStatus = activeTeamProfile?.profileStatus
    || teamDialogAccount?.profileStatus
    || 'READY';
  const helperOnline = HELPER_EXPERIMENT_ENABLED && localHelperState.status === 'online';
  const activeTeamLaunchSupported = activeTeamProfile?.launchSupported ?? false;
  const effectiveTeamLaunchSupported = helperOnline || activeTeamLaunchSupported;
  const teamLoginButtonLabel = effectiveTeamLaunchSupported ? '进入独立登录环境' : '登录ChatGPT';

  return (
    <div className="app-container" style={{ paddingBottom: 48, maxWidth: 980 }}>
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
          <span>💳</span> 升级 ChatGPT
        </h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: 12, fontSize: 14 }}>
          这里保留原有 Plus / Team 开通能力，同时保留一版独立的 OpenAI 授权登录实验链路。
        </p>
        <p style={{ color: 'var(--text-muted)', marginBottom: 24, fontSize: 13, lineHeight: 1.7 }}>
          该实验链路复用 CLIProxyAPI 的远程浏览器思路：先生成 localhost 回调的授权链接，登录完成后复制完整回调 URL 回到这里提交。当前版本仅保留授权登录能力，供后续分析和使用授权 token 数据。
        </p>

        {loading ? (
          <div style={{ display: 'flex', justifyContent: 'center', padding: 40 }}>
            <div className="spinner" />
          </div>
        ) : totalRecords === 0 ? (
          <div style={{ textAlign: 'center', padding: 40, color: 'var(--text-muted)' }}>暂无有效账号</div>
        ) : (
          <div style={{ display: 'grid', gap: 12 }}>
            {accounts.map((item) => {
              const authSession = authSessions[item.id];
              const authBadge = getAuthBadge(authSession);
              return (
                <div
                  key={item.id}
                  style={{
                    padding: 16,
                    borderRadius: 'var(--radius-md)',
                    background: 'var(--bg-secondary)',
                    border: '1px solid var(--border-color)',
                    display: 'grid',
                    gap: 8,
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12 }}>
                    <div style={{ fontWeight: 600 }}>{item.email || '未命名账号'}</div>
                    <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>ID: {item.id}</div>
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                    账号 ID: {item.accountId || '-'}
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                    过期时间: {formatDateTime(item.expiresAt)}
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                    创建时间: {formatDateTime(item.createdAt)}
                  </div>
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <button
                      className="btn btn-secondary btn-sm"
                      onClick={() => createCheckoutWithFallback('plus', item)}
                      disabled={!!plusLoading[item.id]}
                    >
                      {plusLoading[item.id] ? '处理中...' : '升级 Plus'}
                    </button>
                    <button
                      className="btn btn-ghost btn-sm"
                      onClick={() => openTeamDialog(item)}
                      disabled={!!teamLoading[item.id]}
                    >
                      {teamLoading[item.id] ? '处理中...' : '获取Team'}
                    </button>
                  </div>
                  <div
                    style={{
                      marginTop: 4,
                      padding: 12,
                      borderRadius: 'var(--radius-md)',
                      border: '1px dashed var(--border-color)',
                      background: 'rgba(255,255,255,0.42)',
                      display: 'grid',
                      gap: 8,
                    }}
                  >
                    <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'center' }}>
                      <div style={{ fontSize: 13, fontWeight: 600 }}>授权登录实验</div>
                      <span
                        style={{
                          padding: '4px 10px',
                          borderRadius: 999,
                          fontSize: 12,
                          fontWeight: 600,
                          color: authBadge.color,
                          background: authBadge.bg,
                        }}
                      >
                        {authBadge.text}
                      </span>
                    </div>
                    <div style={{ fontSize: 12, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                      先完成一次 cliproxy 风格的授权登录，拿到可回填到系统内的 OAuth 数据。授权成功后会自动写回系统账号，并自动投入号池。
                    </div>
                    {authSession?.email && (
                      <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                        已授权账号：{authSession.email}
                        {authSession.accountId ? ` · Account ID: ${authSession.accountId}` : ''}
                        {typeof authSession.recordId === 'number' ? ` · 系统记录 #${authSession.recordId}` : ''}
                      </div>
                    )}
                    {authSession?.persisted && (
                      <div style={{ fontSize: 12, color: '#166534' }}>
                        已写入系统账号{authSession.enteredPool ? '，并已自动进池' : ''}{authSession.poolState ? ` · 池状态: ${authSession.poolState}` : ''}
                      </div>
                    )}
                    {authSession?.errorMessage && (
                      <div style={{ fontSize: 12, color: '#b91c1c' }}>{authSession.errorMessage}</div>
                    )}
                    <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                      <button
                        className="btn btn-sm"
                        type="button"
                        onClick={() => startAuthorization(item)}
                        disabled={!!authLoginLoading[item.id]}
                      >
                        {authLoginLoading[item.id] ? '生成中...' : '授权登录'}
                      </button>
                      <button
                        className="btn btn-sm"
                        type="button"
                        onClick={() => openAuthDialog(item)}
                        disabled={!authSession}
                      >
                        授权详情
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}

        {totalRecords > 0 && (
          <div className="pagination" style={{ marginTop: 16 }}>
            <button className="pagination__btn" disabled={page <= 1} onClick={() => setPage(page - 1)}>
              ← 上一页
            </button>
            <span className="pagination__info">
              第 {page} / {totalPages || 1} 页 · 共 {totalRecords} 条
            </span>
            <button className="pagination__btn" disabled={page >= totalPages} onClick={() => setPage(page + 1)}>
              下一页 →
            </button>
          </div>
        )}
      </div>

      {authDialogAccount && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            background: 'rgba(15, 23, 42, 0.52)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: 20,
            zIndex: 1000,
          }}
          onClick={closeAuthDialog}
        >
          <div
            className="card"
            style={{ width: 'min(760px, 100%)', padding: 28, display: 'grid', gap: 16 }}
            onClick={(event) => event.stopPropagation()}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'flex-start' }}>
              <div>
                <div style={{ fontSize: 22, fontWeight: 700 }}>授权登录详情</div>
                <div style={{ marginTop: 6, color: 'var(--text-muted)', fontSize: 14 }}>
                  当前卡片账号：{authDialogAccount.email || '未命名账号'}
                </div>
              </div>
              <button className="btn btn-sm" type="button" onClick={closeAuthDialog}>
                关闭
              </button>
            </div>

            {!activeAuthSession ? (
              <div style={{ color: 'var(--text-muted)', fontSize: 14 }}>
                还没有生成授权链接，请先点击卡片上的 `授权登录`。
              </div>
            ) : (
              <>
                <div
                  style={{
                    padding: 14,
                    borderRadius: 'var(--radius-md)',
                    background: 'var(--bg-secondary)',
                    border: '1px solid var(--border-color)',
                    display: 'grid',
                    gap: 10,
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'center' }}>
                    <div style={{ fontWeight: 600 }}>步骤 1：完成授权登录</div>
                    <span
                      style={{
                        padding: '4px 10px',
                        borderRadius: 999,
                        fontSize: 12,
                        fontWeight: 600,
                        color: activeAuthBadge.color,
                        background: activeAuthBadge.bg,
                      }}
                    >
                      {activeAuthBadge.text}
                    </span>
                  </div>
                  <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                    打开下面的授权链接，完成 OpenAI 登录。登录结束后浏览器会跳到 `http://localhost:1455/...`，此时把地址栏里的完整 URL 复制回来提交。
                  </div>
                  <div
                    style={{
                      padding: 12,
                      borderRadius: 12,
                      background: '#0f172a',
                      color: '#e2e8f0',
                      fontSize: 12,
                      lineHeight: 1.7,
                      wordBreak: 'break-all',
                    }}
                  >
                    {activeAuthSession.authUrl}
                  </div>
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <button
                      className="btn btn-secondary btn-sm"
                      type="button"
                      onClick={() => copyText(activeAuthSession.authUrl, '授权链接已复制')}
                    >
                      复制连接
                    </button>
                    <button
                      className="btn btn-sm"
                      type="button"
                      onClick={() => openExternalUrl(activeAuthSession.authUrl, 'OpenAI 授权登录')}
                    >
                      打开连接
                    </button>
                  </div>
                </div>

                <div
                  style={{
                    padding: 14,
                    borderRadius: 'var(--radius-md)',
                    background: 'var(--bg-secondary)',
                    border: '1px solid var(--border-color)',
                    display: 'grid',
                    gap: 10,
                  }}
                >
                  <div style={{ fontWeight: 600 }}>步骤 2：提交回调 URL</div>
                  <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                    当授权跳转到 `http://localhost:1455/auth/callback?...` 后，复制完整 URL 粘贴到这里提交。
                  </div>
                  <textarea
                    value={activeAuthSession.callbackInput}
                    onChange={(event) => updateCallbackInput(authDialogAccount.id, event.target.value)}
                    rows={4}
                    placeholder="请粘贴完整的 localhost 回调 URL"
                    style={{
                      width: '100%',
                      borderRadius: 12,
                      border: '1px solid var(--border-color)',
                      padding: 12,
                      resize: 'vertical',
                      fontFamily: 'ui-monospace, SFMono-Regular, Menlo, monospace',
                      fontSize: 12,
                    }}
                  />
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <button
                      className="btn btn-ghost btn-sm"
                      type="button"
                      onClick={() => submitCallbackUrl(authDialogAccount)}
                      disabled={!!authSubmitLoading[authDialogAccount.id]}
                    >
                      {authSubmitLoading[authDialogAccount.id] ? '提交中...' : '提交回调URL'}
                    </button>
                  </div>
                </div>
                <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                  当前实验已验证：授权登录不能稳定替代浏览器中的 ChatGPT 账号上下文，因此这里暂不再提供基于授权结果直接生成 Team 连接的入口。当前这条链路主要用于把 OAuth 凭证正式回填到系统账号，并投入号池。
                </div>
              </>
            )}
          </div>
        </div>
      )}

      {teamDialogAccount && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            background: 'rgba(15, 23, 42, 0.52)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: 20,
            zIndex: 1000,
          }}
          onClick={closeTeamDialog}
        >
          <div
            className="card"
            style={{ width: 'min(560px, 100%)', padding: 28, display: 'grid', gap: 16 }}
            onClick={(event) => event.stopPropagation()}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, alignItems: 'flex-start' }}>
              <div>
                <div style={{ fontSize: 22, fontWeight: 700 }}>获取 Team</div>
                <div style={{ marginTop: 6, color: 'var(--text-muted)', fontSize: 14 }}>
                  当前账号：{teamDialogAccount.email || '未命名账号'}
                </div>
              </div>
              <button className="btn btn-sm" type="button" onClick={closeTeamDialog}>
                关闭
              </button>
            </div>

            <div
              style={{
                padding: 14,
                borderRadius: 'var(--radius-md)',
                background: 'var(--bg-secondary)',
                border: '1px solid var(--border-color)',
                display: 'grid',
                gap: 10,
              }}
            >
              <div style={{ fontWeight: 600 }}>建议操作顺序</div>
              <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                先点击 <code>{teamLoginButtonLabel}</code>，在新标签页里完成当前账号登录；确认登录成功后，再回到这里点击 <code>开通Team</code> 跳转到支付连接。
              </div>
              {HELPER_EXPERIMENT_ENABLED ? (
                <>
                  <div style={{ fontSize: 12, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                    当前阶段已接入 profile 会话底座、目录初始化、登录入口与 Team 入口统一编排。若 `launchSupported = false`，说明当前纯 Web 架构仍不能强制在独立 profile 中直接启动浏览器。
                  </div>
                  <div style={{ fontSize: 12, color: 'var(--text-muted)', lineHeight: 1.8 }}>
                    Profile Key：{activeTeamProfile?.profileKey || teamDialogAccount.profileKey || '-'}
                    <br />
                    Profile 状态：{activeTeamProfileStatus}
                    <br />
                    Profile 路径：{activeTeamProfile?.profilePath || teamDialogAccount.profilePath || '-'}
                    <br />
                    最近使用：{formatDateTime(activeTeamProfile?.lastProfileUsedAt || teamDialogAccount.lastProfileUsedAt)}
                    <br />
                    Launch Mode：{activeTeamProfile?.launchMode || '-'}
                    <br />
                    Launch Supported：{String(activeTeamProfile?.launchSupported ?? false)}
                    <br />
                    Helper 状态：{localHelperState.status === 'online' ? 'ONLINE' : localHelperState.status === 'checking' ? 'CHECKING' : 'OFFLINE'}
                  </div>
                </>
              ) : (
                <div style={{ fontSize: 12, color: 'var(--text-muted)', lineHeight: 1.8 }}>
                  当前版本先使用普通 Web 方式打开 ChatGPT 登录页和 Team 支付页。独立 helper / 自定义协议方案已标记为后续版本升级 TODO，本版本前端先不继续暴露相关入口。
                </div>
              )}
            </div>

            {HELPER_EXPERIMENT_ENABLED && (
              <div
                style={{
                  padding: 12,
                  borderRadius: 'var(--radius-md)',
                  border: `1px solid ${helperOnline ? '#16a34a' : '#94a3b8'}`,
                  background: helperOnline ? '#f0fdf4' : '#f8fafc',
                  color: helperOnline ? '#166534' : '#475569',
                  fontSize: 13,
                  lineHeight: 1.7,
                }}
              >
                <div style={{ fontWeight: 600, marginBottom: 6 }}>
                  本机 Helper：{helperOnline ? '已连接' : localHelperState.status === 'checking' ? '检测中' : '未连接'}
                </div>
                <div>{localHelperState.message}</div>
                {localHelperState.version && <div>版本：{localHelperState.version}</div>}
                {localHelperState.browserPath && <div>浏览器：{localHelperState.browserPath}</div>}
                {localHelperState.profileBaseDir && <div>本机 Profile 根目录：{localHelperState.profileBaseDir}</div>}
              </div>
            )}

            {HELPER_EXPERIMENT_ENABLED && !effectiveTeamLaunchSupported && (
              <div
                style={{
                  padding: 12,
                  borderRadius: 'var(--radius-md)',
                  border: '1px solid #f59e0b',
                  background: '#fffbeb',
                  color: '#92400e',
                  fontSize: 13,
                  lineHeight: 1.7,
                }}
              >
                当前服务器版还没有“真正独立 profile 启动器”。所以这里的“登录 ChatGPT / 开通Team”只能在你当前浏览器里打开，能完成流程，但还不能从系统层面保证绝不串账号。
              </div>
            )}

            {HELPER_EXPERIMENT_ENABLED && helperOnline && (
              <div
                style={{
                  padding: 12,
                  borderRadius: 'var(--radius-md)',
                  border: '1px solid #16a34a',
                  background: '#f0fdf4',
                  color: '#166534',
                  fontSize: 13,
                  lineHeight: 1.7,
                }}
              >
                当前已检测到本机 Helper。接下来点击“进入独立登录环境”和“开通Team”时，会优先尝试按本机独立 profile 启动浏览器，而不是直接在当前网页标签里打开。
              </div>
            )}

            {teamPrepareLoading[teamDialogAccount.id] && (
              <div style={{ fontSize: 13, color: 'var(--text-muted)' }}>正在加载 profile 状态，请稍候...</div>
            )}

            <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
              <button
                className="btn btn-secondary btn-sm"
                type="button"
                onClick={() => openProfileLoginEntry(teamDialogAccount)}
                disabled={!!teamLoginEntryLoading[teamDialogAccount.id] || !!teamPrepareLoading[teamDialogAccount.id]}
              >
                {teamLoginEntryLoading[teamDialogAccount.id] ? '打开中...' : teamLoginButtonLabel}
              </button>
              {HELPER_EXPERIMENT_ENABLED && (
                <>
                  <button
                    className="btn btn-sm"
                    type="button"
                    onClick={() => detectLocalHelper(false)}
                  >
                    {localHelperState.status === 'checking' ? '检测中...' : '检测本机Helper'}
                  </button>
                  <button
                    className="btn btn-sm"
                    type="button"
                    onClick={() => markTeamProfileLoggedIn(teamDialogAccount)}
                    disabled={!!teamMarkLoggedInLoading[teamDialogAccount.id]}
                  >
                    {teamMarkLoggedInLoading[teamDialogAccount.id] ? '提交中...' : '我已完成登录'}
                  </button>
                  <button
                    className="btn btn-sm"
                    type="button"
                    onClick={() => refreshTeamProfileStatus(teamDialogAccount)}
                    disabled={!!teamPrepareLoading[teamDialogAccount.id]}
                  >
                    {teamPrepareLoading[teamDialogAccount.id] ? '刷新中...' : '刷新状态'}
                  </button>
                  <button
                    className="btn btn-sm"
                    type="button"
                    onClick={() => resetTeamProfileSession(teamDialogAccount)}
                    disabled={!!teamResetLoading[teamDialogAccount.id]}
                  >
                    {teamResetLoading[teamDialogAccount.id] ? '重置中...' : '重置会话'}
                  </button>
                </>
              )}
              <button
                className="btn btn-sm"
                type="button"
                onClick={() => openTeamCheckoutViaProfile(teamDialogAccount)}
                disabled={!!teamLoading[teamDialogAccount.id] || !!teamPrepareLoading[teamDialogAccount.id]}
              >
                {teamLoading[teamDialogAccount.id] ? '处理中...' : '开通Team'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
