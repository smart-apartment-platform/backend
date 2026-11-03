import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { Linking, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { emergencyApi, type Emergency } from '../api/emergency';
import { ApiError } from '../api/client';
import { colors, radius, space, usePoll } from '../ui';
import { TYPE_ICON, durationText, isSevere, locationText, typeLabel } from '../features/bao-ve/emergencyText';
import { useSiren } from '../features/bao-ve/useSiren';

const POLL_MS = 3000;
const REQUEST_TIMEOUT_MS = 5000;

/**
 * Banner khẩn cấp ở MỌI màn cho bảo vệ và quản lý (spec 2026-10-05 mục 6.1).
 *
 * Poll 3 giây thay cho WebSocket. Mất mạng thì GIỮ danh sách cũ và chỉ báo "mất kết nối":
 * cảnh báo cháy biến mất vì một lần poll lỗi còn tệ hơn hiện thông tin cũ.
 */
export function EmergencyAlertBar({ canAct }: { canAct: boolean }) {
  const [items, setItems] = useState<Emergency[]>([]);
  const [offline, setOffline] = useState(false);
  const [busyIds, setBusyIds] = useState<ReadonlySet<string>>(new Set());
  const [resolving, setResolving] = useState<{ id: string; note: string } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());

  // Mỗi lần gọi có số thứ tự; chỉ nhận kết quả của lần phát đi SAU hơn lần đã áp dụng gần nhất,
  // để poll chậm xuất phát trước khi tiếp nhận không làm ca sống lại thành NEW.
  const startedSeq = useRef(0);
  const appliedSeq = useRef(0);
  const polling = useRef(false);

  const load = useCallback(async () => {
    const seq = ++startedSeq.current;
    const abort = new AbortController();
    const timeout = setTimeout(() => abort.abort(), REQUEST_TIMEOUT_MS);
    try {
      const data = await emergencyApi.active(abort.signal);
      if (seq < appliedSeq.current) return;
      appliedSeq.current = seq;
      setItems(data); setOffline(false);
    } catch {
      // Quá hạn hoặc lỗi mạng đều tính là mất kết nối.
      if (seq < appliedSeq.current) return;
      appliedSeq.current = seq;
      setOffline(true);
    } finally { clearTimeout(timeout); }
  }, []);

  // Poll định kỳ không chồng lên nhau: còn một lần đang bay thì bỏ nhịp này.
  const poll = useCallback(async () => {
    if (polling.current) return;
    polling.current = true;
    try { await load(); } finally { polling.current = false; }
  }, [load]);

  // usePoll cũng poll ngay khi app quay lại foreground.
  useEffect(() => { void poll(); }, [poll]);
  usePoll(POLL_MS, () => void poll());
  useEffect(() => {
    const tick = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(tick);
  }, []);

  const waiting = items.filter(e => e.status === 'NEW');
  const handling = items.filter(e => e.status === 'ACKNOWLEDGED');
  useSiren(canAct && waiting.length > 0);

  // Lỗi thao tác tự tắt sau 5 giây.
  useEffect(() => {
    if (!error) return;
    const timer = setTimeout(() => setError(null), 5000);
    return () => clearTimeout(timer);
  }, [error]);

  const setBusy = (id: string, busy: boolean) => setBusyIds(prev => {
    const next = new Set(prev);
    if (busy) next.add(id); else next.delete(id);
    return next;
  });

  async function act(id: string, run: () => Promise<unknown>) {
    setBusy(id, true); setError(null);
    try { await run(); setResolving(null); }
    catch (err) { setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.'); }
    finally { setBusy(id, false); void load(); }
  }

  if (items.length === 0 && !offline) return null;

  return <View style={s.stack}>
    {offline && waiting.length === 0 && <View style={s.ack}>
      <View style={s.head}><Ionicons name="cloud-offline-outline" size={16} color={colors.textSecondary} /><Text style={s.soft}>Mất kết nối máy chủ khẩn cấp — đang thử lại</Text></View>
    </View>}
    {waiting.length > 0 && <View style={s.bar} accessibilityRole="alert" accessibilityLiveRegion="assertive">
      <Text style={s.barHead}>🚨 KHẨN CẤP — {waiting.length} ca chờ tiếp nhận</Text>
      {offline && <View style={s.head}><Ionicons name="cloud-offline-outline" size={14} color="#fff" /><Text style={s.barMeta}>mất kết nối, đang thử lại</Text></View>}
      {waiting.map(e => <Row key={e.id} e={e} now={now} dark action={canAct &&
        <NutKhan title="Tiếp nhận" disabled={busyIds.has(e.id)} onPress={() => void act(e.id, () => emergencyApi.acknowledge(e.id))} />} />)}
      {error && <Text style={s.barError}>{error}</Text>}
    </View>}
    {handling.length > 0 && <View style={s.ack}>
      {handling.map(e => <Row key={e.id} e={e} now={now} prefix="Đang xử lý:" action={canAct && (resolving?.id === e.id
        ? <View style={{ gap: space.sm }}>
            <TextInput style={s.input} placeholderTextColor={colors.textMuted} accessibilityLabel="Ghi chú xử lý" placeholder="Ghi chú xử lý (không bắt buộc)"
              value={resolving.note} onChangeText={note => setResolving({ id: e.id, note })} />
            <View style={{ flexDirection: 'row', gap: space.sm }}>
              <NutKhan title="Xác nhận" disabled={busyIds.has(e.id)} onPress={() => void act(e.id, () => emergencyApi.resolve(e.id, resolving.note))} />
              <NutKhan title="Hủy" phu onPress={() => setResolving(null)} />
            </View>
          </View>
        : <NutKhan title="Đã xử lý" onPress={() => setResolving({ id: e.id, note: '' })} />)} />)}
      {waiting.length === 0 && error && <Text style={s.error}>{error}</Text>}
    </View>}
  </View>;
}

function NutKhan({ title, onPress, disabled, phu }: { title: string; onPress: () => void; disabled?: boolean; phu?: boolean }) {
  return <Pressable onPress={onPress} disabled={disabled}
    style={({ pressed }) => [s.btn, phu && s.btnPhu, { opacity: disabled ? 0.5 : pressed ? 0.8 : 1 }]}>
    <Text style={[s.btnText, phu && { color: colors.text }]}>{title}</Text>
  </Pressable>;
}

function Row({ e, now, action, prefix, dark }: { e: Emergency; now: number; action: ReactNode; prefix?: string; dark?: boolean }) {
  const waitedSeconds = Math.max(0, Math.floor((now - new Date(e.createdAt).getTime()) / 1000));
  const mau = dark ? '#fff' : colors.text;
  const phu = dark ? '#ffe4e1' : colors.textSecondary;
  return <View style={[s.row, dark && s.rowDark, isSevere(e.type) && e.status === 'NEW' && s.severe]}>
    <View style={{ flexDirection: 'row', gap: space.sm, alignItems: 'flex-start' }}>
      <Ionicons name={TYPE_ICON[e.type]} size={24} color={mau} />
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={[s.loc, { color: mau }]}>{prefix ? `${prefix} ` : ''}{typeLabel(e.type).toUpperCase()} — {locationText(e)}</Text>
        <Text style={{ color: phu, fontSize: 13 }}>
          {e.reporterName}
          {e.reporterPhone ? <> · <Text style={{ textDecorationLine: 'underline', fontWeight: '600' }} onPress={() => void Linking.openURL(`tel:${e.reporterPhone}`)}>☎ {e.reporterPhone}</Text></> : null}
          {e.note ? ` · “${e.note}”` : ''}
        </Text>
        <Text style={{ color: phu, fontSize: 12 }}>{e.status === 'NEW' ? 'đã chờ' : 'từ lúc báo'} {durationText(waitedSeconds)}</Text>
      </View>
    </View>
    {action || null}
  </View>;
}

const s = StyleSheet.create({
  stack: { gap: space.sm, padding: space.sm },
  bar: { backgroundColor: colors.danger, borderRadius: radius.md, padding: space.md, gap: space.sm },
  barHead: { color: '#fff', fontWeight: '800', fontSize: 16 },
  barMeta: { color: '#fff', fontSize: 12 },
  barError: { color: '#fff', fontWeight: '600', backgroundColor: 'rgba(0,0,0,0.2)', padding: space.sm, borderRadius: radius.sm },
  ack: { backgroundColor: colors.warningLight, borderWidth: 1, borderColor: colors.warning, borderRadius: radius.md, padding: space.md, gap: space.sm },
  head: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  soft: { color: colors.textSecondary, fontSize: 13 },
  row: { gap: space.sm, paddingVertical: space.xs },
  rowDark: { borderTopWidth: 1, borderTopColor: 'rgba(255,255,255,0.3)', paddingTop: space.sm },
  severe: { backgroundColor: 'rgba(0,0,0,0.15)', borderRadius: radius.sm, padding: space.sm },
  loc: { fontWeight: '700', fontSize: 15 },
  btn: { minHeight: 40, paddingHorizontal: space.lg, borderRadius: radius.md, backgroundColor: '#fff', alignItems: 'center', justifyContent: 'center', alignSelf: 'flex-start', borderWidth: 1, borderColor: colors.danger },
  btnPhu: { borderColor: colors.border },
  btnText: { color: colors.danger, fontWeight: '700', fontSize: 15 },
  input: { minHeight: 40, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, fontSize: 15, color: colors.text, backgroundColor: colors.surface },
  error: { color: colors.danger, fontWeight: '600' },
});
