import { useCallback, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { useFocusEffect } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { emergencyApi, type Emergency, type EmergencyType } from '../../api/emergency';
import { ApiError } from '../../api/client';
import { Alert, Button, Field, colors, confirm, radius, space, text, toneColors } from '../../ui';
import { EMERGENCY_TYPES, TYPE_ICON, clockText, typeLabel } from './emergencyText';

const POLL_MS = 5000;

/**
 * Nút báo khẩn cấp ở tổng quan cư dân (spec 2026-10-05 mục 6.3): chọn loại → xác nhận → gửi.
 * Bước xác nhận riêng để một cú chạm nhầm không làm còi kêu ở chốt bảo vệ.
 */
export function ResidentSosPanel() {
  const [current, setCurrent] = useState<Emergency | null>(null);
  const [picking, setPicking] = useState(false);
  const [type, setType] = useState<EmergencyType | null>(null);
  const [note, setNote] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try { setCurrent((await emergencyApi.current()) ?? null); } catch { /* giữ trạng thái cũ, thử lại lần poll sau */ }
  }, []);

  // Chỉ poll khi màn tổng quan đang hiển thị — rời màn thì dừng cho đỡ tốn pin/mạng.
  useFocusEffect(useCallback(() => {
    void load();
    const timer = setInterval(() => void load(), POLL_MS);
    return () => clearInterval(timer);
  }, [load]));

  async function send() {
    if (!type) return;
    setSending(true); setError(null);
    try {
      setCurrent(await emergencyApi.raise(type, note));
      setPicking(false); setType(null); setNote('');
    } catch (err) {
      // 409: đã có ca đang mở — hiện luôn ca đó thay vì báo lỗi.
      if (err instanceof ApiError && err.status === 409) { setPicking(false); setType(null); setNote(''); await load(); }
      else setError(err instanceof ApiError ? err.detail : 'Không gửi được. Hãy gọi trực tiếp bảo vệ!');
    } finally { setSending(false); }
  }

  async function cancel() {
    if (!current) return;
    if (!(await confirm({ title: 'Hủy báo khẩn cấp?', message: 'Chỉ hủy khi bạn bấm nhầm. Bảo vệ sẽ ngừng đến hỗ trợ.', confirmText: 'Hủy (báo nhầm)', danger: true }))) return;
    try { setCurrent(await emergencyApi.cancel(current.id)); }
    catch (err) { setError(err instanceof ApiError ? err.detail : 'Không hủy được.'); await load(); }
  }

  const open = current && (current.status === 'NEW' || current.status === 'ACKNOWLEDGED');

  return (
    <View style={s.panel}>
      {current && <StatusCard e={current} onCancel={cancel} />}
      {!open && !picking && (
        <Pressable style={({ pressed }) => [s.sos, pressed && { opacity: 0.85 }]} onPress={() => { setPicking(true); setError(null); }}>
          <Ionicons name="alert-circle" size={26} color="#fff" />
          <Text style={s.sosText}>KHẨN CẤP</Text>
        </Pressable>
      )}
      {!open && picking && (
        <View style={{ gap: space.md }}>
          <View style={{ flexDirection: 'row', alignItems: 'center' }}>
            <Text style={[text.strong, { flex: 1 }]}>Chọn loại khẩn cấp</Text>
            <Pressable accessibilityLabel="Đóng" hitSlop={10} onPress={() => { setPicking(false); setType(null); }}>
              <Ionicons name="close" size={22} color={colors.textSecondary} />
            </Pressable>
          </View>
          <View style={s.grid} accessibilityRole="radiogroup" accessibilityLabel="Loại khẩn cấp">
            {EMERGENCY_TYPES.map(t => {
              const on = type === t;
              return (
                <Pressable key={t} accessibilityRole="radio" accessibilityState={{ checked: on }} onPress={() => setType(t)}
                  style={[s.type, on && s.typeOn]}>
                  <Ionicons name={TYPE_ICON[t]} size={26} color={on ? colors.danger : colors.textSecondary} />
                  <Text style={[s.typeText, on && { color: colors.danger }]}>{typeLabel(t)}</Text>
                </Pressable>
              );
            })}
          </View>
          <Field label="Vị trí cụ thể (không bắt buộc — mặc định là căn hộ của bạn)" maxLength={500} value={note}
            onChangeText={setNote} placeholder="Ví dụ: hầm B2, hành lang tầng 5" />
          <Pressable disabled={!type || sending} onPress={() => void send()}
            style={({ pressed }) => [s.sos, (!type || sending) && { opacity: 0.5 }, pressed && { opacity: 0.85 }]}>
            <Text style={s.sosText}>{sending ? 'Đang gửi…' : type ? `GỬI BÁO ${typeLabel(type).toUpperCase()}` : 'Chọn loại để gửi'}</Text>
          </Pressable>
        </View>
      )}
      {error && <Alert tone="danger">{error}</Alert>}
    </View>
  );
}

function StatusCard({ e, onCancel }: { e: Emergency; onCancel: () => void }) {
  const text_ = {
    NEW: 'Đã gửi — đang chờ bảo vệ tiếp nhận…',
    ACKNOWLEDGED: `Bảo vệ đã tiếp nhận lúc ${clockText(e.acknowledgedAt)} — đang đến hỗ trợ.`,
    RESOLVED: `Đã xử lý lúc ${clockText(e.resolvedAt)}.${e.resolutionNote ? ` ${e.resolutionNote}` : ''}`,
    CANCELLED: `Đã hủy lúc ${clockText(e.cancelledAt)}.`,
  }[e.status];
  const c = toneColors[e.status === 'NEW' ? 'danger' : e.status === 'ACKNOWLEDGED' ? 'warning' : 'neutral'];
  return (
    <View accessibilityRole="alert" accessibilityLiveRegion="polite" style={[s.status, { backgroundColor: c.bg, borderColor: c.fg }]}>
      <View style={{ flexDirection: 'row', gap: space.md, alignItems: 'flex-start' }}>
        <Ionicons name={e.status === 'RESOLVED' ? 'checkmark-circle' : TYPE_ICON[e.type]} size={28} color={c.fg} />
        <View style={{ flex: 1, gap: 2 }}>
          <Text style={{ color: c.fg }}><Text style={{ fontWeight: '700' }}>Khẩn cấp: {typeLabel(e.type)}</Text> · gửi lúc {clockText(e.createdAt)}</Text>
          <Text style={{ color: c.fg }}>{text_}</Text>
        </View>
      </View>
      {e.status === 'NEW' && <Button title="Hủy (báo nhầm)" variant="secondary" onPress={onCancel} />}
    </View>
  );
}

const s = StyleSheet.create({
  panel: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.lg, gap: space.md },
  sos: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: space.sm, minHeight: 56, borderRadius: radius.md, backgroundColor: colors.danger },
  sosText: { color: '#fff', fontSize: 17, fontWeight: '800', letterSpacing: 0.5 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  type: { width: '31%', flexGrow: 1, alignItems: 'center', gap: 4, paddingVertical: space.md, borderRadius: radius.md, borderWidth: 1, borderColor: colors.border },
  typeOn: { borderColor: colors.danger, backgroundColor: colors.dangerLight, borderWidth: 2 },
  typeText: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  status: { borderWidth: 1, borderRadius: radius.md, padding: space.md, gap: space.md },
});
