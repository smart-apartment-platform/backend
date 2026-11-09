/* Hàm định dạng dùng chung cho trang Hợp đồng thuê và các hộp thoại của nó (chép từ web). */
import { ApiError } from '../../api/client';

/** Ngày hôm nay theo giờ máy (không dùng toISOString vì lệch ngày trước 7h sáng ở VN). */
export function homNay(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function ngayVN(iso: string | null | undefined): string {
  if (!iso) return '—';
  const [y, m, d] = iso.slice(0, 10).split('-');
  return `${d}/${m}/${y}`;
}

export function vnd(v: number): string {
  return `${new Intl.NumberFormat('vi-VN').format(v)} đ`;
}

/** Ô ngày trên mobile là ô chữ YYYY-MM-DD (thay `<input type="date">`): kiểm định dạng và ngày có thật. */
export function ngayHopLe(s: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const t = new Date(y, m - 1, d);
  return t.getFullYear() === y && t.getMonth() === m - 1 && t.getDate() === d;
}

/** Lấy câu giải thích của backend (RFC 7807) thay vì "có lỗi xảy ra" — bản sao `residentErrors.doiLoi` web. */
export function doiLoi(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Không kết nối được máy chủ.';
  // Lỗi ràng buộc dữ liệu trả kèm chi tiết từng trường — hiện ra để người dùng biết sửa ở đâu.
  const theoTruong = (err as ApiError & { errors?: Record<string, string> }).errors;
  if (theoTruong) return Object.entries(theoTruong).map(([k, v]) => `${k}: ${v}`).join(' · ');
  return err.detail;
}
