import { BrowserRouter, Routes, Route, Navigate, Outlet } from 'react-router-dom';
import Layout from './components/Layout';
import AdminDefaultMailPoolPage from './pages/AdminDefaultMailPoolPage';
import AdminKeyPage from './pages/AdminKeyPage';
import ConfigPage from './pages/ConfigPage';
import DashboardPage from './pages/DashboardPage';
import LoginPage from './pages/LoginPage';
import MyAccountPage from './pages/MyAccountPage';
import ProxyCenterPage from './pages/ProxyCenterPage';
import UpgradePage from './pages/UpgradePage';
import { getAuthToken } from './auth';

function RequireAuth() {
  const token = getAuthToken();
  if (!token) {
    return <Navigate to="/login" replace />;
  }
  return <Outlet />;
}

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route element={<RequireAuth />}>
          <Route path="/" element={<Layout />}>
            <Route index element={<Navigate to="/dashboard" replace />} />
            <Route path="config" element={<ConfigPage />} />
            <Route path="admin/keys" element={<AdminKeyPage />} />
            <Route path="admin/default-mail-configs" element={<AdminDefaultMailPoolPage />} />
            <Route path="dashboard" element={<DashboardPage />} />
            <Route path="account" element={<MyAccountPage />} />
            <Route path="proxy" element={<ProxyCenterPage />} />
            <Route path="upgrade" element={<UpgradePage />} />
          </Route>
        </Route>
      </Routes>
    </BrowserRouter>
  );
}

export default App;
