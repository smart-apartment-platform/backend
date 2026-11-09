import { createContext } from 'react';
import type { Me } from '../api/auth';

export interface AuthState {
  user: Me | null;
  /** true trong lúc khôi phục phiên từ token đã lưu — chưa biết đăng nhập hay chưa. */
  loading: boolean;
  /** Trả về hồ sơ vừa đăng nhập để nơi gọi điều hướng theo vai trò ngay, khỏi đợi state. */
  login: (username: string, password: string) => Promise<Me>;
  logout: () => Promise<void>;
  /** Cập nhật hồ sơ đang giữ trong context sau khi người dùng tự sửa ở /profile. */
  updateUser: (me: Me) => void;
}

export const AuthContext = createContext<AuthState | null>(null);
