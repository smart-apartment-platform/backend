import { useCallback, useState, type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import type { AccessEvent, SecurityIncident } from '../../api/access';
import { ApiError } from '../../api/client';
import { useTrongCa } from '../../auth/useTrongCa';
import { useQuyen } from '../../auth/useQuyen';
import type { MaQuyen } from '../../auth/quyen';
import { Alert, colors, radius, space, toast, toneColors, usePoll, type IconName, type Tone } from '../../ui';
import { NgoaiCaBanner } from '../../components/NgoaiCaBanner';

export function errorText(error: unknown) { return error instanceof ApiError ? error.detail : 'Không kết nối được máy chủ.'; }
export function timeText(value: string) { return new Date(value).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }); }
export function decisionText(value: AccessEvent['decision']) { return value === 'ALLOWED' ? 'Đã cho phép' : 'Đã từ chối'; }
export function statusText(value: SecurityIncident['status']) { return { OPEN: 'Mới', INVESTIGATING: 'Đang xử lý', RESOLVED: 'Đã xử lý', DISMISSED: 'Bỏ qua' }[value]; }
export function subjectTypeText(value: AccessEvent['subjectType']) { return ({ RESIDENT: 'Cư dân', VEHICLE: 'Phương tiện', VISITOR: 'Khách', SHIPPER: 'Shipper', STAFF: 'Nhân viên' } as Record<string, string>)[value] ?? value; }

/** Màu huy hiệu theo trạng thái sự cố: mới = đỏ, đang xử lý = vàng, đã đóng = trung tính. */
export function statusTone(value: SecurityIncident['status']): 'danger' | 'warning' | 'success' | 'neutral' { return value === 'OPEN' ? 'danger' : value === 'INVESTIGATING' ? 'warning' : value === 'RESOLVED' ? 'success' : 'neutral'; }

/** Quyền thao tác của từng tab — ban quản lý có một trong số đó thì tab không còn là "chỉ xem". */
const QUYEN_TAB: Record<string, MaQuyen[]> = {
  'canh-bao': ['INCIDENT_HANDLE'],
  'su-co': ['INCIDENT_HANDLE'],
  cua: ['DOOR_CONTROL', 'CAMERA_MANAGE'],
  'giao-hang': ['PARCEL_HANDLE'],
};

// Tab Giao hàng/Khách poll 5 giây: mất mạng thì cùng một lỗi lặp lại — lỗi trùng chỉ hiện lại sau 10 giây.
const lastError = { text: '', at: 0 };

/** Thông điệp của các tab (thay toast dùng chung của SecurityLayout web). */
export function notify(text: string, kind: 'ok' | 'error' = 'ok') {
  if (!text) return;
  if (kind !== 'error') { toast(text); return; }
  const now = Date.now();
  if (lastError.text === text && now - lastError.at < 10_000) return;
  lastError.text = text; lastError.at = now;
  toast(text, 'Lỗi');
}

/**
 * Thay `SecurityLayout` + `useSecurityOutlet` của web (mỗi tab là một route riêng): tín hiệu làm
 * mới (kéo để tải lại, hoặc mỗi 30 giây), cờ chỉ xem và banner đầu trang.
 * `chiXem` = ban quản lý hoặc bảo vệ ngoài ca; `ngoaiCa` chỉ phần khóa theo ca.
 */
export function useBaoVe(tab: string) {
  const [refreshKey, setRefreshKey] = useState(0);
  const { chiXem, banQuanLy, ngoaiCa } = useTrongCa();
  const { co } = useQuyen();
  const quanLyChiXem = banQuanLy && !(QUYEN_TAB[tab] ?? []).some(co);
  const lamMoi = useCallback(() => setRefreshKey(k => k + 1), []);
  usePoll(30_000, lamMoi);

  const banner = quanLyChiXem
    ? <Alert tone="info" title="Chế độ xem của ban quản lý">Cảnh báo, sự cố và lịch sử ra vào hiển thị để theo dõi; việc xử lý do bảo vệ tại chốt thực hiện.</Alert>
    : ngoaiCa ? <NgoaiCaBanner /> : null;

  return { refreshKey, lamMoi, chiXem, ngoaiCa, banQuanLy, banner };
}

/** Thay `StatCard` của web. */
export function TheSo({ icon, label, value, tone = 'primary', hint, onPress }: {
  icon: IconName; label: string; value: ReactNode; tone?: Tone; hint?: string; onPress?: () => void;
}) {
  const c = toneColors[tone];
  return (
    <Pressable onPress={onPress} disabled={!onPress} style={s.the}>
      <View style={[s.icon, { backgroundColor: c.bg }]}><Ionicons name={icon} size={18} color={c.fg} /></View>
      <View style={{ flex: 1 }}>
        <Text style={s.label}>{label}</Text>
        <Text style={s.value}>{value}</Text>
        {hint ? <Text style={s.hint}>{hint}</Text> : null}
      </View>
      {onPress && <Ionicons name="chevron-forward" size={16} color={colors.textMuted} />}
    </Pressable>
  );
}

export function LuoiSo({ children }: { children: ReactNode }) {
  return <View style={s.luoi}>{children}</View>;
}

const s = StyleSheet.create({
  luoi: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  the: { flexGrow: 1, flexBasis: '45%', flexDirection: 'row', alignItems: 'center', gap: space.sm, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radius.lg, padding: space.md },
  icon: { width: 34, height: 34, borderRadius: 17, alignItems: 'center', justifyContent: 'center' },
  label: { fontSize: 12, color: colors.textMuted },
  value: { fontSize: 20, fontWeight: '700', color: colors.text },
  hint: { fontSize: 11, color: colors.textMuted },
});
