import { ApiError } from '../../api/client';

/** Lấy câu giải thích của backend (RFC 7807) thay vì "có lỗi xảy ra". */
export function doiLoi(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Không kết nối được máy chủ.';
  // Lỗi ràng buộc dữ liệu trả kèm chi tiết từng trường — hiện ra để người dùng biết sửa ở đâu.
  const theoTruong = (err as ApiError & { errors?: Record<string, string> }).errors;
  if (theoTruong) return Object.entries(theoTruong).map(([k, v]) => `${k}: ${v}`).join(' · ');
  return err.detail;
}
