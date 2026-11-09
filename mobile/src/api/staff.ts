import { apiFetch } from './client';

/** Nhân viên (MANAGER/SECURITY) đang hoạt động để phân công — `GET /identity/staff`. */
export interface StaffMember {
  id: string;
  username: string;
  fullName: string | null;
  roles: string[];
}

export const staffApi = {
  list: () => apiFetch<StaffMember[]>('/identity/staff'),
};

/** Tên hiển thị: họ tên, thiếu thì tên đăng nhập. */
export function staffName(member: StaffMember) {
  return member.fullName?.trim() || member.username;
}
