import type { CameraView } from 'expo-camera';

/**
 * Chọn cỡ ảnh chụp lớn nhất có cạnh dài ≤ `canhToiDa` trong các cỡ máy hỗ trợ (dạng "1280x720").
 * Ảnh gốc của điện thoại 12MP quá nặng để gửi 2 lần/giây, mà không có canvas để thu nhỏ như web.
 * Không cỡ nào khớp thì để undefined — máy dùng cỡ mặc định.
 */
export async function chonCoAnh(cam: CameraView | null, canhToiDa: number): Promise<string | undefined> {
  if (!cam) return undefined;
  try {
    const cac = await cam.getAvailablePictureSizesAsync();
    let tot: { ten: string; dai: number } | undefined;
    for (const ten of cac) {
      const m = /^(\d+)x(\d+)$/.exec(ten);
      if (!m) continue;
      const dai = Math.max(Number(m[1]), Number(m[2]));
      if (dai <= canhToiDa && (!tot || dai > tot.dai)) tot = { ten, dai };
    }
    return tot?.ten;
  } catch {
    return undefined;
  }
}
