import { ApiError } from '../../api/client';

/** Lỗi backend (RFC 7807) → câu hiển thị. */
export function errorText(error: unknown) {
  if (error instanceof ApiError) return error.detail;
  if (error instanceof Error) return error.message;
  return 'Không kết nối được máy chủ.';
}

/** Lấy câu giải thích của backend (RFC 7807) thay vì "có lỗi xảy ra" — chép `residentErrors.doiLoi` của web. */
export function doiLoi(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Không kết nối được máy chủ.';
  // Lỗi ràng buộc dữ liệu trả kèm chi tiết từng trường — hiện ra để người dùng biết sửa ở đâu.
  const theoTruong = (err as ApiError & { errors?: Record<string, string> }).errors;
  if (theoTruong) return Object.entries(theoTruong).map(([k, v]) => `${k}: ${v}`).join(' · ');
  return err.detail;
}

/**
 * Ô ngày giờ trên mobile là ô chữ "YYYY-MM-DD HH:mm" (không có thư viện chọn ngày) — thay
 * `<input type="datetime-local">` của web.
 */
function pad2(n: number) { return String(n).padStart(2, '0'); }

/** ISO → "YYYY-MM-DD HH:mm" theo giờ máy; null → rỗng. */
export function isoToLocal(iso: string | null) {
  if (!iso) return '';
  const d = new Date(iso);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}`;
}

/** "YYYY-MM-DD HH:mm" → Date (giờ máy); sai định dạng hoặc ngày không có thật thì null. */
export function parseLocalInput(value: string): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})$/.exec(value.trim());
  if (!m) return null;
  const [y, mo, d, h, mi] = m.slice(1).map(Number);
  const date = new Date(y, mo - 1, d, h, mi);
  return date.getFullYear() === y && date.getMonth() === mo - 1 && date.getDate() === d && date.getHours() === h && date.getMinutes() === mi ? date : null;
}

/** Chuỗi "HH:mm" hợp lệ (00:00–23:59). */
export function isTimeText(value: string) { return /^([01]\d|2[0-3]):[0-5]\d$/.test(value); }
