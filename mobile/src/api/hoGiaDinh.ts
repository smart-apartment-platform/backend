import { apiFetch } from './client';

export interface ThanhVienHo {
  memberId: string;
  /** Null với thành viên chỉ là dòng tên nhập từ chức năng quản lý hộ cũ. */
  residentId: string | null;
  fullName: string;
  relation: string | null;
  dob: string;
  isHead: boolean;
  laToi: boolean;
  coTaiKhoan: boolean;
  soAnhKhuonMat: number;
}

export interface HoGiaDinhView { apartmentCode: string; laChuHo: boolean; members: ThanhVienHo[] }

export interface ThemThanhVienInput {
  fullName: string;
  relation: string;
  dob: string;
  gender: 'MALE' | 'FEMALE';
  idCard?: string;
  phone?: string;
}

export interface MaMoi { code: string; expiresAt: string }

export const hoGiaDinhApi = {
  xem: () => apiFetch<HoGiaDinhView>('/residence/resident/household'),
  them: (input: ThemThanhVienInput) => apiFetch<ThanhVienHo>('/residence/resident/household/members', { method: 'POST', body: input }),
  moi: (memberId: string) => apiFetch<MaMoi>(`/residence/resident/household/members/${memberId}/invite`, { method: 'POST' }),
  xoa: (memberId: string) => apiFetch<void>(`/residence/resident/household/members/${memberId}`, { method: 'DELETE' }),
};
