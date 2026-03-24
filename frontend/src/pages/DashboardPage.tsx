import { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { getCurrentQuota } from '../api/quotaApi';
import { getErrorStatus } from '../api/userKeyApi';
import { getRegistrationTaskBatchDetail, getRegistrationTaskStatus, listRegistrationTaskBatches, submitRegistrationTask } from '../api/registrationApi';
import { checkin } from '../api/checkinApi';
import { getWalletSummary, redeemWalletKey } from '../api/walletApi';
import type { RegistrationTaskBatchStatus, RegistrationTaskBatchSummary, RegistrationTaskStatus } from '../api/registrationApi';
import type { UserQuota, KeyErrorStatus } from '../types/quota';
import type { WalletSummary } from '../types/wallet';
import { formatDateTime } from '../utils/dateTime';

export default function DashboardPage() {
  const [quota, setQuota] = useState<UserQuota | null>(null);
  const [wallet, setWallet] = useState<WalletSummary | null>(null);
  const [errorStatus, setErrorStatus] = useState<KeyErrorStatus | null>(null);
  const [keyValue, setKeyValue] = useState('');
  const [batchCountInput, setBatchCountInput] = useState('1');

  const [loading, setLoading] = useState(true);
  const [redeeming, setRedeeming] = useState(false);
  const [checkingIn, setCheckingIn] = useState(false);
  const [starting, setStarting] = useState(false);
  const [hasStarted, setHasStarted] = useState(false);
  const [showStartModal, setShowStartModal] = useState(false);
  const [taskMode, setTaskMode] = useState<'register' | 'team' | 'batch' | null>(null);
  const [activeTaskId, setActiveTaskId] = useState<number | null>(null);
  const [activeBatchId, setActiveBatchId] = useState<number | null>(null);
  const [activeBatchTaskIds, setActiveBatchTaskIds] = useState<number[]>([]);
  const [taskStatus, setTaskStatus] = useState<RegistrationTaskStatus | null>(null);
  const [batchStatus, setBatchStatus] = useState<RegistrationTaskBatchStatus | null>(null);
  const [recentBatches, setRecentBatches] = useState<RegistrationTaskBatchSummary[]>([]);

  const [message, setMessage] = useState<{ type: 'error' | 'success'; text: string } | null>(null);

  const fetchData = useCallback(async () => {
    setLoading(true);
    try {
      const [quotaData, errorData, walletData, batchHistory] = await Promise.all([
        getCurrentQuota(),
        getErrorStatus(),
        getWalletSummary(),
        listRegistrationTaskBatches(8),
      ]);
      setQuota(quotaData);
      setErrorStatus(errorData);
      setWallet(walletData);
      setRecentBatches(batchHistory);
    } catch (e: any) {
      setMessage({ type: 'error', text: '初始化状态获取失败: ' + e.message });
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchData();
  }, [fetchData]);

  useEffect(() => {
    if (!activeTaskId) {
      return undefined;
    }

    let stopped = false;
    let timer: number | null = null;

    const poll = async () => {
      try {
        const status = await getRegistrationTaskStatus(activeTaskId);
        if (stopped) {
          return;
        }
        setTaskStatus(status);
        if (status.status === 'PENDING' || status.status === 'RUNNING') {
          timer = window.setTimeout(poll, 3000);
        } else {
          setHasStarted(false);
          await fetchData();
        }
      } catch {
        if (stopped) {
          return;
        }
        timer = window.setTimeout(poll, 5000);
      }
    };

    void poll();

    return () => {
      stopped = true;
      if (timer) {
        window.clearTimeout(timer);
      }
    };
  }, [activeTaskId, fetchData]);

  useEffect(() => {
    if (!activeBatchId) {
      return undefined;
    }

    let stopped = false;
    let timer: number | null = null;

    const poll = async () => {
      try {
        const status = await getRegistrationTaskBatchDetail(activeBatchId);
        if (stopped) {
          return;
        }
        setBatchStatus(status);
        setActiveBatchTaskIds(status.taskIds || []);
        if (status.pendingCount > 0 || status.runningCount > 0) {
          timer = window.setTimeout(poll, 4000);
        } else {
          setHasStarted(false);
          await fetchData();
        }
      } catch {
        if (stopped) {
          return;
        }
        timer = window.setTimeout(poll, 5000);
      }
    };

    void poll();

    return () => {
      stopped = true;
      if (timer) {
        window.clearTimeout(timer);
      }
    };
  }, [activeBatchId, fetchData]);

  const handleRedeem = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!keyValue.trim()) {
      setMessage({ type: 'error', text: '请输入需要兑换的 Activation Key。' });
      return;
    }

    setRedeeming(true);
    setMessage(null);
    try {
      const summary = await redeemWalletKey(keyValue.trim());
      setWallet(summary);
      setKeyValue('');
      setMessage({ type: 'success', text: `兑换成功，当前余额 ${summary.balance}$。` });
      await fetchData();
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message });
      await fetchData();
    } finally {
      setRedeeming(false);
    }
  };

  const handleCheckin = async () => {
    if (checkingIn) {
      return;
    }
    setCheckingIn(true);
    setMessage(null);
    try {
      const result = await checkin();
      if (result.checkedIn) {
        setMessage({ type: 'success', text: `签到成功，获得 ${result.bonus || 0}$，当前余额 ${result.balance || wallet?.balance || 0}$。` });
      } else {
        setMessage({ type: 'success', text: '今天已经签到过了，明天再来领取奖励。' });
      }
      await fetchData();
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message || '签到失败' });
    } finally {
      setCheckingIn(false);
    }
  };

  const handleStart = async (mode: 'register' | 'team') => {
    if (starting || hasStarted) {
      return;
    }
    if ((quota?.remainingCount || 0) <= 0) {
      setMessage({ type: 'error', text: '今日配额已用完，请明天再试。' });
      return;
    }
    if ((wallet?.balance || 0) < (wallet?.executionCost || 1)) {
      setMessage({ type: 'error', text: '余额不足，请先兑换 Key 或签到领取奖励。' });
      return;
    }

    setStarting(true);
    setMessage(null);
    try {
      const response = await submitRegistrationTask({
        autoTeamCheckout: mode === 'team',
        batchCount: 1,
      });
      setHasStarted(true);
      setTaskMode(mode);
      setActiveTaskId(response.taskId);
      setActiveBatchId(null);
      setActiveBatchTaskIds(response.taskIds || [response.taskId]);
      setBatchStatus(null);
      setTaskStatus({
        id: response.taskId,
        status: 'PENDING',
      });
      setShowStartModal(true);
      await fetchData();
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message });
    } finally {
      setStarting(false);
    }
  };

  const handleBatchStart = async () => {
    if (starting || hasStarted) {
      return;
    }
    if (!batchCountValid) {
      setMessage({ type: 'error', text: '批量数量不合法，请检查余额、配额与数量范围。' });
      return;
    }

    setStarting(true);
    setMessage(null);
    try {
      const response = await submitRegistrationTask({
        autoTeamCheckout: false,
        batchCount: parsedBatchCount,
      });
      setHasStarted(true);
      setTaskMode('batch');
      setActiveTaskId(null);
      setActiveBatchId(response.batchId || null);
      setTaskStatus(null);
      setActiveBatchTaskIds(response.taskIds);
      setBatchStatus({
        batchId: response.batchId || null,
        status: 'RUNNING',
        totalCount: response.batchCount,
        autoTeamCheckout: false,
        totalCost: response.batchCount * executionCost,
        pendingCount: response.batchCount,
        runningCount: 0,
        successCount: 0,
        failedCount: 0,
        taskIds: response.taskIds,
        tasks: response.taskIds.map((id) => ({ id, status: 'PENDING' })),
      });
      setShowStartModal(true);
      await fetchData();
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message });
    } finally {
      setStarting(false);
    }
  };

  const handleOpenBatchHistory = async (batchId: number) => {
    try {
      const detail = await getRegistrationTaskBatchDetail(batchId);
      setTaskMode('batch');
      setActiveTaskId(null);
      setActiveBatchId(batchId);
      setActiveBatchTaskIds(detail.taskIds || []);
      setBatchStatus(detail);
      setShowStartModal(true);
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message || '批次详情加载失败' });
    }
  };

  const isLocked = () => {
    if (!errorStatus?.lockedUntil) return false;
    return new Date(errorStatus.lockedUntil) > new Date();
  };

  const parsedBatchCount = Number(batchCountInput);
  const executionCost = wallet?.executionCost || 1;
  const batchCountValid = /^\d+$/.test(batchCountInput)
    && Number.isInteger(parsedBatchCount)
    && parsedBatchCount > 0
    && parsedBatchCount < 50
    && parsedBatchCount * executionCost <= (wallet?.balance || 0)
    && parsedBatchCount <= (quota?.remainingCount || 0);

  const openTeamCheckout = () => {
    if (!taskStatus?.teamCheckoutUrl) {
      return;
    }
    const win = window.open(taskStatus.teamCheckoutUrl, '_blank', 'noopener,noreferrer');
    if (!win) {
      setMessage({ type: 'error', text: '浏览器阻止了新标签页，请检查弹窗设置。' });
    }
  };

  const renderModalContent = () => {
    const status = taskStatus?.status || 'PENDING';

    if (status === 'PENDING' || status === 'RUNNING') {
      return (
        <>
          <div style={{ fontSize: 18, fontWeight: 600, marginBottom: 8 }}>
            {taskMode === 'team' ? '注册中，准备获取 Team' : '注册任务执行中'}
          </div>
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 16 }}>
            {status === 'PENDING' ? '任务已提交，正在排队启动。' : '注册已经开始执行，请稍候。'}
          </div>
          <div style={{ display: 'flex', justifyContent: 'center', marginBottom: 16 }}>
            <div className="spinner" />
          </div>
        </>
      );
    }

    if (status === 'FAILED') {
      return (
        <>
          <div style={{ fontSize: 18, fontWeight: 600, marginBottom: 8 }}>执行失败</div>
          <div style={{ fontSize: 12, color: 'var(--color-danger)', marginBottom: 16 }}>
            {taskStatus?.errorMessage || '注册任务执行失败'}
          </div>
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 16 }}>
            本次执行消耗的 {executionCost}$ 已自动退回余额。
          </div>
        </>
      );
    }

    return (
      <>
        <div style={{ fontSize: 18, fontWeight: 600, marginBottom: 8 }}>
          {taskMode === 'team'
            ? (taskStatus?.teamCheckoutUrl ? '注册成功，Team 链接已准备' : '注册成功，Team 链接待补生成')
            : '执行成功'}
        </div>
        <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 12 }}>
          注册账号：{taskStatus?.email || '未知账号'}
        </div>
        {taskMode === 'team' && taskStatus?.teamCheckoutUrl ? (
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 16 }}>
            已在注册成功回调中尝试生成 Team 短链，点击下方按钮即可前往支付。
          </div>
        ) : taskMode === 'team' ? (
          <div style={{ fontSize: 12, color: 'var(--color-warning)', marginBottom: 16 }}>
            Team 短链暂未生成成功：{taskStatus?.teamCheckoutError || '未知原因'}。你稍后也可以去“升级 ChatGPT”页面手动生成。
          </div>
        ) : (
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 16 }}>
            现在可以去“我的账号”查看账号与 Token。
          </div>
        )}
      </>
    );
  };

  const renderBatchModalContent = () => {
    const status = batchStatus;
    const tasks = status?.tasks || [];
    const complete = !!status && status.pendingCount === 0 && status.runningCount === 0;
    const latestFailed = tasks.filter((task) => task.status === 'FAILED').slice(0, 3);
    const latestSuccess = tasks.filter((task) => task.status === 'SUCCESS').slice(0, 3);

    return (
      <>
        <div style={{ fontSize: 18, fontWeight: 600, marginBottom: 8 }}>
          {complete ? '批量任务执行完成' : '批量任务执行中'}
        </div>
        <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 16 }}>
          本次共提交 {status?.totalCount || activeBatchTaskIds.length} 个注册任务，系统会逐个结算成功与失败结果。
        </div>
        {status?.createdAt && (
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 12 }}>
            批次创建时间：{formatDateTime(status.createdAt)}
          </div>
        )}
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 10, marginBottom: 16, textAlign: 'left' }}>
          <div className="stat-card stat-card--blue">
            <div className="stat-card__label">等待中</div>
            <div className="stat-card__value">{status?.pendingCount || 0}</div>
          </div>
          <div className="stat-card stat-card--blue">
            <div className="stat-card__label">执行中</div>
            <div className="stat-card__value">{status?.runningCount || 0}</div>
          </div>
          <div className="stat-card stat-card--green">
            <div className="stat-card__label">成功</div>
            <div className="stat-card__value">{status?.successCount || 0}</div>
          </div>
          <div className="stat-card stat-card--green" style={{ borderColor: 'rgba(220, 38, 38, 0.18)' }}>
            <div className="stat-card__label">失败</div>
            <div className="stat-card__value">{status?.failedCount || 0}</div>
          </div>
        </div>

        {complete && (
          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 12 }}>
            已完成批量执行。失败任务对应的消耗会自动退回余额和配额。
          </div>
        )}

        {latestSuccess.length > 0 && (
          <div style={{ textAlign: 'left', marginBottom: 12 }}>
            <div style={{ fontSize: 12, fontWeight: 600, marginBottom: 6 }}>最新成功账号</div>
            {latestSuccess.map((task) => (
              <div key={task.id} style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 4 }}>
                #{task.id} · {task.email || '等待写入账号'}
              </div>
            ))}
          </div>
        )}

        {latestFailed.length > 0 && (
          <div style={{ textAlign: 'left', marginBottom: 12 }}>
            <div style={{ fontSize: 12, fontWeight: 600, marginBottom: 6, color: 'var(--color-danger)' }}>最新失败任务</div>
            {latestFailed.map((task) => (
              <div key={task.id} style={{ fontSize: 12, color: 'var(--text-muted)', marginBottom: 4 }}>
                #{task.id} · {task.errorMessage || '执行失败'}
              </div>
            ))}
          </div>
        )}
      </>
    );
  };

  const renderBatchStatusTone = (status: RegistrationTaskBatchSummary['status']) => {
    if (status === 'SUCCESS') {
      return { label: '已完成', color: 'var(--color-success)', bg: 'var(--color-success-bg)' };
    }
    if (status === 'FAILED') {
      return { label: '全部失败', color: 'var(--color-danger)', bg: 'var(--color-danger-bg)' };
    }
    if (status === 'PARTIAL_SUCCESS') {
      return { label: '部分成功', color: 'var(--color-warning)', bg: 'rgba(245, 158, 11, 0.15)' };
    }
    return { label: '进行中', color: 'var(--accent-blue)', bg: 'rgba(14, 165, 233, 0.12)' };
  };

  if (loading) {
    return <div style={{ display: 'flex', justifyContent: 'center', padding: 80 }}><div className="spinner" /></div>;
  }

  return (
    <div className="app-container" style={{ paddingBottom: 48, maxWidth: 900 }}>
      <section className="hero">
        <div className="hero__content">
          <div className="hero__eyebrow">MMDengGPT · 自动注册平台</div>
          <h1 className="hero__title">余额驱动的一键注册工作台</h1>
          <p className="hero__subtitle">
            执行 1 次任务消耗 {executionCost}$，失败自动退回。Activation Key 现在用于兑换余额，不再作为执行前置校验。
          </p>
          <div className="hero__chips">
            <span className="hero__chip">今日配额 {quota?.maxCount || 0}</span>
            <span className="hero__chip">剩余 {quota?.remainingCount || 0}</span>
            <span className="hero__chip">余额 {wallet?.balance || 0}$</span>
          </div>
        </div>
        <div className="hero__panel">
          <div className="hero__panel-title">快速提示</div>
          <ul className="hero__panel-list">
            <li>1 个 Activation Key 可兑换 {wallet?.keyRedeemValue || 1}$。</li>
            <li>签到奖励为 1 - 10$，越小越容易抽中。</li>
            <li>执行失败会自动退回本次消耗的余额和配额。</li>
          </ul>
        </div>
      </section>

      <div className="stats-grid">
        <div className="stat-card stat-card--blue">
          <div className="stat-card__label">当前余额</div>
          <div className="stat-card__value">{wallet?.balance || 0}$</div>
        </div>
        <div className="stat-card stat-card--green">
          <div className="stat-card__label">今日剩余配额</div>
          <div className="stat-card__value">{quota?.remainingCount || 0}</div>
        </div>
        <div className="stat-card stat-card--blue">
          <div className="stat-card__label">单次执行成本</div>
          <div className="stat-card__value">{executionCost}$</div>
        </div>
      </div>

      <div className="card" style={{ padding: 28, marginBottom: 20 }}>
        <div className="card-header">
          <div>
            <h2 className="card-title">🛰 代理能力入口</h2>
            <p style={{ color: 'var(--text-muted)', fontSize: 14, margin: '8px 0 0' }}>
              参考 CLIProxyAPI / New API 的工作台组织方式，把代理 Key 管理和子池编排单独提升为控制台入口。
            </p>
          </div>
        </div>
        <div className="quick-entry-grid">
          <Link to="/proxy#proxy-keys-section" className="quick-entry-card quick-entry-card--blue">
            <div className="quick-entry-card__icon">🔐</div>
            <div className="quick-entry-card__content">
              <div className="quick-entry-card__title">代理 Key 管理</div>
              <div className="quick-entry-card__text">
                创建、启停、查看额度与健康度，像 API 面板一样统一管理商户 Key。
              </div>
            </div>
          </Link>
          <Link to="/proxy#proxy-pool-section" className="quick-entry-card quick-entry-card--orange">
            <div className="quick-entry-card__icon">🧠</div>
            <div className="quick-entry-card__content">
              <div className="quick-entry-card__title">代理池编排</div>
              <div className="quick-entry-card__text">
                从账号池里挑账号进入子池，手动重建指定 Key 的可用池。
              </div>
            </div>
          </Link>
        </div>
      </div>

      {message && (
        <div
          style={{
            padding: '12px 16px',
            borderRadius: 'var(--radius-sm)',
            marginBottom: 24,
            background: message.type === 'error' ? 'var(--color-danger-bg)' : 'var(--color-success-bg)',
            color: message.type === 'error' ? 'var(--color-danger)' : 'var(--color-success)',
            fontSize: '14px',
            display: 'flex',
            alignItems: 'center',
            gap: '8px'
          }}
        >
          {message.type === 'error' ? '❌' : '✅'} {message.text}
        </div>
      )}

      <div className="card" style={{ padding: 28, marginBottom: 20 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: 16, flexWrap: 'wrap', alignItems: 'center' }}>
          <div>
            <h2 style={{ fontSize: 22, marginBottom: 8 }}>每日签到</h2>
            <p style={{ color: 'var(--text-muted)', fontSize: 14, margin: 0 }}>
              每天可签到 1 次，随机获得 1 - 10$，概率从 1$ 到 10$ 逐步递减。
            </p>
          </div>
          <button className="btn btn-primary" style={{ minWidth: 180, height: 44 }} onClick={handleCheckin} disabled={checkingIn || !!wallet?.checkedInToday}>
            {wallet?.checkedInToday ? '今日已签到' : checkingIn ? '签到中...' : '立即签到领余额'}
          </button>
        </div>
      </div>

      <div className="card" style={{ padding: 28, marginBottom: 20, borderTop: isLocked() ? '3px solid var(--color-danger)' : '1px solid var(--border-color)' }}>
        <h2 style={{ fontSize: 22, marginBottom: 8 }}>Activation Key 兑换余额</h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: 24, fontSize: 14 }}>
          输入管理员发放的 Key 后，可将其兑换为 {wallet?.keyRedeemValue || 1}$。兑换功能仍保留错误次数与锁定保护。
        </p>

        {isLocked() && (
          <div style={{ padding: 16, borderRadius: 'var(--radius-md)', marginBottom: 20, background: 'var(--color-danger-bg)', color: 'var(--color-danger)', fontSize: 13 }}>
            兑换功能当前处于安全锁定中，请在 {new Date(errorStatus!.lockedUntil!).toLocaleTimeString()} 后重试。
          </div>
        )}

        <form onSubmit={handleRedeem} style={{ background: 'var(--bg-secondary)', padding: '24px', borderRadius: 'var(--radius-md)' }}>
          <div className="form-group" style={{ marginBottom: 18 }}>
            <label className="form-label">Activation Key</label>
            <input
              type="text"
              className="form-input"
              style={{ fontFamily: 'var(--font-mono)', fontSize: 16, padding: '12px 16px' }}
              value={keyValue}
              onChange={(e) => setKeyValue(e.target.value)}
              placeholder="格式：XXXX-XXXX-XXXX-XXXX-XXXX-XXXX"
              disabled={isLocked()}
              required
            />
            {errorStatus && errorStatus.errorCount > 0 && !isLocked() && (
              <p style={{ color: 'var(--color-warning)', fontSize: 12, marginTop: 8 }}>
                当前已输错 {errorStatus.errorCount} 次，连续 5 次错误将被临时锁定。
              </p>
            )}
          </div>
          <button type="submit" className="btn btn-secondary" style={{ width: '100%', height: 44 }} disabled={redeeming || isLocked()}>
            {redeeming ? '兑换中...' : `兑换并到账 ${wallet?.keyRedeemValue || 1}$`}
          </button>
        </form>
      </div>

      <div className="card" style={{ padding: 28, marginBottom: 20 }}>
        <h2 style={{ fontSize: 22, marginBottom: 8 }}>执行任务</h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: 24, fontSize: 14 }}>
          当前执行条件：余额至少 {executionCost}$，且当日剩余配额大于 0。执行失败会自动退回。
        </p>

        {((wallet?.balance || 0) < executionCost || (quota?.remainingCount || 0) <= 0) && (
          <div style={{ padding: 16, borderRadius: 'var(--radius-md)', marginBottom: 20, background: 'var(--bg-secondary)', color: 'var(--text-muted)', fontSize: 13 }}>
            {(wallet?.balance || 0) < executionCost ? '当前余额不足，请先签到或兑换 Key。' : '今日配额已用完，请明天再试。'}
          </div>
        )}

        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap' }}>
          <button
            className="btn btn-primary"
            style={{ minWidth: '200px', height: 48, fontSize: 16 }}
            onClick={() => handleStart('register')}
            disabled={starting || hasStarted || (wallet?.balance || 0) < executionCost || (quota?.remainingCount || 0) <= 0}
          >
            {hasStarted ? '已提交' : starting ? '任务提交中...' : `立即开始执行 (${executionCost}$)`}
          </button>
          <button
            className="btn btn-secondary"
            style={{ minWidth: '220px', height: 48, fontSize: 16 }}
            onClick={() => handleStart('team')}
            disabled={starting || hasStarted || (wallet?.balance || 0) < executionCost || (quota?.remainingCount || 0) <= 0}
          >
            {hasStarted ? '已提交' : starting ? '任务提交中...' : `开始执行并获取Team (${executionCost}$)`}
          </button>
        </div>

        <div
          style={{
            marginTop: 20,
            padding: 16,
            borderRadius: 'var(--radius-md)',
            background: 'rgba(255,255,255,0.82)',
            border: '1px solid var(--border-color)',
            textAlign: 'left',
          }}
        >
          <div style={{ fontWeight: 600, marginBottom: 8 }}>批量生成</div>
          <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7, marginBottom: 12 }}>
            批量执行现已开放第一版。规则为：数量必须小于 50，且总消耗不能超过余额，也不能超过当日剩余配额。当前默认批量只做“注册账号”，不自动附带 Team。
          </div>
          <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap', alignItems: 'center' }}>
            <input
              type="number"
              min={1}
              max={49}
              step={1}
              className="form-input"
              style={{ maxWidth: 180 }}
              value={batchCountInput}
              onChange={(e) => setBatchCountInput(e.target.value)}
              placeholder="1 - 49"
            />
            <button
              className="btn btn-ghost"
              onClick={handleBatchStart}
              disabled={starting || hasStarted || !batchCountValid}
            >
              {starting ? '批量提交中...' : `批量生成 ${batchCountValid ? `(${parsedBatchCount})` : ''}`}
            </button>
          </div>
          {!batchCountValid && (
            <div style={{ marginTop: 8, fontSize: 12, color: 'var(--color-danger)' }}>
              数量必须是大于 0 且小于 50 的正整数，并且总花费不超过当前余额与剩余配额。
            </div>
          )}
          {batchCountValid && (
            <div style={{ marginTop: 8, fontSize: 12, color: 'var(--text-muted)' }}>
              预设批量数量：{parsedBatchCount}。预计消耗 {parsedBatchCount * executionCost}$，当前余额 {wallet?.balance || 0}$，剩余配额 {quota?.remainingCount || 0}。
            </div>
          )}
        </div>
      </div>

      <div className="card" style={{ padding: 28, marginBottom: 20 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', gap: 16, flexWrap: 'wrap', alignItems: 'center', marginBottom: 16 }}>
          <div>
            <h2 style={{ fontSize: 22, marginBottom: 8 }}>批次历史记录</h2>
            <p style={{ color: 'var(--text-muted)', fontSize: 14, margin: 0 }}>
              这里会保留你最近提交的批量执行记录。即使刷新页面，也可以重新查看某一批的进度与结果。
            </p>
          </div>
          <button className="btn btn-ghost" style={{ height: 40 }} onClick={() => fetchData()}>
            刷新历史
          </button>
        </div>

        {recentBatches.length === 0 ? (
          <div style={{ padding: 18, borderRadius: 'var(--radius-md)', background: 'var(--bg-secondary)', color: 'var(--text-muted)', fontSize: 14 }}>
            暂无批次历史。等你提交一次批量任务后，这里就会开始积累记录。
          </div>
        ) : (
          <div style={{ display: 'grid', gap: 12 }}>
            {recentBatches.map((batch) => {
              const tone = renderBatchStatusTone(batch.status);
              const restorable = batch.status === 'RUNNING';
              return (
                <div
                  key={batch.batchId}
                  style={{
                    padding: 16,
                    borderRadius: 'var(--radius-md)',
                    border: '1px solid var(--border-color)',
                    background: 'rgba(255,255,255,0.82)',
                  }}
                >
                  <div style={{ display: 'flex', justifyContent: 'space-between', gap: 16, flexWrap: 'wrap', alignItems: 'flex-start' }}>
                    <div style={{ minWidth: 260 }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginBottom: 8, flexWrap: 'wrap' }}>
                        <div style={{ fontWeight: 600 }}>批次 #{batch.batchId}</div>
                        <span style={{ padding: '4px 10px', borderRadius: 999, fontSize: 12, background: tone.bg, color: tone.color }}>
                          {tone.label}
                        </span>
                        {batch.autoTeamCheckout && (
                          <span style={{ padding: '4px 10px', borderRadius: 999, fontSize: 12, background: 'rgba(249, 115, 22, 0.16)', color: 'var(--accent-hot)' }}>
                            Team 模式
                          </span>
                        )}
                      </div>
                      <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.8 }}>
                        创建时间：{formatDateTime(batch.createdAt)}
                      </div>
                      <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.8 }}>
                        数量：{batch.batchCount} · 成本：{batch.totalCost}$ · 成功 {batch.successCount} / 失败 {batch.failedCount}
                      </div>
                      <div style={{ fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.8 }}>
                        等待中 {batch.pendingCount} · 执行中 {batch.runningCount}
                      </div>
                    </div>
                    <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
                      <button className="btn btn-secondary" style={{ height: 40 }} onClick={() => handleOpenBatchHistory(batch.batchId)}>
                        {restorable ? '恢复查看' : '查看详情'}
                      </button>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>

      {showStartModal && (
        <div
          style={{
            position: 'fixed',
            inset: 0,
            background: 'rgba(0, 0, 0, 0.35)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            zIndex: 999,
          }}
        >
          <div
            style={{
              width: 360,
              background: '#fff',
              borderRadius: 12,
              padding: 24,
              boxShadow: '0 12px 30px rgba(0,0,0,0.15)',
              textAlign: 'center',
            }}
          >
            {taskMode === 'batch' ? renderBatchModalContent() : renderModalContent()}
            {taskMode === 'team' && taskStatus?.status === 'SUCCESS' && taskStatus.teamCheckoutUrl && (
              <button
                className="btn btn-primary"
                style={{ width: '100%', height: 40, marginBottom: 10 }}
                onClick={openTeamCheckout}
              >
                前往支付
              </button>
            )}
            <button
              className="btn btn-ghost"
              style={{ width: '100%', height: 40 }}
              onClick={() => setShowStartModal(false)}
            >
              {taskMode === 'batch'
                ? ((batchStatus?.pendingCount || 0) > 0 || (batchStatus?.runningCount || 0) > 0 ? '后台继续执行' : '关闭')
                : (taskStatus?.status === 'PENDING' || taskStatus?.status === 'RUNNING' ? '后台继续执行' : '关闭')}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
