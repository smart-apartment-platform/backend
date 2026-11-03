import type { CccdOcrResult } from '../../api/residents';

/** Hàm phụ của tab "Xác thực CCCD" trong ProfilePage (tách khỏi file component cho gọn). */

export function formatDate(d: string | null | undefined): string | null {
  if (!d) return null;
  try {
    return new Date(d).toLocaleDateString('vi-VN');
  } catch {
    return d;
  }
}

/**
 * Sửa các lỗi trình bày thường gặp khi OCR trả về nhiều box chữ.
 * Không sửa chính tả/tên địa danh vì không có đủ dữ liệu để tự suy đoán.
 */
function chuanHoaVanBanOcr(value: string | null | undefined): string | null {
  if (!value) return null;
  const cleaned = value
    .replace(/ /g, ' ')
    .replace(/\s+/g, ' ')
    .replace(/\s*,\s*/g, ', ')
    .replace(/\.(?=[A-Za-zÀ-ỹ])/g, '. ')
    .replace(/([a-zà-ỹ])(\d)/g, '$1 $2')
    .trim();
  return cleaned || null;
}

export function chuanHoaKetQuaOcr(result: CccdOcrResult): CccdOcrResult {
  return {
    ...result,
    hometown: chuanHoaVanBanOcr(result.hometown),
    address: chuanHoaVanBanOcr(result.address),
  };
}

export function mapGioiTinh(g: string | null | undefined): string | null {
  if (!g) return null;
  if (g === 'MALE') return 'Nam';
  if (g === 'FEMALE') return 'Nữ';
  return g;
}
