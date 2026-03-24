import { useEffect, useState } from 'react';
import { Outlet, Link, useLocation, useNavigate } from 'react-router-dom';
import { getMe, logout } from '../api/authApi';
import { clearAuthToken } from '../auth';

export default function Layout() {
  const location = useLocation();
  const navigate = useNavigate();
  const [role, setRole] = useState<string | null>(null);
  const [collapsed, setCollapsed] = useState(false);

  useEffect(() => {
    getMe()
      .then((user) => setRole(user.role || null))
      .catch(() => setRole(null));
  }, []);

  const navs = [
    { path: '/dashboard', label: '注册控制台', icon: '🚀', shortLabel: '控制台' },
    { path: '/config', label: '配置中心', icon: '🧩', shortLabel: '配置' },
    { path: '/account', label: '我的账号', icon: '🗂', shortLabel: '账号' },
    { path: '/proxy', label: '代理中心', icon: '🛰', shortLabel: 'Proxy' },
    { path: '/upgrade', label: '升级 ChatGPT', icon: '💳', shortLabel: '升级' },
  ];
  if (role === 'ADMIN') {
    navs.push({ path: '/admin/keys', label: 'Key 管理 (Admin)', icon: '🔑', shortLabel: 'Key' });
    navs.push({ path: '/admin/default-mail-configs', label: '默认配置池 (Admin)', icon: '🧬', shortLabel: 'MailPool' });
  }

  const handleLogout = async () => {
    try {
      await logout();
    } catch {
      // 忽略异常
    } finally {
      clearAuthToken();
      navigate('/login', { replace: true });
    }
  };

  return (
    <div className="app-shell">
      <aside className={`app-sidebar ${collapsed ? 'app-sidebar--collapsed' : ''}`}>
        <div className="app-sidebar__brand">
          <div className="app-header__logo">M</div>
          {!collapsed && (
            <div>
              <div className="app-header__title">MMDengGPT</div>
              <div className="app-header__subtitle">智能注册平台</div>
            </div>
          )}
        </div>

        <button
          type="button"
          className="sidebar-toggle"
          onClick={() => setCollapsed((prev) => !prev)}
          aria-label={collapsed ? '展开导航' : '收起导航'}
        >
          <span>{collapsed ? '»' : '«'}</span>
          {!collapsed && <span>收起导航</span>}
        </button>

        <nav className="sidebar-nav">
          {navs.map((n) => (
            <Link
              key={n.path}
              to={n.path}
              className={`sidebar-link ${location.pathname.startsWith(n.path) ? 'sidebar-link--active' : ''}`}
              title={n.label}
            >
              <span className="sidebar-link__icon">{n.icon}</span>
              {!collapsed && (
                <span className="sidebar-link__text">
                  <span>{n.label}</span>
                  <small>{n.shortLabel}</small>
                </span>
              )}
            </Link>
          ))}
        </nav>

        <div className="app-sidebar__footer">
          <button className="sidebar-link sidebar-link--logout" onClick={handleLogout} title="退出登录">
            <span className="sidebar-link__icon">⎋</span>
            {!collapsed && (
              <span className="sidebar-link__text">
                <span>退出登录</span>
                <small>安全退出当前会话</small>
              </span>
            )}
          </button>
        </div>
      </aside>

      <div className="app-content">
        <header className="app-header app-header--content">
          <div>
            <div className="app-header__title">MMDengGPT</div>
            <div className="app-header__subtitle">把注册、账号与升级流程收进一个更顺手的工作台</div>
          </div>
        </header>

        <main className="app-main-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
