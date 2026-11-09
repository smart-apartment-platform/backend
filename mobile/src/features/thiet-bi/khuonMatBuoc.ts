import {
  NGUONG_YAW_GIUA_MIN,
  NGUONG_YAW_GIUA_MAX,
  NGUONG_YAW_TRAI,
  NGUONG_YAW_PHAI,
  type GocMat,
} from '../../api/faces';
import type { TepChon } from '../../api/files';
import type { IconName } from '../../ui';

/* Hằng số, kiểu và hàm thuần của luồng đăng ký khuôn mặt — tách khỏi DangKyKhuonMat.tsx cho file chính dễ đọc. */

/** Ba góc luồng hướng dẫn bắt buộc phải có — KHÁC `GocMat` vì `CHUA_DU` không bao giờ được nhận. */
export type GocCanChup = 'GIUA' | 'TRAI' | 'PHAI';

export interface Buoc {
  goc: GocCanChup;
  nhan: string;
  huongDan: string;
  icon: IconName;
}

/** Thứ tự chụp: nhìn thẳng trước cho dễ, rồi mới quay trái/phải. */
export const CAC_BUOC: Buoc[] = [
  { goc: 'GIUA', nhan: 'Nhìn thẳng', huongDan: 'Nhìn thẳng vào camera, giữ khuôn mặt ở giữa khung hình.', icon: 'person-outline' },
  { goc: 'TRAI', nhan: 'Quay sang TRÁI', huongDan: 'Giữ nguyên người, quay đầu sang bên TRÁI của bạn.', icon: 'arrow-back' },
  { goc: 'PHAI', nhan: 'Quay sang PHẢI', huongDan: 'Giữ nguyên người, quay đầu sang bên PHẢI của bạn.', icon: 'arrow-forward' },
];

/** Một tấm ảnh vừa chụp, còn nằm trong máy — chưa gửi lên máy chủ. */
export interface AnhChup {
  id: number;
  /** Bước nào sinh ra tấm này. Mỗi góc giữ đúng một ảnh, chụp lại là thay tấm cũ. */
  goc: GocCanChup;
  /** File ảnh tạm của expo-camera — vừa làm thumbnail vừa gửi multipart. */
  tep: TepChon;
  /** Số yaw thô lúc ảnh được nhận — giữ lại để còn hiệu chỉnh ngưỡng góc. */
  yaw: number | null;
}

/** Kết quả soi thử tấm ảnh vừa chụp cho bước đang làm. */
export interface PhanHoiChup {
  goc: GocCanChup;
  dat: boolean;
  thongBao: string;
  yaw: number | null;
  angle: GocMat | null;
  brightness: number | null;
  quality: number | null;
}

/**
 * "0.552 → cần ≥ 0.60 (lệch +0.062 so với chính diện của bạn)".
 *
 * Mốc lấy từ hằng số ngưỡng — phải khớp ai-service. Độ lệch so với chính diện chỉ hiện ở
 * hai bước quay đầu và CHỈ để xem: đạt hay không vẫn theo `angle` backend trả về.
 */
export function moTaKhoangCachYaw(goc: GocCanChup, yaw: number, yawChinhDien: number | null | undefined): string {
  const moc =
    goc === 'TRAI' ? `cần ≥ ${NGUONG_YAW_TRAI.toFixed(2)}`
    : goc === 'PHAI' ? `cần ≤ ${NGUONG_YAW_PHAI.toFixed(2)}`
    : `cần ${NGUONG_YAW_GIUA_MIN.toFixed(2)}–${NGUONG_YAW_GIUA_MAX.toFixed(2)}`;
  let dong = `${yaw.toFixed(3)} → ${moc}`;
  // Bước GIUA có thể đã đạt mà vẫn không có yaw (ảnh hỏng) — khi đó bỏ hẳn phần độ lệch.
  if (goc !== 'GIUA' && laSo(yawChinhDien)) {
    const lech = yaw - yawChinhDien;
    dong += ` (lệch ${lech >= 0 ? '+' : ''}${lech.toFixed(3)} so với chính diện của bạn)`;
  }
  return dong;
}

/**
 * Backend trả `null` cho CẢ BỐN số đo (`yaw`/`angle`/`brightness`/`quality`) khi không thấy
 * mặt HOẶC khi ảnh hỏng không đọc được. Lọc qua đây trước khi tính hay in, để không bao giờ
 * nổ `undefined.toFixed` và không bao giờ hiện "NaN".
 */
export function laSo(v: number | null | undefined): v is number {
  return typeof v === 'number' && Number.isFinite(v);
}

/** Số đo thô của ai-service, in nguyên để còn hiệu chỉnh ngưỡng; "—" khi không đo được. */
export function soTho(v: number | null | undefined): string {
  return laSo(v) ? v.toFixed(3) : '—';
}

/**
 * Câu nhắc khi ảnh dùng được nhưng góc chưa khớp bước đang hướng dẫn.
 *
 * `angle` KHÔNG ảnh hưởng `ok` của máy chủ — quyết định nhận hay không là ở giao diện,
 * nên lời nhắc cũng viết ở đây.
 */
export function goiYGoc(canGoc: GocCanChup, nhanDuoc: GocMat | null): string {
  if (canGoc === 'GIUA') {
    if (nhanDuoc === 'CHUA_DU') return 'Bạn đang quay đầu nhẹ — hãy nhìn thẳng vào camera rồi chụp lại.';
    if (nhanDuoc === 'TRAI') return 'Bạn đang quay sang trái — hãy nhìn thẳng vào camera rồi chụp lại.';
    if (nhanDuoc === 'PHAI') return 'Bạn đang quay sang phải — hãy nhìn thẳng vào camera rồi chụp lại.';
    return 'Chưa đọc được góc mặt. Hãy nhìn thẳng vào camera rồi chụp lại.';
  }
  const ben = canGoc === 'TRAI' ? 'trái' : 'phải';
  const nguoc = canGoc === 'TRAI' ? 'phải' : 'trái';
  if (nhanDuoc === 'CHUA_DU') return `Quay thêm sang ${ben} một chút rồi chụp lại.`;
  if (nhanDuoc === 'GIUA') return `Bạn vẫn đang nhìn thẳng — hãy quay đầu sang ${ben}.`;
  if (nhanDuoc === 'TRAI' || nhanDuoc === 'PHAI') return `Bạn đang quay sang ${nguoc} — cần quay sang ${ben}.`;
  return `Chưa đọc được góc mặt. Hãy quay đầu sang ${ben} rồi chụp lại.`;
}
