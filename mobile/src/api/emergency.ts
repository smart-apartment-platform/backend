import { apiFetch } from './client';

export type EmergencyType = 'FIRE' | 'MEDICAL' | 'SECURITY' | 'GAS_LEAK' | 'OTHER';
export type EmergencyStatus = 'NEW' | 'ACKNOWLEDGED' | 'RESOLVED' | 'CANCELLED';

export interface Emergency {
  id: string;
  type: EmergencyType;
  note: string | null;
  apartmentCode: string;
  block: string | null;
  floor: number | null;
  reporterName: string;
  reporterPhone: string | null;
  status: EmergencyStatus;
  createdAt: string;
  acknowledgedAt: string | null;
  resolvedAt: string | null;
  cancelledAt: string | null;
  resolutionNote: string | null;
  responseSeconds: number | null;
  handleSeconds: number | null;
}

export interface EmergencyPage { items: Emergency[]; page: number; size: number; total: number; pages: number }

export const emergencyApi = {
  // Cư dân — căn hộ/vị trí server tự lấy từ hồ sơ, không gửi lên.
  raise: (type: EmergencyType, note: string) =>
    apiFetch<Emergency>('/residence/resident/emergencies', { method: 'POST', body: { type, note: note.trim() || null } }),
  /** 204 khi không có ca nào cần hiện → `undefined`. */
  current: () => apiFetch<Emergency | undefined>('/residence/resident/emergencies/active'),
  cancel: (id: string) => apiFetch<Emergency>(`/residence/resident/emergencies/${id}/cancel`, { method: 'POST' }),

  // Bảo vệ + quản lý (đọc); chỉ bảo vệ gọi được hai lệnh ghi — gateway chặn quản lý.
  active: (signal?: AbortSignal) => apiFetch<Emergency[]>('/residence/emergencies/active', { signal }),
  history: (status: EmergencyStatus | '', page: number) =>
    apiFetch<EmergencyPage>(`/residence/emergencies?page=${page}&size=20${status ? `&status=${status}` : ''}`),
  acknowledge: (id: string) => apiFetch<Emergency>(`/residence/emergencies/${id}/acknowledge`, { method: 'POST' }),
  resolve: (id: string, note: string) =>
    apiFetch<Emergency>(`/residence/emergencies/${id}/resolve`, { method: 'POST', body: { note: note.trim() || null } }),
};
