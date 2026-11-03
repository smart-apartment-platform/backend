import { useCallback, useEffect, useMemo, useState } from 'react';
import { authApi, type Me } from '../api/auth';
import { setOnSessionLost } from '../api/client';
import { tokens } from '../api/tokens';
import { AuthContext } from './AuthContext';

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [user, setUser] = useState<Me | null>(null);
  const [loading, setLoading] = useState(true);

  // Phiên hết hiệu lực giữa chừng: apiFetch đã xóa token, ở đây chỉ dọn state — guard
  // ở src/app/_layout.tsx tự đẩy về màn hình đăng nhập.
  useEffect(() => {
    setOnSessionLost(() => setUser(null));
  }, []);

  // Khôi phục phiên khi mở lại app: nạp token từ SecureStore rồi hỏi backend còn hiệu lực không.
  useEffect(() => {
    let huy = false;
    (async () => {
      await tokens.load();
      if (!tokens.access()) return;
      try {
        const me = await authApi.me();
        if (!huy) setUser(me);
      } catch {
        if (!huy) { tokens.clear(); setUser(null); }
      }
    })().finally(() => { if (!huy) setLoading(false); });
    return () => { huy = true; };
  }, []);

  const login = useCallback(async (username: string, password: string) => {
    const res = await authApi.login(username, password);
    tokens.save(res.accessToken, res.refreshToken);
    const me = await authApi.me();
    setUser(me);
    return me;
  }, []);

  const logout = useCallback(async () => {
    const refreshToken = tokens.refresh();
    try {
      if (refreshToken) await authApi.logout(refreshToken);
    } catch {
      // Token hỏng/hết hạn thì backend cũng chẳng còn gì để thu hồi — vẫn đăng xuất phía app.
    } finally {
      tokens.clear();
      setUser(null);
    }
  }, []);

  const updateUser = useCallback((me: Me) => setUser(me), []);

  const value = useMemo(
    () => ({ user, loading, login, logout, updateUser }),
    [user, loading, login, logout, updateUser],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
