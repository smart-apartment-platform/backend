import { apiFetch } from './client';

export type ChangeRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

/** Các trường hồ sơ cư dân được phép đề nghị đổi (khóa trong `changes`). */
export type ChangeField = 'fullName' | 'dateOfBirth' | 'gender' | 'phone' | 'email' | 'address' | 'hometown' | 'nationality';

export const CHANGE_FIELD_LABELS: Record<ChangeField, string> = {
  fullName: 'Họ và tên',
  dateOfBirth: 'Ngày sinh',
  gender: 'Giới tính',
  phone: 'Số điện thoại',
  email: 'Email',
  address: 'Địa chỉ thường trú',
  hometown: 'Quê quán',
  nationality: 'Quốc tịch',
};

export const CHANGE_STATUS_LABELS: Record<ChangeRequestStatus, string> = {
  PENDING: 'Chờ duyệt',
  APPROVED: 'Đã duyệt',
  REJECTED: 'Từ chối',
};

/** Nhãn trường; khóa lạ (nếu backend thêm) thì hiện nguyên khóa. */
export function changeFieldLabel(key: string): string {
  return CHANGE_FIELD_LABELS[key as ChangeField] ?? key;
}

/** Hiển thị giá trị theo trường: ngày → dd/MM/yyyy, giới tính → Nam/Nữ, rỗng → "—". */
export function formatChangeValue(key: string, value: string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—';
  if (key === 'gender') return value === 'MALE' ? 'Nam' : value === 'FEMALE' ? 'Nữ' : value;
  if (key === 'dateOfBirth' && /^\d{4}-\d{2}-\d{2}$/.test(value)) {
    const [y, m, d] = value.split('-');
    return `${d}/${m}/${y}`;
  }
  return value;
}

/** Nguyên văn `ChangeRequest` của residence-service. */
export interface ChangeRequest {
  id: string;
  residentId: string;
  residentName: string;
  apartmentCode: string | null;
  changes: Record<string, string | null>;
  oldValues: Record<string, string | null>;
  reason: string | null;
  status: ChangeRequestStatus;
  reviewNote: string | null;
  createdAt: string;
  reviewedAt: string | null;
}

export const changeRequestsApi = {
  /** Cư dân: đề nghị của mình, mới nhất trước. */
  mine: (): Promise<ChangeRequest[]> =>
    apiFetch<ChangeRequest[]>('/residence/resident/change-requests'),
  create: (changes: Partial<Record<ChangeField, string>>, reason: string): Promise<ChangeRequest> =>
    apiFetch<ChangeRequest>('/residence/resident/change-requests', { method: 'POST', body: { changes, reason } }),
  cancel: (id: string): Promise<void> =>
    apiFetch<void>(`/residence/resident/change-requests/${id}`, { method: 'DELETE' }),

  /** Ban quản lý. Bỏ trống status = tất cả. */
  list: (status?: ChangeRequestStatus): Promise<ChangeRequest[]> =>
    apiFetch<ChangeRequest[]>(`/residence/resident/admin/change-requests${status ? `?status=${status}` : ''}`),
  approve: (id: string, note?: string): Promise<ChangeRequest> =>
    apiFetch<ChangeRequest>(`/residence/resident/admin/change-requests/${id}/approve`, { method: 'POST', body: note ? { note } : {} }),
  reject: (id: string, note: string): Promise<ChangeRequest> =>
    apiFetch<ChangeRequest>(`/residence/resident/admin/change-requests/${id}/reject`, { method: 'POST', body: { note } }),
};
