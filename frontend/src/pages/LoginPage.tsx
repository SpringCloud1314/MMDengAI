import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { getTurnstileSiteKey, linuxDoLogin, login, register, sendCode } from '../api/authApi';
import { getAuthToken, setAuthToken } from '../auth';
import TurnstileWidget from '../components/TurnstileWidget';

type Mode = 'email' | 'linuxdo';

export default function LoginPage() {
  const navigate = useNavigate();
  const [mode, setMode] = useState<Mode>('email');
  const [isRegister, setIsRegister] = useState(false);
  const [loading, setLoading] = useState(false);
  const [message, setMessage] = useState<{ type: 'error' | 'success'; text: string } | null>(null);

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [codeSending, setCodeSending] = useState(false);

  const [linuxDoId, setLinuxDoId] = useState('');
  const [linuxDoName, setLinuxDoName] = useState('');
  const [linuxDoAvatar, setLinuxDoAvatar] = useState('');

  const [turnstileEnabled, setTurnstileEnabled] = useState(false);
  const [siteKey, setSiteKey] = useState<string | null>(null);
  const [turnstileToken, setTurnstileToken] = useState('');

  const loadTurnstile = useCallback(async () => {
    try {
      const data = await getTurnstileSiteKey();
      setTurnstileEnabled(Boolean(data.enabled && data.siteKey));
      setSiteKey(data.siteKey || null);
    } catch {
      setTurnstileEnabled(false);
      setSiteKey(null);
    }
  }, []);

  useEffect(() => {
    loadTurnstile();
  }, [loadTurnstile]);

  useEffect(() => {
    if (getAuthToken()) {
      navigate('/dashboard', { replace: true });
    }
  }, [navigate]);

  useEffect(() => {
    setTurnstileToken('');
  }, [mode, isRegister]);

  useEffect(() => {
    if (mode === 'linuxdo') {
      setIsRegister(false);
    }
  }, [mode]);

  const handleSendCode = async () => {
    if (!email.trim()) {
      setMessage({ type: 'error', text: '请输入邮箱' });
      return;
    }
    setCodeSending(true);
    setMessage(null);
    try {
      const debugCode = await sendCode(email.trim(), 'REGISTER');
      if (debugCode) {
        setMessage({ type: 'success', text: `验证码已发送（开发模式：${debugCode}）` });
      } else {
        setMessage({ type: 'success', text: '验证码已发送，请检查邮箱' });
      }
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message || '发送失败' });
    } finally {
      setCodeSending(false);
    }
  };

  const handleEmailLogin = async () => {
    if (!email.trim() || !password.trim()) {
      setMessage({ type: 'error', text: '请输入邮箱和密码' });
      return;
    }
    setLoading(true);
    setMessage(null);
    try {
      const data = await login(email.trim(), password.trim());
      setAuthToken(data.token);
      setMessage({ type: 'success', text: '登录成功，正在进入系统...' });
      navigate('/dashboard', { replace: true });
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message || '登录失败' });
    } finally {
      setLoading(false);
    }
  };

  const handleEmailRegister = async () => {
    if (!email.trim() || !code.trim() || !password.trim()) {
      setMessage({ type: 'error', text: '请填写完整注册信息' });
      return;
    }
    if (turnstileEnabled && !turnstileToken) {
      setMessage({ type: 'error', text: '请先完成防机器人验证' });
      return;
    }
    setLoading(true);
    setMessage(null);
    try {
      const data = await register({
        email: email.trim(),
        code: code.trim(),
        password: password.trim(),
        turnstileToken: turnstileEnabled ? turnstileToken : 'skip',
      });
      setAuthToken(data.token);
      setMessage({ type: 'success', text: '注册成功，正在进入系统...' });
      navigate('/dashboard', { replace: true });
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message || '注册失败' });
    } finally {
      setLoading(false);
    }
  };

  const handleLinuxDoLogin = async () => {
    if (!linuxDoId.trim() || !linuxDoName.trim()) {
      setMessage({ type: 'error', text: '请填写 LinuxDO 用户信息' });
      return;
    }
    if (turnstileEnabled && !turnstileToken) {
      setMessage({ type: 'error', text: '请先完成防机器人验证' });
      return;
    }
    setLoading(true);
    setMessage(null);
    try {
      const data = await linuxDoLogin({
        linuxDoId: linuxDoId.trim(),
        username: linuxDoName.trim(),
        avatarUrl: linuxDoAvatar.trim() || undefined,
        turnstileToken: turnstileEnabled ? turnstileToken : 'skip',
      });
      setAuthToken(data.token);
      setMessage({ type: 'success', text: '登录成功，正在进入系统...' });
      navigate('/dashboard', { replace: true });
    } catch (e: any) {
      setMessage({ type: 'error', text: e.message || '登录失败' });
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="app-container" style={{ maxWidth: 860, paddingTop: 48, paddingBottom: 48 }}>
      <div className="card" style={{ padding: 40 }}>
        <h1 style={{ fontSize: 28, marginBottom: 8 }}>欢迎回来</h1>
        <p style={{ color: 'var(--text-muted)', marginBottom: 24 }}>
          请选择登录方式：邮箱登录 / Linux.do 登录
        </p>

        <div style={{ display: 'flex', gap: 12, marginBottom: 24 }}>
          <button
            className={`btn btn-sm ${mode === 'email' ? 'btn-primary' : 'btn-ghost'}`}
            onClick={() => setMode('email')}
            type="button"
          >
            邮箱登录
          </button>
          <button
            className={`btn btn-sm ${mode === 'linuxdo' ? 'btn-primary' : 'btn-ghost'}`}
            onClick={() => setMode('linuxdo')}
            type="button"
          >
            Linux.do 登录
          </button>
        </div>

        {message && (
          <div
            style={{
              padding: '12px 16px',
              borderRadius: 'var(--radius-sm)',
              marginBottom: 24,
              background: message.type === 'error' ? 'var(--color-danger-bg)' : 'var(--color-success-bg)',
              color: message.type === 'error' ? 'var(--color-danger)' : 'var(--color-success)',
              fontSize: 14,
            }}
          >
            {message.text}
          </div>
        )}

        {mode === 'email' ? (
          <div style={{ display: 'grid', gap: 16 }}>
            <div>
              <label className="form-label">邮箱</label>
              <input
                className="form-input"
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                placeholder="you@example.com"
              />
            </div>

            {!isRegister && (
              <div>
                <label className="form-label">密码</label>
                <input
                  className="form-input"
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="请输入密码"
                />
              </div>
            )}

            {isRegister && (
              <>
                <div style={{ display: 'grid', gap: 12 }}>
                  <label className="form-label">验证码</label>
                  <div style={{ display: 'flex', gap: 12 }}>
                    <input
                      className="form-input"
                      style={{ flex: 1 }}
                      value={code}
                      onChange={(e) => setCode(e.target.value)}
                      placeholder="请输入 6 位验证码"
                    />
                    <button
                      className="btn btn-secondary"
                      type="button"
                      onClick={handleSendCode}
                      disabled={codeSending}
                    >
                      {codeSending ? '发送中...' : '发送验证码'}
                    </button>
                  </div>
                </div>
                <div>
                  <label className="form-label">设置密码</label>
                  <input
                    className="form-input"
                    type="password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="至少 6 位"
                  />
                </div>
                {turnstileEnabled && siteKey && (
                  <TurnstileWidget siteKey={siteKey} onVerify={setTurnstileToken} />
                )}
              </>
            )}

            <div style={{ display: 'flex', gap: 12, alignItems: 'center' }}>
              <button
                className="btn btn-primary"
                type="button"
                onClick={isRegister ? handleEmailRegister : handleEmailLogin}
                disabled={loading}
              >
                {loading ? '处理中...' : isRegister ? '完成注册' : '登录'}
              </button>
              <button
                className="btn btn-ghost"
                type="button"
                onClick={() => setIsRegister((prev) => !prev)}
              >
                {isRegister ? '已有账号？去登录' : '没有账号？去注册'}
              </button>
            </div>
          </div>
        ) : (
          <div style={{ display: 'grid', gap: 16 }}>
            <div>
              <label className="form-label">LinuxDO 用户 ID</label>
              <input
                className="form-input"
                value={linuxDoId}
                onChange={(e) => setLinuxDoId(e.target.value)}
                placeholder="linux.do 用户唯一 ID"
              />
            </div>
            <div>
              <label className="form-label">用户名</label>
              <input
                className="form-input"
                value={linuxDoName}
                onChange={(e) => setLinuxDoName(e.target.value)}
                placeholder="LinuxDO 昵称"
              />
            </div>
            <div>
              <label className="form-label">头像 URL (可选)</label>
              <input
                className="form-input"
                value={linuxDoAvatar}
                onChange={(e) => setLinuxDoAvatar(e.target.value)}
                placeholder="https://..."
              />
            </div>
            {turnstileEnabled && siteKey && (
              <TurnstileWidget siteKey={siteKey} onVerify={setTurnstileToken} />
            )}
            <button className="btn btn-primary" type="button" onClick={handleLinuxDoLogin} disabled={loading}>
              {loading ? '处理中...' : '使用 LinuxDO 登录'}
            </button>
            <p style={{ fontSize: 12, color: 'var(--text-muted)' }}>
              Linux.do 登录当前采用手动信息校验模式；如果你需要接入官方 OAuth，我可以继续帮你对接。
            </p>
          </div>
        )}
      </div>
    </div>
  );
}
