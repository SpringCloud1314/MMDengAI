import { useState, useEffect, useCallback, useRef } from 'react';
import type { ActivationKey, KeyStats, PageResult } from '../types';
import { generateKeys, listKeys, revokeKey, getKeyStats } from '../api/keys';

/** Toast 类型 */
type ToastType = 'success' | 'error' | 'info';
interface Toast {
  id: number;
  type: ToastType;
  message: string;
}

const EMOJI_MAP: Record<ToastType, string> = {
  success: '✅',
  error: '❌',
  info: 'ℹ️',
};

export default function AdminKeyPage() {
  // ---- State ----
  const [stats, setStats] = useState<KeyStats>({ total: 0, available: 0, used: 0, revoked: 0 });
  const [keys, setKeys] = useState<ActivationKey[]>([]);
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(0);
  const [totalRecords, setTotalRecords] = useState(0);
  const [filterStatus, setFilterStatus] = useState<number>(-1);
  const [loading, setLoading] = useState(false);

  // Generate modal
  const [showModal, setShowModal] = useState(false);
  const [genCount, setGenCount] = useState(5);
  const [genAssignedTo, setGenAssignedTo] = useState('');
  const [genExpireDays, setGenExpireDays] = useState(1);
  const [generating, setGenerating] = useState(false);

  // Toast
  const [toasts, setToasts] = useState<Toast[]>([]);
  const toastId = useRef(0);

  // ---- Toast helper ----
  const showToast = useCallback((type: ToastType, message: string) => {
    const id = ++toastId.current;
    setToasts((prev) => [...prev, { id, type, message }]);
    setTimeout(() => {
      setToasts((prev) => prev.filter((t) => t.id !== id));
    }, 3500);
  }, []);

  // ---- Data fetching ----
  const fetchStats = useCallback(async () => {
    try {
      const data = await getKeyStats();
      setStats(data);
    } catch (e: any) {
      showToast('error', e.message);
    }
  }, [showToast]);

  const fetchKeys = useCallback(async () => {
    setLoading(true);
    try {
      const data: PageResult<ActivationKey> = await listKeys(page, 10, filterStatus);
      setKeys(data.records);
      setTotalPages(data.pages);
      setTotalRecords(data.total);
    } catch (e: any) {
      showToast('error', e.message);
    } finally {
      setLoading(false);
    }
  }, [page, filterStatus, showToast]);

  useEffect(() => {
    fetchStats();
    fetchKeys();
  }, [fetchStats, fetchKeys]);

  // ---- Handlers ----
  const handleGenerate = async () => {
    if (generating) return;
    setGenerating(true);
    try {
      const newKeys = await generateKeys({
        count: genCount,
        assignedTo: genAssignedTo || undefined,
        expireDays: genExpireDays > 0 ? genExpireDays : undefined,
      });
      showToast('success', `🎉 成功生成 ${newKeys.length} 个 Key！`);
      setShowModal(false);
      setGenCount(5);
      setGenAssignedTo('');
      setGenExpireDays(1);
      setPage(1);
      fetchStats();
      fetchKeys();
    } catch (e: any) {
      showToast('error', e.message);
    } finally {
      setGenerating(false);
    }
  };

  const handleRevoke = async (id: number) => {
    if (!window.confirm('确定要废弃这个 Key 吗？此操作不可逆')) return;
    try {
      await revokeKey(id);
      showToast('success', 'Key 已废弃');
      fetchStats();
      fetchKeys();
    } catch (e: any) {
      showToast('error', e.message);
    }
  };

  const handleCopy = async (keyValue: string) => {
    try {
      await navigator.clipboard.writeText(keyValue);
      showToast('info', '📋 Key 已复制到剪贴板');
    } catch {
      // fallback
      const ta = document.createElement('textarea');
      ta.value = keyValue;
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      showToast('info', '📋 Key 已复制到剪贴板');
    }
  };

  const formatDate = (dateStr: string | null) => {
    if (!dateStr) return '-';
    const d = new Date(dateStr);
    return d.toLocaleString('zh-CN', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    });
  };

  // ---- Render ----
  return (
    <div className="app-container" style={{ paddingBottom: 48 }}>
      {/* Toast Container */}
      <div className="toast-container">
        {toasts.map((t) => (
          <div key={t.id} className={`toast toast--${t.type}`}>
            <span>{EMOJI_MAP[t.type]}</span>
            <span>{t.message}</span>
          </div>
        ))}
      </div>

      {/* Header */}
      <header className="app-header">
        <div className="app-header__brand">
          <div className="app-header__logo">M</div>
          <div>
            <div className="app-header__title">MMDengGPT</div>
            <div className="app-header__subtitle">管理控制台 · Key 管理</div>
          </div>
        </div>
        <button className="btn btn-primary" onClick={() => setShowModal(true)}>
          <span>✨</span>
          <span>生成新 Key</span>
        </button>
      </header>

      {/* Stats */}
      <div className="stats-grid">
        <div className="stat-card stat-card--purple">
          <div className="stat-card__label">总计 Key</div>
          <div className="stat-card__value">{stats.total}</div>
        </div>
        <div className="stat-card stat-card--green">
          <div className="stat-card__label">可用</div>
          <div className="stat-card__value">{stats.available}</div>
        </div>
        <div className="stat-card stat-card--blue">
          <div className="stat-card__label">已使用</div>
          <div className="stat-card__value">{stats.used}</div>
        </div>
        <div className="stat-card stat-card--red">
          <div className="stat-card__label">已废弃</div>
          <div className="stat-card__value">{stats.revoked}</div>
        </div>
      </div>

      {/* Key List Card */}
      <div className="card">
        <div className="card-header">
          <h2 className="card-title">🔑 Key 列表</h2>
          <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
            <span style={{ fontSize: 13, color: 'var(--text-muted)' }}>筛选:</span>
            {[
              { label: '全部', value: -1 },
              { label: '可用', value: 1 },
              { label: '已使用', value: 0 },
              { label: '已废弃', value: 2 },
            ].map((f) => (
              <button
                key={f.value}
                className={`btn btn-sm ${filterStatus === f.value ? 'btn-primary' : 'btn-ghost'}`}
                onClick={() => { setFilterStatus(f.value); setPage(1); }}
              >
                {f.label}
              </button>
            ))}
          </div>
        </div>

        {loading ? (
          <div style={{ display: 'flex', justifyContent: 'center', padding: 60 }}>
            <div className="spinner" style={{ width: 32, height: 32, borderWidth: 3 }} />
          </div>
        ) : keys.length === 0 ? (
          <div className="empty-state">
            <div className="empty-state__icon">🔐</div>
            <div className="empty-state__text">还没有任何 Key</div>
            <div className="empty-state__sub">点击上方 "生成新 Key" 按钮开始创建吧 ~</div>
          </div>
        ) : (
          <>
            <div className="table-wrapper">
              <table>
                <thead>
                  <tr>
                    <th>Key 值</th>
                    <th>状态</th>
                    <th>分配给</th>
                    <th>创建时间</th>
                    <th>过期时间</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  {keys.map((k) => (
                    <tr key={k.id}>
                      <td>
                        <span className="key-value" onClick={() => handleCopy(k.keyValue)}>
                          <span>{k.keyValue}</span>
                          <span className="key-value__icon">📋</span>
                        </span>
                      </td>
                      <td>
                        <span
                          className={`badge ${
                            k.status === 1
                              ? 'badge--success'
                              : k.status === 0
                              ? 'badge--warning'
                              : 'badge--danger'
                          }`}
                        >
                          {k.status === 1 ? '● ' : k.status === 0 ? '● ' : '● '}
                          {k.statusText}
                        </span>
                      </td>
                      <td style={{ color: k.assignedTo ? 'var(--text-primary)' : 'var(--text-muted)' }}>
                        {k.assignedTo || '-'}
                      </td>
                      <td style={{ color: 'var(--text-secondary)', fontSize: 13 }}>
                        {formatDate(k.createdAt)}
                      </td>
                      <td style={{ color: 'var(--text-secondary)', fontSize: 13 }}>
                        {formatDate(k.expiresAt)}
                      </td>
                      <td>
                        <div style={{ display: 'flex', gap: 6 }}>
                          <button
                            className="btn btn-ghost btn-sm"
                            onClick={() => handleCopy(k.keyValue)}
                            title="复制"
                          >
                            📋 复制
                          </button>
                          {k.status === 1 && (
                            <button
                              className="btn btn-danger btn-sm"
                              onClick={() => handleRevoke(k.id)}
                              title="废弃"
                            >
                              🗑️ 废弃
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            {/* Pagination */}
            <div className="pagination">
              <button
                className="pagination__btn"
                disabled={page <= 1}
                onClick={() => setPage(page - 1)}
              >
                ← 上一页
              </button>
              <span className="pagination__info">
                第 {page} / {totalPages} 页 · 共 {totalRecords} 条
              </span>
              <button
                className="pagination__btn"
                disabled={page >= totalPages}
                onClick={() => setPage(page + 1)}
              >
                下一页 →
              </button>
            </div>
          </>
        )}
      </div>

      {/* Generate Modal */}
      {showModal && (
        <div className="modal-overlay" onClick={() => !generating && setShowModal(false)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <div className="modal-title">✨ 生成新 Key</div>

            <div className="form-group">
              <label className="form-label">生成数量</label>
              <input
                type="number"
                className="form-input"
                min={1}
                max={50}
                value={genCount}
                onChange={(e) => setGenCount(Math.max(1, Math.min(50, Number(e.target.value))))}
                placeholder="1-50"
              />
            </div>

            <div className="form-group">
              <label className="form-label">分配给 (备注, 可选)</label>
              <input
                type="text"
                className="form-input"
                value={genAssignedTo}
                onChange={(e) => setGenAssignedTo(e.target.value)}
                placeholder="例: 用户张三"
              />
            </div>

            <div className="form-group">
              <label className="form-label">有效天数 (默认 1 天)</label>
              <input
                type="number"
                className="form-input"
                min={1}
                value={genExpireDays}
                onChange={(e) => setGenExpireDays(Math.max(1, Number(e.target.value)))}
                placeholder="1"
              />
            </div>

            <div className="modal-actions">
              <button
                className="btn btn-ghost"
                onClick={() => setShowModal(false)}
                disabled={generating}
              >
                取消
              </button>
              <button
                className="btn btn-primary"
                onClick={handleGenerate}
                disabled={generating}
              >
                {generating ? (
                  <>
                    <div className="spinner" />
                    <span>生成中...</span>
                  </>
                ) : (
                  <>
                    <span>🚀</span>
                    <span>确认生成</span>
                  </>
                )}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
