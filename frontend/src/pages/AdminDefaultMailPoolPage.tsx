import { useCallback, useEffect, useRef, useState } from 'react';
import {
  createDefaultMailConfig,
  deleteDefaultMailConfig,
  listDefaultMailConfigs,
  updateDefaultMailConfig,
  updateDefaultMailConfigStatus,
} from '../api/defaultMailPool';
import type { DefaultMailPoolConfig, DefaultMailPoolConfigSaveRequest } from '../types/defaultMailPool';

type ToastType = 'success' | 'error' | 'info';
interface Toast {
  id: number;
  type: ToastType;
  message: string;
}

const EMOJI_MAP: Record<ToastType, string> = { success: '✅', error: '❌', info: 'ℹ️' };

const EMPTY_FORM: DefaultMailPoolConfigSaveRequest = {
  name: '',
  mailDomain: '',
  cfMailApiBase: '',
  adminPassword: '',
  jwtToken: '',
  weight: 1,
  sortOrder: 0,
  enabled: true,
  remark: '',
};

export default function AdminDefaultMailPoolPage() {
  const [list, setList] = useState<DefaultMailPoolConfig[]>([]);
  const [loading, setLoading] = useState(true);
  const [showModal, setShowModal] = useState(false);
  const [saving, setSaving] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [form, setForm] = useState<DefaultMailPoolConfigSaveRequest>({ ...EMPTY_FORM });
  const [toasts, setToasts] = useState<Toast[]>([]);
  const toastId = useRef(0);

  const showToast = useCallback((type: ToastType, message: string) => {
    const id = ++toastId.current;
    setToasts((prev) => [...prev, { id, type, message }]);
    setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), 3500);
  }, []);

  const fetchList = useCallback(async () => {
    setLoading(true);
    try {
      const rows = await listDefaultMailConfigs();
      setList(rows);
    } catch (e: any) {
      showToast('error', e.message || '加载默认配置池失败');
    } finally {
      setLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    fetchList();
  }, [fetchList]);

  const openCreate = () => {
    setEditingId(null);
    setForm({ ...EMPTY_FORM });
    setShowModal(true);
  };

  const openEdit = (item: DefaultMailPoolConfig) => {
    setEditingId(item.id);
    setForm({
      name: item.name || '',
      mailDomain: item.mailDomain || '',
      cfMailApiBase: item.cfMailApiBase || '',
      adminPassword: '',
      jwtToken: '',
      weight: item.weight || 1,
      sortOrder: item.sortOrder || 0,
      enabled: item.enabled,
      remark: item.remark || '',
    });
    setShowModal(true);
  };

  const onSave = async () => {
    if (!form.name || !form.mailDomain || !form.cfMailApiBase || !form.adminPassword || !form.jwtToken) {
      showToast('error', '名称、域名、API、ADMIN_PASSWORD、JWT_TOKEN 均为必填');
      return;
    }
    if (form.weight < 1) {
      showToast('error', 'weight 不能小于 1');
      return;
    }
    setSaving(true);
    try {
      if (editingId == null) {
        await createDefaultMailConfig(form);
        showToast('success', '默认配置已新增');
      } else {
        await updateDefaultMailConfig(editingId, form);
        showToast('success', '默认配置已更新');
      }
      setShowModal(false);
      await fetchList();
    } catch (e: any) {
      showToast('error', e.message || '保存失败');
    } finally {
      setSaving(false);
    }
  };

  const onToggleStatus = async (item: DefaultMailPoolConfig) => {
    try {
      await updateDefaultMailConfigStatus(item.id, !item.enabled);
      showToast('success', item.enabled ? '已停用配置' : '已启用配置');
      await fetchList();
    } catch (e: any) {
      showToast('error', e.message || '状态更新失败');
    }
  };

  const onDelete = async (item: DefaultMailPoolConfig) => {
    if (!window.confirm(`确定删除默认配置「${item.name}」吗？`)) {
      return;
    }
    try {
      await deleteDefaultMailConfig(item.id);
      showToast('success', '配置已删除');
      await fetchList();
    } catch (e: any) {
      showToast('error', e.message || '删除失败');
    }
  };

  return (
    <div className="app-container" style={{ paddingBottom: 48 }}>
      <div className="toast-container">
        {toasts.map((t) => (
          <div key={t.id} className={`toast toast--${t.type}`}>
            <span>{EMOJI_MAP[t.type]}</span>
            <span>{t.message}</span>
          </div>
        ))}
      </div>

      <div className="card">
        <div className="card-header">
          <h2 className="card-title">🧬 默认邮箱配置池 (MySQL + Redis)</h2>
          <button className="btn btn-primary" onClick={openCreate}>
            + 新增配置
          </button>
        </div>
        <div style={{ color: 'var(--text-muted)', marginBottom: 12, fontSize: 13 }}>
          默认模式下注册将从数据库配置池按 weight 随机命中；服务端会缓存到 Redis（1 天）并在配置变更后立即失效。
        </div>

        {loading ? (
          <div style={{ display: 'flex', justifyContent: 'center', padding: 60 }}>
            <div className="spinner" style={{ width: 32, height: 32, borderWidth: 3 }} />
          </div>
        ) : list.length === 0 ? (
          <div className="empty-state">
            <div className="empty-state__icon">📭</div>
            <div className="empty-state__text">还没有默认配置</div>
            <div className="empty-state__sub">点击右上角“新增配置”开始配置邮箱池</div>
          </div>
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr>
                  <th>名称</th>
                  <th>域名</th>
                  <th>CF API</th>
                  <th>权重</th>
                  <th>排序</th>
                  <th>状态</th>
                  <th>更新时间</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                {list.map((item) => (
                  <tr key={item.id}>
                    <td>{item.name}</td>
                    <td>{item.mailDomain}</td>
                    <td style={{ maxWidth: 260, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                      {item.cfMailApiBase}
                    </td>
                    <td>{item.weight}</td>
                    <td>{item.sortOrder}</td>
                    <td>
                      <span className={`badge ${item.enabled ? 'badge--success' : 'badge--danger'}`}>
                        {item.enabled ? '● 启用' : '● 停用'}
                      </span>
                    </td>
                    <td>{item.updatedAt ? new Date(item.updatedAt).toLocaleString('zh-CN') : '-'}</td>
                    <td>
                      <div style={{ display: 'flex', gap: 6 }}>
                        <button className="btn btn-ghost btn-sm" onClick={() => openEdit(item)}>
                          编辑
                        </button>
                        <button className="btn btn-ghost btn-sm" onClick={() => onToggleStatus(item)}>
                          {item.enabled ? '停用' : '启用'}
                        </button>
                        <button className="btn btn-danger btn-sm" onClick={() => onDelete(item)}>
                          删除
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {showModal && (
        <div className="modal-overlay" onClick={() => !saving && setShowModal(false)}>
          <div className="modal" onClick={(e) => e.stopPropagation()}>
            <div className="modal-title">{editingId == null ? '新增默认配置' : '编辑默认配置'}</div>
            <div style={{ color: 'var(--text-muted)', fontSize: 12, marginBottom: 12 }}>
              编辑时需要重新填写 ADMIN_PASSWORD 与 JWT_TOKEN（系统不会回显明文）。
            </div>

            <div className="form-group">
              <label className="form-label">名称</label>
              <input
                className="form-input"
                value={form.name}
                onChange={(e) => setForm((prev) => ({ ...prev, name: e.target.value }))}
                placeholder="例如：autogpt 主池"
              />
            </div>
            <div className="form-group">
              <label className="form-label">MAIL_DOMAIN</label>
              <input
                className="form-input"
                value={form.mailDomain}
                onChange={(e) => setForm((prev) => ({ ...prev, mailDomain: e.target.value }))}
                placeholder="例如：autogpt.us.ci"
              />
            </div>
            <div className="form-group">
              <label className="form-label">CF_MAIL_API_BASE</label>
              <input
                className="form-input"
                value={form.cfMailApiBase}
                onChange={(e) => setForm((prev) => ({ ...prev, cfMailApiBase: e.target.value }))}
                placeholder="例如：https://mail.worker.dev"
              />
            </div>
            <div className="form-group">
              <label className="form-label">ADMIN_PASSWORD</label>
              <input
                type="password"
                className="form-input"
                value={form.adminPassword}
                onChange={(e) => setForm((prev) => ({ ...prev, adminPassword: e.target.value }))}
                placeholder="必填"
                autoComplete="new-password"
              />
            </div>
            <div className="form-group">
              <label className="form-label">JWT_TOKEN</label>
              <input
                type="password"
                className="form-input"
                value={form.jwtToken}
                onChange={(e) => setForm((prev) => ({ ...prev, jwtToken: e.target.value }))}
                placeholder="必填"
                autoComplete="off"
              />
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
              <div className="form-group">
                <label className="form-label">weight</label>
                <input
                  type="number"
                  className="form-input"
                  min={1}
                  value={form.weight}
                  onChange={(e) => setForm((prev) => ({ ...prev, weight: Number(e.target.value) || 1 }))}
                />
              </div>
              <div className="form-group">
                <label className="form-label">sortOrder</label>
                <input
                  type="number"
                  className="form-input"
                  value={form.sortOrder}
                  onChange={(e) => setForm((prev) => ({ ...prev, sortOrder: Number(e.target.value) || 0 }))}
                />
              </div>
            </div>

            <div className="form-group">
              <label className="form-label">备注</label>
              <input
                className="form-input"
                value={form.remark || ''}
                onChange={(e) => setForm((prev) => ({ ...prev, remark: e.target.value }))}
                placeholder="可选"
              />
            </div>
            <label style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 18 }}>
              <input
                type="checkbox"
                checked={form.enabled}
                onChange={(e) => setForm((prev) => ({ ...prev, enabled: e.target.checked }))}
              />
              保存后启用
            </label>

            <div className="modal-actions">
              <button className="btn btn-ghost" onClick={() => setShowModal(false)} disabled={saving}>
                取消
              </button>
              <button className="btn btn-primary" onClick={onSave} disabled={saving}>
                {saving ? '保存中...' : '保存'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
