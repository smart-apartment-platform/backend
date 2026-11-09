// Chép từ web: frontend/src/pages/resident/hoGiaDinhNhan.ts
import type { ThanhVienHo } from '../../api/hoGiaDinh';

export const NHAN_QUAN_HE: Record<string, string> = {
  SPOUSE: 'Vợ/chồng', CHILD: 'Con', PARENT: 'Bố/mẹ', SIBLING: 'Anh/chị/em', GRANDPARENT: 'Ông/bà',
  GRANDCHILD: 'Cháu', RELATIVE: 'Họ hàng', TENANT: 'Người thuê', OTHER: 'Khác',
};

export function loi(err: unknown, macDinh: string) { return err instanceof Error ? err.message : macDinh; }
export function ngay(v: string) { return new Date(`${v}T00:00:00`).toLocaleDateString('vi-VN'); }
export function quanHe(m: ThanhVienHo) { return m.isHead ? 'Chủ hộ' : NHAN_QUAN_HE[m.relation ?? ''] ?? m.relation ?? '—'; }

/**
 * Mobile không có `<input type="date">`: nhận "yyyy-MM-dd" hoặc "dd/MM/yyyy", trả về yyyy-MM-dd
 * nếu là ngày có thật và không ở tương lai (như `max` của web); sai thì trả null.
 */
export function docNgaySinh(raw: string): string | null {
  const v = raw.trim();
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(v) ?? /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(v);
  if (!m) return null;
  const [y, mo, d] = v.includes('/') ? [m[3], m[2], m[1]] : [m[1], m[2], m[3]];
  const iso = `${y}-${mo}-${d}`;
  const dt = new Date(`${iso}T00:00:00`);
  if (Number.isNaN(dt.getTime()) || dt.getFullYear() !== +y || dt.getMonth() + 1 !== +mo || dt.getDate() !== +d) return null;
  return dt.getTime() > Date.now() ? null : iso;
}
