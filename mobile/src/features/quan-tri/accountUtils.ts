import { ApiError } from '../../api/client';

/** Lấy câu giải thích của backend (RFC 7807) để hiện đúng lý do thay vì "có lỗi xảy ra". */
export function doiLoi(err: unknown): string {
  if (err instanceof ApiError) return err.detail;
  return 'Không kết nối được máy chủ.';
}
