/** Nhãn khẩn cấp — chép phần cư dân cần từ web components/emergency/emergencyText.ts; icon đổi sang Ionicons. */
import type { EmergencyType } from '../../api/emergency';
import type { IconName } from '../../ui';

export const EMERGENCY_TYPES: EmergencyType[] = ['FIRE', 'MEDICAL', 'SECURITY', 'GAS_LEAK', 'OTHER'];

const LABEL: Record<EmergencyType, string> = {
  FIRE: 'Cháy', MEDICAL: 'Y tế', SECURITY: 'An ninh', GAS_LEAK: 'Rò rỉ gas', OTHER: 'Khác',
};
export function typeLabel(type: EmergencyType) { return LABEL[type]; }

export const TYPE_ICON: Record<EmergencyType, IconName> = {
  FIRE: 'flame', MEDICAL: 'medkit', SECURITY: 'shield', GAS_LEAK: 'cloud', OTHER: 'warning',
};

export function clockText(iso: string | null) {
  return iso ? new Date(iso).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }) : '—';
}
