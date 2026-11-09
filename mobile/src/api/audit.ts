import { apiFetch } from './client';

/** Một bản ghi nhật ký thao tác do gateway ghi (#6). */
export interface AuditEntry {
  /** Có thể vắng nếu backend không trả `_id`. */
  id?: string;
  at: string; // ISO-8601
  userId: string | null;
  username: string | null;
  roles: string[] | null;
  perms: string[] | null;
  method: string;
  path: string;
  status: number;
  durationMs: number;
  ip: string | null;
  userAgent: string | null;
  action: string;
}

export interface AuditPage {
  items: AuditEntry[];
  total: number;
  page: number;
  size: number;
}

export interface AuditFilter {
  from?: string; // ISO
  to?: string;   // ISO
  userId?: string;
  username?: string;
  action?: string;
  status?: 'success' | 'error';
  q?: string;
}

export const auditApi = {
  list: (filter: AuditFilter, page: number, size: number) => {
    const p = new URLSearchParams();
    for (const [k, v] of Object.entries(filter)) if (v) p.set(k, v);
    p.set('page', String(page));
    p.set('size', String(size));
    return apiFetch<AuditPage>(`/audit?${p}`);
  },

  /** Danh sách nhãn hành động để lọc. */
  actions: () => apiFetch<string[]>('/audit/actions'),
};
