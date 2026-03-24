import { useState, useEffect, useCallback, useRef } from 'react';
import { getCurrentConfig, saveConfig, resetConfig, testProxy } from '../api/configApi';
import type { ProxyTestResponse, UserConfigDTO } from '../types/config';

type ToastType = 'success' | 'error' | 'info';
interface Toast {
  id: number;
  type: ToastType;
  message: string;
}
const EMOJI_MAP: Record<ToastType, string> = { success: '✅', error: '❌', info: 'ℹ️' };

type FormData = {
  mailDomain: string;
  cfMailApiBase: string;
  adminPasswords: string;
  jwtToken: string;
  proxyUrl: string;
};

const EMPTY_FORM_DATA: FormData = {
  mailDomain: '',
  cfMailApiBase: '',
  adminPasswords: '',
  jwtToken: '',
  proxyUrl: '',
};

export default function ConfigPage() {
  const [configType, setConfigType] = useState<'default' | 'custom'>('default');
  const [formData, setFormData] = useState<FormData>({ ...EMPTY_FORM_DATA });
  
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [isMaskedData, setIsMaskedData] = useState(false); // 标记是否为脱敏数据
  const [wasMaskedData, setWasMaskedData] = useState(false);
  const [proxyTesting, setProxyTesting] = useState(false);
  const [proxyTestResult, setProxyTestResult] = useState<ProxyTestResponse | null>(null);
  const [showProxyTip, setShowProxyTip] = useState(false);
  const proxyTipWrapRef = useRef<HTMLDivElement | null>(null);

  const isProxyUrlValid = useCallback((value: string) => {
    const trimmed = value.trim();
    if (!trimmed) return true;
    try {
      const url = new URL(trimmed);
      const schemeOk = ['http:', 'https:', 'socks5:'].includes(url.protocol);
      const portOk = url.port && Number(url.port) > 0;
      return schemeOk && !!url.hostname && portOk;
    } catch {
      return false;
    }
  }, []);

  // Toast
  const [toasts, setToasts] = useState<Toast[]>([]);
  const toastId = useRef(0);
  const showToast = useCallback((type: ToastType, message: string) => {
    const id = ++toastId.current;
    setToasts((prev) => [...prev, { id, type, message }]);
    setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), 3500);
  }, []);

  const fetchConfig = useCallback(async () => {
    setLoading(true);
    try {
      const data = await getCurrentConfig();
      if (data.hasCustomConfig === 1) {
        const masked =
          data.isMasked === true ||
          data.adminPasswords === '********' ||
          data.jwtToken === '******' ||
          !!data.mailDomain?.includes('***') ||
          !!data.cfMailApiBase?.includes('***') ||
          !!data.proxyUrl?.includes('***');
        setConfigType('custom');
        setFormData({
          mailDomain: data.mailDomain || '',
          cfMailApiBase: data.cfMailApiBase || '',
          adminPasswords: data.adminPasswords || '', // 此时通常是脱敏数据
          jwtToken: data.jwtToken || '',
          proxyUrl: data.proxyUrl || '',
        });
        setIsMaskedData(masked);
        setWasMaskedData(masked);
      } else {
        setConfigType('default');
        setFormData({ ...EMPTY_FORM_DATA });
        setIsMaskedData(false);
        setWasMaskedData(false);
      }
    } catch (e: any) {
      showToast('error', e.message);
    } finally {
      setLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    fetchConfig();
  }, [fetchConfig]);

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      const target = event.target as Node;
      if (proxyTipWrapRef.current && !proxyTipWrapRef.current.contains(target)) {
        setShowProxyTip(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);


  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (configType === 'default') {
      try {
        await resetConfig();
        showToast('success', '已恢复使用系统默认配置！今日配额为 1 次。');
        fetchConfig();
      } catch (e: any) {
        showToast('error', e.message);
      }
      return;
    }

    // 校验必填项
    if (!formData.mailDomain || !formData.cfMailApiBase || !formData.adminPasswords || !formData.jwtToken) {
      showToast('error', '请填写完整这四项必填配置（含 JWT_TOKEN）');
      return;
    }
    if (formData.proxyUrl && !isProxyUrlValid(formData.proxyUrl)) {
      showToast('error', '代理地址格式错误，仅支持 http(s):// 或 socks5://');
      return;
    }

    const hasMaskedValues =
      wasMaskedData &&
      Object.values(formData).some((value) => value.includes('***') || value === '********');

    setSaving(true);
    try {
      await saveConfig({
        hasCustomConfig: 1,
        mailDomain: formData.mailDomain,
        cfMailApiBase: formData.cfMailApiBase,
        adminPasswords: formData.adminPasswords,
        jwtToken: formData.jwtToken,
        proxyUrl: formData.proxyUrl,
        isMasked: hasMaskedValues,
      });
      showToast('success', '🎉 您的专属配置已保存！今日配额已提升至 3 次。');
      fetchConfig();
    } catch (e: any) {
      showToast('error', e.message);
    } finally {
      setSaving(false);
    }
  };

  const handleTestProxy = async () => {
    const proxy = formData.proxyUrl.trim();
    if (!proxy) {
      showToast('error', '请先填写代理地址');
      return;
    }
    if (!isProxyUrlValid(proxy)) {
      showToast('error', '代理地址格式错误，仅支持 http(s):// 或 socks5://');
      return;
    }
    setProxyTesting(true);
    setProxyTestResult(null);
    try {
      const result = await testProxy(proxy);
      setProxyTestResult(result);
      if (result.ok) {
        const loc = result.loc ? `地区: ${result.loc}` : '地区未知';
        showToast('success', `代理可用（${loc}）`);
      } else {
        showToast('error', result.message || '代理不可用');
      }
    } catch (e: any) {
      showToast('error', e.message);
    } finally {
      setProxyTesting(false);
    }
  };

  const handleClearMaskAndEdit = () => {
    setIsMaskedData(false);
    setProxyTestResult(null);
  };

  const handleClearField = (field: keyof FormData) => {
    setFormData((prev) => ({ ...prev, [field]: '' }));
    if (field === 'proxyUrl') {
      setProxyTestResult(null);
    }
  };


  return (
    <div className="app-container" style={{ paddingBottom: 48, maxWidth: 800 }}>
      {/* Toast Container */}
      <div className="toast-container">
        {toasts.map((t) => (
          <div key={t.id} className={`toast toast--${t.type}`}>
            <span>{EMOJI_MAP[t.type]}</span><span>{t.message}</span>
          </div>
        ))}
      </div>

      <div className="card" style={{ padding: 40 }}>
        <h2 style={{ fontSize: 24, marginBottom: 8, display: 'flex', alignItems: 'center', gap: 10 }}>
          <span>⚙️</span> 我的注册配置
        </h2>
        <p style={{ color: 'var(--text-muted)', marginBottom: 32, fontSize: 14 }}>
          您可以选择使用系统提供的默认代理邮箱进行注册，或者接入您自己的专属域名邮箱。
          <br/>
          <span style={{ color: 'var(--accent-purple-light)' }}>✨ 提示：接入自己的域名邮箱，每日可使用配额将从 1 次提升至 3 次！</span>
        </p>

        {loading ? (
          <div style={{ display: 'flex', justifyContent: 'center', padding: 40 }}><div className="spinner" /></div>
        ) : (
          <form onSubmit={handleSave}>
            <div style={{ display: 'flex', gap: 16, marginBottom: 32 }}>
              <div
                onClick={() => setConfigType('default')}
                style={{
                  flex: 1, padding: '20px', borderRadius: 'var(--radius-md)', cursor: 'pointer',
                  border: `2px solid ${configType === 'default' ? 'var(--accent-purple)' : 'var(--border-color)'}`,
                  background: configType === 'default' ? 'rgba(124, 58, 237, 0.08)' : 'var(--bg-secondary)',
                  transition: 'all 0.2s'
                }}
              >
                <h3 style={{ marginBottom: 8, color: configType === 'default' ? 'var(--text-primary)' : 'var(--text-secondary)' }}>🌍 默认配置</h3>
                <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>使用平台提供的公共网络环境和邮箱后缀。配额：1次/天。</p>
              </div>
              <div
                onClick={() => setConfigType('custom')}
                style={{
                  flex: 1, padding: '20px', borderRadius: 'var(--radius-md)', cursor: 'pointer',
                  border: `2px solid ${configType === 'custom' ? 'var(--accent-cyan)' : 'var(--border-color)'}`,
                  background: configType === 'custom' ? 'rgba(6, 182, 212, 0.08)' : 'var(--bg-secondary)',
                  transition: 'all 0.2s'
                }}
              >
                <h3 style={{ marginBottom: 8, color: configType === 'custom' ? 'var(--text-primary)' : 'var(--text-secondary)' }}>🛠️ 专属配置</h3>
                <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>连接您自己的 Cloudflare Worker。配额：3次/天。</p>
              </div>
            </div>

            {configType === 'custom' && (
              <div style={{ background: 'var(--bg-secondary)', padding: '24px', borderRadius: 'var(--radius-md)', marginBottom: 32 }}>
                
                {isMaskedData && (
                  <div style={{ 
                    marginBottom: 20, padding: '12px 16px', background: 'var(--color-warning-bg)', 
                    color: 'var(--color-warning)', borderRadius: '6px', fontSize: 13, display: 'flex', justifyContent: 'space-between', alignItems: 'center'
                  }}>
                    <span>数据已脱敏。为保护安全，密码仅显示星号。</span>
                    <button type="button" className="btn btn-sm btn-ghost" onClick={handleClearMaskAndEdit} style={{ background: 'rgba(255,255,255,0.1)', color: 'white', border: 'none' }}>重新编辑配置</button>
                  </div>
                )}

                <div className="form-group">
                  <label className="form-label">MAIL_DOMAIN (邮箱域名)</label>
                  <div className="form-input-wrap">
                    <input
                      type="text"
                      className="form-input form-input--clearable"
                      value={formData.mailDomain}
                      onChange={(e) => setFormData({ ...formData, mailDomain: e.target.value })}
                      placeholder="例: google.com"
                      disabled={isMaskedData}
                      required={configType === 'custom'}
                    />
                    <button
                      type="button"
                      className="form-input-clear"
                      aria-label="清空 MAIL_DOMAIN"
                      onClick={() => handleClearField('mailDomain')}
                      disabled={isMaskedData || !formData.mailDomain}
                    >
                      ×
                    </button>
                  </div>
                </div>

                <div className="form-group">
                  <label className="form-label">CF_MAIL_API_BASE (Cloudflare Worker 代理地址)</label>
                  <div className="form-input-wrap">
                    <input
                      type="text"
                      className="form-input form-input--clearable"
                      value={formData.cfMailApiBase}
                      onChange={(e) => setFormData({ ...formData, cfMailApiBase: e.target.value })}
                      placeholder="例: https://apimail.xxxxx.workers.dev"
                      disabled={isMaskedData}
                      required={configType === 'custom'}
                    />
                    <button
                      type="button"
                      className="form-input-clear"
                      aria-label="清空 CF_MAIL_API_BASE"
                      onClick={() => handleClearField('cfMailApiBase')}
                      disabled={isMaskedData || !formData.cfMailApiBase}
                    >
                      ×
                    </button>
                  </div>
                </div>

                <div className="form-group">
                  <label className="form-label">PROXY_URL (HTTP/SOCKS5 代理地址，可选)</label>
                  <div ref={proxyTipWrapRef} style={{ position: 'relative' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      <div className="form-input-wrap" style={{ flex: 1 }}>
                        <input
                          type="text"
                          className="form-input form-input--clearable"
                          value={formData.proxyUrl}
                          onChange={(e) => {
                            setFormData({ ...formData, proxyUrl: e.target.value });
                            if (proxyTestResult) {
                              setProxyTestResult(null);
                            }
                          }}
                          placeholder="例: http://127.0.0.1:7890 或 socks5://127.0.0.1:7890"
                          disabled={isMaskedData}
                        />
                        <button
                          type="button"
                          className="form-input-clear"
                          aria-label="清空 PROXY_URL"
                          onClick={() => handleClearField('proxyUrl')}
                          disabled={isMaskedData || !formData.proxyUrl}
                        >
                          ×
                        </button>
                      </div>
                      <button
                        type="button"
                        aria-label="代理说明"
                        onClick={() => setShowProxyTip((prev) => !prev)}
                        style={{
                          width: 26,
                          height: 26,
                          borderRadius: '50%',
                          border: '1px solid var(--border-color)',
                          background: 'var(--bg-secondary)',
                          color: 'var(--text-muted)',
                          cursor: 'pointer',
                          fontWeight: 700,
                          lineHeight: '24px',
                        }}
                      >
                        ?
                      </button>
                    </div>
                    <div
                      style={{
                        position: 'absolute',
                        right: 0,
                        top: 'calc(100% + 8px)',
                        maxWidth: 360,
                        padding: '10px 12px',
                        borderRadius: 8,
                        background: 'var(--bg-secondary)',
                        border: '1px solid var(--border-color)',
                        color: 'var(--text-secondary)',
                        fontSize: 12,
                        lineHeight: 1.5,
                        boxShadow: '0 8px 24px rgba(0,0,0,0.08)',
                        opacity: showProxyTip ? 1 : 0,
                        transform: showProxyTip ? 'translateY(0)' : 'translateY(-6px)',
                        visibility: showProxyTip ? 'visible' : 'hidden',
                        transition: 'opacity 0.2s ease, transform 0.2s ease, visibility 0.2s ease',
                        pointerEvents: showProxyTip ? 'auto' : 'none',
                        zIndex: 10,
                      }}
                    >
                      可填写你自己的 HTTP/SOCKS5 代理地址；如果留空，则注册会走平台默认代理池。留空场景下，邮箱创建、OTP 拉取与 session reuse 的 OTP 会自动直连（绕过代理）；若你填写了代理地址，则全流程走你的代理。
                    </div>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 12, marginTop: 10 }}>
                    <button
                      type="button"
                      className="btn btn-sm btn-ghost"
                      onClick={handleTestProxy}
                      disabled={isMaskedData || proxyTesting}
                      style={{ padding: '6px 12px' }}
                    >
                      {proxyTesting ? '测试中...' : '测试代理'}
                    </button>
                    {proxyTestResult && (
                      <div style={{ fontSize: 12, color: proxyTestResult.ok ? 'var(--color-success)' : 'var(--color-danger)' }}>
                        {proxyTestResult.ok ? (
                          <span>
                            可用 | IP: {proxyTestResult.ip || '-'} | 地区: {proxyTestResult.loc || '-'} | 机房: {proxyTestResult.colo || '-'}
                          </span>
                        ) : (
                          <span>{proxyTestResult.message || '代理不可用'}</span>
                        )}
                      </div>
                    )}
                  </div>
                </div>

                <div className="form-group">
                  <label className="form-label">ADMIN_PASSWORDS (安全秘钥/密码)</label>
                  <div className="form-input-wrap">
                    <input
                      type="password"
                      className="form-input form-input--clearable"
                      value={formData.adminPasswords}
                      onChange={(e) => setFormData({ ...formData, adminPasswords: e.target.value })}
                      placeholder="请输入密码（存入后端会自动加密）"
                      disabled={isMaskedData}
                      required={configType === 'custom'}
                    />
                    <button
                      type="button"
                      className="form-input-clear"
                      aria-label="清空 ADMIN_PASSWORDS"
                      onClick={() => handleClearField('adminPasswords')}
                      disabled={isMaskedData || !formData.adminPasswords}
                    >
                      ×
                    </button>
                  </div>
                </div>

                <div className="form-group" style={{ marginBottom: 0 }}>
                  <label className="form-label">JWT_TOKEN (必填)</label>
                  <div className="form-input-wrap">
                    <input
                      type="text"
                      className="form-input form-input--clearable"
                      value={formData.jwtToken}
                      onChange={(e) => setFormData({ ...formData, jwtToken: e.target.value })}
                      placeholder="请输入 JWT_TOKEN"
                      disabled={isMaskedData}
                      required={configType === 'custom'}
                    />
                    <button
                      type="button"
                      className="form-input-clear"
                      aria-label="清空 JWT_TOKEN"
                      onClick={() => handleClearField('jwtToken')}
                      disabled={isMaskedData || !formData.jwtToken}
                    >
                      ×
                    </button>
                  </div>
                </div>
              </div>
            )}

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 12, marginTop: 32 }}>
              {configType === 'custom' && isMaskedData && (
                <button
                  type="button"
                  className="btn btn-ghost"
                  onClick={handleClearMaskAndEdit}
                  style={{ height: 44, padding: '0 28px' }}
                >
                  编辑配置
                </button>
              )}
              <button 
                type="submit" 
                className="btn btn-primary" 
                disabled={saving || (configType === 'custom' && isMaskedData)}
                style={{ height: 44, padding: '0 32px' }}
              >
                {saving ? (
                  <><div className="spinner" /> <span>保存中...</span></>
                ) : (
                  <span>💾 {configType === 'default' ? '使用默认并保存' : '保存专属配置'}</span>
                )}
              </button>
            </div>
          </form>
        )}
      </div>

    </div>
  );
}
