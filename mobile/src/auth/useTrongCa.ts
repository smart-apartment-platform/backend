import { useEffect, useState } from 'react';
import { useAuth } from './useAuth';
import { patrolGuardApi } from '../api/patrol';

const CHU_KY_MS = 60_000;

/**
 * Ban quản lý (MANAGER không kèm SECURITY/ADMIN) chỉ XEM cảnh báo, sự cố, lịch sử ra vào:
 * gateway mở GET các API này cho MANAGER, mọi lệnh ghi vẫn chỉ dành cho bảo vệ.
 */
export function laBanQuanLyChiXem(roles: string[]): boolean {
  return roles.includes('MANAGER') && !roles.includes('SECURITY') && !roles.includes('ADMIN');
}

/**
 * Cờ chỉ xem cho nhóm màn hình bảo vệ.
 * - Ban quản lý: `chiXem` luôn true với các màn hình chưa theo quyền chi tiết. Màn hình nào có
 *   quyền tương ứng (INCIDENT_HANDLE, DOOR_CONTROL…) thì tự quyết bằng `useQuyen().co(...)`
 *   kết hợp `ngoaiCa`, không dùng `chiXem`.
 * - Bảo vệ ngoài ca chỉ xem (spec Q5) — `ngoaiCa`. Chỉ người CHỈ có SECURITY mới bị khóa (quản lý
 *   được cấp quyền thì không theo ca); lỗi khi hỏi thì không khóa giao diện — gateway vẫn chặn
 *   thật, đây chỉ để nút hiện đúng trạng thái.
 */
export function useTrongCa(): { chiXem: boolean; banQuanLy: boolean; ngoaiCa: boolean } {
  const { user } = useAuth();
  const roles = user?.roles ?? [];
  const banQuanLy = laBanQuanLyChiXem(roles);
  const apDung = roles.includes('SECURITY') && !roles.includes('ADMIN') && !roles.includes('MANAGER');
  const [ngoaiCa, setNgoaiCa] = useState(false);

  useEffect(() => {
    if (!apDung) { setNgoaiCa(false); return; }
    let huy = false;
    const tai = async () => {
      try {
        const k = await patrolGuardApi.trongCa();
        if (!huy) setNgoaiCa(k.batBuoc && !k.dangTrongCa);
      } catch {
        if (!huy) setNgoaiCa(false);
      }
    };
    void tai();
    const id = setInterval(() => void tai(), CHU_KY_MS);
    return () => { huy = true; clearInterval(id); };
  }, [apDung]);

  return { chiXem: banQuanLy || ngoaiCa, banQuanLy, ngoaiCa };
}
