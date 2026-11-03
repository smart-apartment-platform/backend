import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, TextInput, View } from 'react-native';
import { ALERT_LABEL, alertSubject, alertsApi, type SecurityAlert } from '../../../api/alerts';
import { REALTIME_ALERT_NEW, REALTIME_ALERT_UPDATE } from '../../../realtime/realtime';
import { useRealtime } from '../../../realtime/useRealtime';
import { useQuyen } from '../../../auth/useQuyen';
import { Alert, Badge, Button, EmptyState, LoadingState, Panel, Screen, colors, radius, space, text } from '../../../ui';
import { LuoiSo, TheSo, errorText, notify, timeText, useBaoVe } from '../../../features/bao-ve/shared';

/** Số cảnh báo vừa chốt trong ca còn hiện mờ bên dưới (chỉ trên máy này, không gọi API). */
const GIU_DA_XU_LY = 5;

/**
 * Cảnh báo máy sinh tại cổng (spec 2026-10-06 mục 8). Danh sách MOI cập nhật tại chỗ theo
 * bản tin realtime; nối lại WebSocket hoặc kéo để tải lại thì tải lại toàn bộ.
 */
export default function CanhBaoTab() {
  const { refreshKey, lamMoi, ngoaiCa, banner } = useBaoVe('canh-bao');
  // Không có quyền INCIDENT_HANDLE (ban quản lý chưa được cấp) thì chỉ theo dõi: không có ô
  // ghi chú, nút chốt, hay thẻ "đã chốt trong ca". Ca trực chỉ khóa người chỉ có SECURITY.
  const chiTheoDoi = !useQuyen().co('INCIDENT_HANDLE');
  const [items, setItems] = useState<SecurityAlert[]>([]);
  const [ghiChu, setGhiChu] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState<string | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [loi, setLoi] = useState('');
  /** Cảnh báo vừa tới qua realtime khi màn đang mở — viền nổi bật để bảo vệ nhìn thấy ngay. */
  const [moiToi, setMoiToi] = useState<Set<string>>(new Set());
  const [daXuLy, setDaXuLy] = useState<Array<SecurityAlert & { cach: 'xuLy' | 'chuyenSuCo' }>>([]);
  const [soDaChot, setSoDaChot] = useState(0);

  const load = useCallback(async () => {
    try { setItems(await alertsApi.list('MOI')); setLoi(''); }
    catch (err) { setLoi(errorText(err)); }
    finally { setLoaded(true); }
  }, []);

  useEffect(() => { void load(); }, [load, refreshKey]);

  useRealtime(REALTIME_ALERT_NEW, (data) => {
    const a = data as SecurityAlert;
    setItems(cur => [a, ...cur.filter(x => x.id !== a.id)]);
    setMoiToi(cur => new Set(cur).add(a.id));
  }, () => void load());
  useRealtime(REALTIME_ALERT_UPDATE, (data) => {
    const a = data as SecurityAlert;
    if (a.trangThai !== 'MOI') setItems(cur => cur.filter(x => x.id !== a.id));
  });

  async function chot(a: SecurityAlert, cach: 'xuLy' | 'chuyenSuCo') {
    setBusy(a.id);
    try {
      await (cach === 'xuLy' ? alertsApi.xuLy(a.id, ghiChu[a.id] ?? '') : alertsApi.chuyenSuCo(a.id, ghiChu[a.id] ?? ''));
      setItems(cur => cur.filter(x => x.id !== a.id));
      setDaXuLy(cur => [{ ...a, cach }, ...cur.filter(x => x.id !== a.id)].slice(0, GIU_DA_XU_LY));
      setSoDaChot(n => n + 1);
      notify(cach === 'xuLy' ? 'Đã đánh dấu xử lý cảnh báo.' : 'Đã chuyển cảnh báo thành sự cố.');
    } catch (err) {
      notify(errorText(err), 'error');
      void load();
    } finally { setBusy(null); }
  }

  const soCao = items.filter(a => a.mucDo === 'CAO').length;

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    <LuoiSo>
      <TheSo icon="alert-circle" tone={items.length > 0 ? 'danger' : 'success'} label="Cảnh báo chưa xử lý" value={loaded ? items.length : '—'} />
      <TheSo icon="megaphone" tone={soCao > 0 ? 'danger' : 'primary'} label="Mức độ cao" value={loaded ? soCao : '—'} hint="Người lạ, không đủ quyền…" />
      {!chiTheoDoi && <TheSo icon="checkmark-circle" tone="success" label="Đã chốt trong ca này" value={soDaChot} hint="Tính trên máy này" />}
    </LuoiSo>

    <Panel title="Cảnh báo chưa xử lý" icon="alert-circle-outline" actions={items.length > 0 && <Badge tone="danger">{items.length} mới</Badge>}>
      <Text style={text.muted}>Hệ thống tự sinh khi từ chối ở cổng: người lạ, xe chưa đăng ký, không đủ quyền. Lặp lại trong 60 giây được gộp thành một dòng.</Text>
      {loi ? <Alert tone="danger" title="Không tải được cảnh báo" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>{loi}</Alert> : null}
      {!loaded ? <LoadingState />
        : items.length === 0 ? (!loi && <EmptyState icon="shield-checkmark-outline" title="Không có cảnh báo mới" description="Cảnh báo mới từ cổng sẽ tự hiện ở đây, không cần tải lại." />)
        : items.map(a => <View key={a.id} style={[s.item, a.mucDo === 'CAO' && s.cao, moiToi.has(a.id) && s.moi]}>
          <View style={s.dau}>
            <Text style={text.strong}>{ALERT_LABEL[a.loai]}{a.soLan > 1 ? ` · ${a.soLan} lần` : ''}</Text>
            {moiToi.has(a.id) && <Badge tone="danger">Vừa tới</Badge>}
          </View>
          <Text style={text.muted}>{a.cong ?? 'Không rõ cổng'} · {timeText(a.lanCuoi)}</Text>
          <Text style={text.body}>{alertSubject(a)}{a.canHo ? ` · ${a.canHo}` : ''} — {a.moTa}</Text>
          {!chiTheoDoi && <>
            <TextInput style={s.input} placeholderTextColor={colors.textMuted} accessibilityLabel={`Ghi chú xử lý cảnh báo ${ALERT_LABEL[a.loai]}`}
              placeholder="Ghi chú (không bắt buộc)" value={ghiChu[a.id] ?? ''} onChangeText={v => setGhiChu(g => ({ ...g, [a.id]: v }))} />
            <View style={s.nut}>
              <Button style={{ flex: 1 }} title="Đã xử lý" icon="checkmark-circle" disabled={busy === a.id || ngoaiCa} onPress={() => void chot(a, 'xuLy')} />
              <Button style={{ flex: 1 }} title="Chuyển thành sự cố" icon="megaphone" variant="danger" disabled={busy === a.id || ngoaiCa} onPress={() => void chot(a, 'chuyenSuCo')} />
            </View>
          </>}
        </View>)}
    </Panel>

    {daXuLy.length > 0 && <Panel title="Vừa xử lý trong ca" icon="checkmark-circle-outline">
      {daXuLy.map(a => <View key={a.id} style={[s.item, { opacity: 0.7 }]}>
        <Text style={text.strong}>{ALERT_LABEL[a.loai]} — {alertSubject(a)}{a.canHo ? ` · ${a.canHo}` : ''}</Text>
        <Badge tone={a.cach === 'xuLy' ? 'success' : 'warning'}>{a.cach === 'xuLy' ? 'Đã xử lý' : 'Đã chuyển sự cố'}</Badge>
      </View>)}
    </Panel>}
  </Screen>;
}

const s = StyleSheet.create({
  item: { borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.md, gap: space.xs },
  cao: { borderLeftWidth: 4, borderLeftColor: colors.danger },
  moi: { borderColor: colors.danger, backgroundColor: colors.dangerLight },
  dau: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', gap: space.sm },
  input: { minHeight: 44, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, fontSize: 15, color: colors.text, backgroundColor: colors.surface },
  nut: { flexDirection: 'row', gap: space.sm },
});
