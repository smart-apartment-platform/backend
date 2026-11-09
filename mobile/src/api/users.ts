import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

/** Nguyên văn `UserResponse` của identity-service. */
interface UserResponse {
  id: string;
  username: string;
  fullName: string;
  email: string | null;
  roles: string[];
  enabled: boolean;
  createdAt: string; // ISO-8601
  /** Quyền bổ sung còn hiệu lực với vai trò hiện tại (backend cũ chưa có trường này). */
  permissions?: string[];
  /** Tạm khóa do đăng nhập sai nhiều lần tới thời điểm này (ISO); null nếu không khóa. */
  lockedUntil?: string | null;
  /** Trợ lý AI có mở cho tài khoản này không (backend cũ chưa có trường: coi như mở). */
  aiAgentEnabled?: boolean;
  /** Ghi đè hạn mức AI theo ngày của tài khoản; null = theo vai trò. */
  aiDailyMessageLimit?: number | null;
  aiDailyTokenLimit?: number | null;
}

export type Role = 'ADMIN' | 'MANAGER' | 'RESIDENT' | 'SECURITY';

/**
 * Dạng tài khoản mà màn hình quản trị dùng.
 *
 * Backend cho phép một người mang NHIỀU vai trò (bảng `user_role` khóa chính là cặp
 * user_id + role_code), còn màn hình này chỉ có một ô chọn duy nhất. Nên tầng này quy
 * ước: đọc thì lấy vai trò đầu tiên, ghi thì gửi lên đúng một phần tử — tức "đặt lại
 * toàn bộ vai trò thành X". Muốn gán nhiều vai trò thì phải đổi giao diện trước.
 */
export interface Account {
  id: string;
  username: string;
  fullName: string;
  email: string;
  role: Role;
  status: 'ACTIVE' | 'LOCKED';
  createdAt: string; // YYYY-MM-DD
  /** Quyền bổ sung ADMIN cấp thêm (mã trong DANH_MUC_QUYEN). */
  permissions?: string[];
  /** Tạm khóa đăng nhập đến (ISO) — chỉ có khi khóa còn hiệu lực. */
  lockedUntil?: string | null;
  /** false = ADMIN đã khóa trợ lý AI của tài khoản này. */
  aiAgentEnabled?: boolean;
  aiDailyMessageLimit?: number | null;
  aiDailyTokenLimit?: number | null;
}

function toAccount(u: UserResponse): Account {
  return {
    id: u.id,
    username: u.username,
    fullName: u.fullName,
    email: u.email ?? '',
    role: (u.roles[0] ?? 'RESIDENT') as Role,
    status: u.enabled ? 'ACTIVE' : 'LOCKED',
    createdAt: u.createdAt.slice(0, 10),
    permissions: u.permissions ?? [],
    // Bỏ khóa đã hết hạn: backend có thể chưa dọn cột khi chưa ai đăng nhập lại.
    lockedUntil: u.lockedUntil && new Date(u.lockedUntil) > new Date() ? u.lockedUntil : null,
    aiAgentEnabled: u.aiAgentEnabled ?? true,
    aiDailyMessageLimit: u.aiDailyMessageLimit ?? null,
    aiDailyTokenLimit: u.aiDailyTokenLimit ?? null,
  };
}

export interface CreateAccountInput {
  username: string;
  password: string;
  fullName: string;
  email: string;
  role: Role;
  idCard?: string;
  apartmentCode?: string;
  block?: string;
  gender?: string;
}

export interface UpdateAccountInput {
  fullName?: string;
  email?: string;
  role?: Role;
  status?: 'ACTIVE' | 'LOCKED';
}

export interface AiQuotaInput {
  aiDailyMessageLimit: number | null;
  aiDailyTokenLimit: number | null;
}

export const usersApi = {
  list: async (): Promise<Account[]> =>
    tatCaTrang<UserResponse>((page, size) =>
      apiFetch<Trang<UserResponse>>(`/identity/users?page=${page}&size=${size}`),
    ).then(ds => ds.map(toAccount)),

  create: async (input: CreateAccountInput): Promise<Account> =>
    toAccount(
      await apiFetch<UserResponse>('/identity/users', {
        method: 'POST',
        body: {
          username: input.username,
          password: input.password,
          fullName: input.fullName,
          // Backend đánh @Email nên chuỗi rỗng sẽ trượt validate — bỏ hẳn trường đi.
          email: input.email.trim() || undefined,
          roles: [input.role],
          ...(input.idCard && { idCard: input.idCard }),
          ...(input.apartmentCode && { apartmentCode: input.apartmentCode }),
          ...(input.block && { block: input.block }),
          ...(input.gender && { gender: input.gender }),
        },
      }),
    ),

  update: async (id: string, input: UpdateAccountInput): Promise<Account> =>
    toAccount(
      await apiFetch<UserResponse>(`/identity/users/${id}`, {
        method: 'PATCH',
        body: {
          ...(input.fullName !== undefined && { fullName: input.fullName }),
          ...(input.email !== undefined && { email: input.email }),
          ...(input.role !== undefined && { roles: [input.role] }),
          ...(input.status !== undefined && { enabled: input.status === 'ACTIVE' }),
        },
      }),
    ),

  lockAi: (id: string): Promise<void> =>
    apiFetch<void>(`/identity/users/${id}/ai/lock`, { method: 'POST' }),

  unlockAi: (id: string): Promise<void> =>
    apiFetch<void>(`/identity/users/${id}/ai/unlock`, { method: 'POST' }),

  setAiQuota: async (id: string, q: AiQuotaInput): Promise<Account> =>
    toAccount(await apiFetch<UserResponse>(`/identity/users/${id}/ai/quota`, { method: 'PUT', body: q })),

  remove: (id: string): Promise<void> =>
    apiFetch<void>(`/identity/users/${id}`, { method: 'DELETE' }),
};
