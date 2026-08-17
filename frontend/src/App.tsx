import { Routes, Route, Navigate } from 'react-router-dom';
import { Layout } from './components/Layout';
import { ProfilePage } from './pages/ProfilePage';
import { AccountManagementPage } from './pages/AccountManagementPage';

function App() {
  return (
    <Routes>
      <Route path="/" element={<Layout />}>
        {/* Redirect root to accounts default since profile is moved to dropdown */}
        <Route index element={<Navigate to="/accounts" replace />} />
        
        <Route path="profile" element={<ProfilePage />} />
        <Route path="accounts" element={<AccountManagementPage />} />
      </Route>
    </Routes>
  );
}

export default App;
