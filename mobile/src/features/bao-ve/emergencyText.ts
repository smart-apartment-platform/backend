/** Nhãn khẩn cấp — chép từ web components/emergency/emergencyText.ts; icon đổi sang Ionicons. */
import type { Emergency, EmergencyStatus, EmergencyType } from '../../api/emergency';
import type { IconName } from '../../ui';

const LABEL: Record<EmergencyType, string> = {
  FIRE: 'Cháy', MEDICAL: 'Y tế', SECURITY: 'An ninh', GAS_LEAK: 'Rò rỉ gas', OTHER: 'Khác',
};
export function typeLabel(type: EmergencyType) { return LABEL[type]; }

export const TYPE_ICON: Record<EmergencyType, IconName> = {
  FIRE: 'flame', MEDICAL: 'medkit', SECURITY: 'shield', GAS_LEAK: 'cloud', OTHER: 'warning',
};

/** Cháy và rò gas lan nhanh, ảnh hưởng cả tầng — tô đậm nhất trên banner. */
export function isSevere(type: EmergencyType) { return type === 'FIRE' || type === 'GAS_LEAK'; }

const STATUS: Record<EmergencyStatus, string> = {
  NEW: 'Chờ tiếp nhận', ACKNOWLEDGED: 'Đang xử lý', RESOLVED: 'Đã xử lý', CANCELLED: 'Đã hủy',
};
export function statusLabel(status: EmergencyStatus) { return STATUS[status]; }

export function locationText(e: Pick<Emergency, 'apartmentCode' | 'block' | 'floor'>) {
  return [e.apartmentCode, e.block && `Block ${e.block}`, e.floor != null && `Tầng ${e.floor}`].filter(Boolean).join(' · ');
}

/** 83 → "1:23"; 3725 → "1 giờ 2 phút". */
export function durationText(seconds: number | null) {
  if (seconds == null) return '—';
  if (seconds >= 3600) return `${Math.floor(seconds / 3600)} giờ ${Math.floor((seconds % 3600) / 60)} phút`;
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}
