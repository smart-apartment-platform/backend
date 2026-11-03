import { apiFetch } from './client';

export type DoorStatus = 'CHO_DUYET' | 'HOAT_DONG' | 'VO_HIEU';

/** Nguyên văn `AccessDto.DoorResponse`. `cameras` là TÊN các camera quét mặt của cổng gắn cửa này, không phải id. */
export interface Door {
  id: string;
  deviceId: string;
  ten: string | null;
  trangThai: DoorStatus;
  trucTuyen: boolean;
  /** null = thiết bị chưa báo trạng thái khóa. */
  dangKhoa: boolean | null;
  /** null = cửa không gắn cảm biến cánh (MC-38). */
  cuaDangMo: boolean | null;
  firmware: string | null;
  ip: string | null;
  lanCuoiThay: string | null;
  cameras: string[];
}

export const doorsApi = {
  list: () => apiFetch<Door[]>('/access/security/doors'),
  /** Đặt tên + duyệt (HOAT_DONG) hoặc vô hiệu (VO_HIEU). */
  update: (id: string, ten: string | null, trangThai: DoorStatus) =>
    apiFetch<Door>(`/access/security/doors/${id}`, { method: 'PATCH', body: { ten, trangThai } }),
  /**
   * Gửi lệnh mở. Response chỉ nghĩa là lệnh đã gửi — trạng thái thật đến qua WS `door.state`.
   * 409 khi cửa offline hoặc đã vô hiệu (detail là câu tiếng Việt của backend).
   */
  open: (id: string, lyDo?: string) =>
    apiFetch<Door>(`/access/security/doors/${id}/open`, { method: 'POST', body: { lyDo: lyDo || null } }),
};
