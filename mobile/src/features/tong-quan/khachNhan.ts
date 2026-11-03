/** Nhãn khách thăm — chép từ web pages/resident/khachNhan.ts (phần thẻ "Khách hôm nay" cần). */
import type { Visitor } from '../../api/visitors';

export function endOfToday() { const d = new Date(); d.setHours(23, 59, 0, 0); return d; }
export function timeRangeText(v: Pick<Visitor, 'validFrom' | 'validTo'>) { const opts: Intl.DateTimeFormatOptions = { dateStyle: 'short', timeStyle: 'short' }; return `${new Date(v.validFrom).toLocaleString('vi-VN', opts)} – ${new Date(v.validTo).toLocaleString('vi-VN', opts)}`; }
export function isGuestToday(v: Visitor) { const s = new Date(); s.setHours(0, 0, 0, 0); const e = endOfToday(); return (v.status === 'CHO_DUYET' || v.status === 'HIEU_LUC') && new Date(v.validTo) >= s && new Date(v.validFrom) <= e; }
/** HET_HAN không lưu ở DB mà suy ra từ `expired` (spec 2026-10-02 mục 3.1). */
export function guestStatus(v: Visitor): { label: string; tone: 'primary' | 'success' | 'warning' | 'danger' } {
  if (v.status === 'TU_CHOI') return { label: 'Từ chối', tone: 'danger' };
  if (v.status === 'DA_HUY') return { label: 'Đã hủy', tone: 'primary' };
  if (v.expired) return { label: 'Hết hạn', tone: 'primary' };
  if (v.status === 'HIEU_LUC') return { label: 'Đã duyệt', tone: 'success' };
  return { label: v.createdBy === 'BAO_VE' ? 'Chờ bạn xác nhận' : 'Chờ duyệt', tone: 'warning' };
}
