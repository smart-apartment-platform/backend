import type { Invoice } from '../../api/invoices';
import { ApiError } from '../../api/client';
import type { IconName, Tone } from '../../ui';

/* Phần dùng chung giữa màn Thu phí và các hộp thoại/khối con của nó (chép từ web billingShared.ts). */

/**
 * NĂM trạng thái, đúng bằng những gì backend lưu: UNPAID, PROCESSING, PAID, OVERDUE, CANCELLED.
 * Thiếu PROCESSING thì một hóa đơn đang thanh toán dở hiện thành "Chưa thanh toán" — và màn
 * hình mời ghi nhận tiền mặt / trả MoMo lên trên nó (cái sau nay là 409).
 */
export const STATUS_CFG = {
  PAID: { label: 'Đã thanh toán', tone: 'success', icon: 'checkmark-circle-outline' },
  UNPAID: { label: 'Chưa thanh toán', tone: 'warning', icon: 'time-outline' },
  PROCESSING: { label: 'Đang xử lý', tone: 'primary', icon: 'sync-outline' },
  OVERDUE: { label: 'Quá hạn', tone: 'danger', icon: 'close-circle-outline' },
  CANCELLED: { label: 'Đã hủy', tone: 'neutral', icon: 'ban-outline' },
} as const satisfies Record<string, { label: string; tone: Tone; icon: IconName }>;

export type DisplayStatus = keyof typeof STATUS_CFG;

/** Hóa đơn còn nợ: PROCESSING và OVERDUE cũng là tiền chưa về. */
export const CON_NO: DisplayStatus[] = ['UNPAID', 'PROCESSING', 'OVERDUE'];

const todayISO = () => new Date().toISOString().slice(0, 10);

/** Suy ra "Quá hạn" cho hóa đơn còn UNPAID mà đã quá hạn — `QuaHanJob` chạy theo lịch nên có độ trễ. */
export function displayStatus(inv: Invoice): DisplayStatus {
  if (inv.status === 'UNPAID' && inv.dueDate < todayISO()) return 'OVERDUE';
  return (inv.status in STATUS_CFG ? inv.status : 'UNPAID') as DisplayStatus;
}

/** "2026-08" -> "08/2026". */
export function formatPeriod(period: string): string {
  const [y, m] = period.split('-');
  return `${m}/${y}`;
}

/** "08/2026" -> "2026-08" — ngược lại với `formatPeriod`, dùng khi gửi lên backend. */
export function monthToPeriod(mmYyyy: string): string {
  const [m, y] = mmYyyy.split('/');
  return `${y}-${m}`;
}

/** Tháng hiện tại dạng "08/2026". */
export const currentMonth = () => {
  const d = new Date();
  return `${String(d.getMonth() + 1).padStart(2, '0')}/${d.getFullYear()}`;
};

/** Lấy câu giải thích của backend (RFC 7807), kèm chi tiết từng trường nếu có. */
export function doiLoi(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Không kết nối được máy chủ.';
  const theoTruong = (err as ApiError & { errors?: Record<string, string> }).errors;
  if (theoTruong) return Object.entries(theoTruong).map(([k, v]) => `${k}: ${v}`).join(' · ');
  return err.detail;
}
