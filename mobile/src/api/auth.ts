import { apiFetch, ApiError, BASE } from './client';

/** Khớp với `TokenResponse` của identity-service. */
export interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
}

/**
 * Khớp với `MeResponse` của identity-service.
 *
 * Không có số điện thoại / căn hộ / ảnh đại diện: những thứ đó thuộc về **bản ghi cư dân**
 * bên residence-service, không thuộc tài khoản đăng nhập. identity-service chỉ giữ danh tính.
 */
export interface Me {
  userId: string;
  username: string;
  fullName: string;
  email: string | null;
  roles: string[];
  /** Quyền bổ sung ADMIN cấp (mã trong src/auth/quyen.ts). Backend cũ chưa trả thì coi như rỗng. */
  permissions?: string[];
  /** ADMIN có thể khóa trợ lý AI theo tài khoản; thiếu/undefined coi như bật. */
  aiAgentEnabled?: boolean;
}

/** Người dùng tự sửa hồ sơ của chính mình. Không có vai trò — đổi vai trò là việc của ADMIN. */
export interface UpdateMeInput {
  fullName?: string;
  email?: string;
  currentPassword?: string;
  newPassword?: string;
}

/**
 * Tự đăng ký CHỈ bằng mã mời của chủ hộ. `ngaySinh` (yyyy-MM-dd) phải khớp sổ hộ thì
 * tài khoản mới được gắn vào hồ sơ — việc gắn chạy bất đồng bộ sau vài giây.
 */
export interface RegisterInput {
  username: string;
  password: string;
  fullName: string;
  email?: string;
  inviteCode: string;
  ngaySinh: string;
}

/**
 * Lỗi đăng nhập kèm hai trường mở rộng của ProblemDetail (#7):
 * - `lockedUntil` (423): tài khoản tạm khóa tới thời điểm này (ISO).
 * - `remainingAttempts` (401 do sai mật khẩu): số lần thử còn lại trước khi bị khóa.
 */
export class LoginError extends ApiError {
  readonly lockedUntil?: string;
  readonly remainingAttempts?: number;

  constructor(status: number, detail: string, title?: string, lockedUntil?: string, remainingAttempts?: number) {
    super(status, detail, title);
    this.name = 'LoginError';
    this.lockedUntil = lockedUntil;
    this.remainingAttempts = remainingAttempts;
  }
}

/**
 * POST công khai (không gắn token, không gia hạn phiên). Viết riêng thay vì dùng `apiFetch`
 * vì cần đọc các property mở rộng của ProblemDetail mà `ApiError` không giữ lại.
 */
async function postCongKhai<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    let p: { detail?: string; message?: string; title?: string; lockedUntil?: string; remainingAttempts?: number } = {};
    try { p = await res.json(); } catch { /* thân rỗng hoặc không phải JSON */ }
    throw new LoginError(res.status, p.detail ?? p.message ?? res.statusText, p.title,
      p.lockedUntil ?? undefined, typeof p.remainingAttempts === 'number' ? p.remainingAttempts : undefined);
  }
  if (res.status === 204 || res.status === 202) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const authApi = {
  register: (input: RegisterInput) =>
    apiFetch<{ userId: string; username: string; roles: string[] }>('/identity/auth/register', {
      method: 'POST',
      body: input,
      anonymous: true,
    }),

  /** Lỗi ném ra là `LoginError` (có `lockedUntil` khi 423, `remainingAttempts` khi 401). */
  login: (username: string, password: string) =>
    postCongKhai<TokenResponse>('/identity/auth/login', { username, password }),

  /** Luôn 202 dù tài khoản có tồn tại hay không — không lộ thông tin. */
  forgotPassword: (login: string) =>
    postCongKhai<void>('/identity/auth/forgot-password', { login }),

  /** 204 khi xong; 400 khi liên kết hỏng/hết hạn hoặc mật khẩu không đạt chính sách. */
  resetPassword: (token: string, newPassword: string) =>
    postCongKhai<void>('/identity/auth/reset-password', { token, newPassword }),

  me: () => apiFetch<Me>('/identity/auth/me'),

  updateMe: (input: UpdateMeInput) =>
    apiFetch<Me>('/identity/auth/me', { method: 'PATCH', body: input }),

  /**
   * Xóa refresh token khỏi Redis và đưa `jti` của access token vào blacklist — access
   * token chết ngay lập tức chứ không đợi hết 15 phút.
   */
  logout: (refreshToken: string) =>
    apiFetch<void>('/identity/auth/logout', {
      method: 'POST',
      body: { refreshToken },
    }),
};
