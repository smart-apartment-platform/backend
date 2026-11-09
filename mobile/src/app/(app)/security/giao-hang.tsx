import { useCallback, useEffect, useRef, useState, type ComponentRef } from 'react';
import { Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { parcelsApi, type Parcel, type ParcelRecipient } from '../../../api/parcels';
import { ApiError } from '../../../api/client';
import { useQuyen } from '../../../auth/useQuyen';
import { Alert, Badge, Button, EmptyState, Field, LoadingState, Panel, Screen, colors, confirm, radius, space, text, usePoll } from '../../../ui';
import { errorText, notify, timeText, useBaoVe } from '../../../features/bao-ve/shared';

const POLL_MS = 5000;

/** "5 phút" / "1 giờ 20 phút" tính từ mốc tới hiện tại. */
function waitedText(from: string, now: number) {
  const minutes = Math.max(0, Math.floor((now - new Date(from).getTime()) / 60000));
  if (minutes < 1) return 'vừa xong';
  if (minutes < 60) return `${minutes} phút`;
  return `${Math.floor(minutes / 60)} giờ ${minutes % 60} phút`;
}

/**
 * Bảo vệ nhận hộ hàng shipper gửi (spec 2026-10-04 mục 6.1): tìm cư dân theo SĐT / tên /
 * căn hộ → chọn → số kiện → Lưu. Cư dân bấm "Xác nhận lấy hàng" thì đơn nhảy lên khối
 * "Cư dân đang chờ lấy" — chính đơn REQUESTED là thông báo cho bảo vệ, nên poll 5 giây.
 */
export default function GiaoHangTab() {
  const { refreshKey, lamMoi, ngoaiCa, banner } = useBaoVe('giao-hang');
  // Ghi nhận/giao đơn theo quyền PARCEL_HANDLE (bảo vệ sẵn có, ban quản lý được cấp thêm).
  const { co } = useQuyen();
  const chiXem = ngoaiCa || !co('PARCEL_HANDLE');
  const [query, setQuery] = useState('');
  const [results, setResults] = useState<ParcelRecipient[]>([]);
  const [searching, setSearching] = useState(false);
  const [recipient, setRecipient] = useState<ParcelRecipient | null>(null);
  const [quantity, setQuantity] = useState(1);
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);
  const [parcels, setParcels] = useState<Parcel[]>([]);
  const [busyId, setBusyId] = useState('');
  const [now, setNow] = useState(() => Date.now());
  const searchInput = useRef<ComponentRef<typeof TextInput>>(null);
  const lastRequested = useRef<number | null>(null);
  const [loaded, setLoaded] = useState(false);
  const [loi, setLoi] = useState('');

  const load = useCallback(async () => {
    try {
      const page = await parcelsApi.list({ status: ['REQUESTED', 'WAITING'] }, 0, 200);
      setParcels(page.items);
      setNow(Date.now());
      const requested = page.items.filter(p => p.status === 'REQUESTED').length;
      if (lastRequested.current !== null && requested > lastRequested.current) {
        notify(`Có ${requested - lastRequested.current} cư dân vừa xác nhận xuống lấy hàng.`);
      }
      lastRequested.current = requested;
      setLoi('');
    } catch (err) { setLoi(errorText(err)); }
    finally { setLoaded(true); }
  }, []);

  useEffect(() => { void load(); }, [load, refreshKey]);
  usePoll(POLL_MS, () => void load());

  // Tìm người nhận: debounce 300 ms, bỏ kết quả của lần gõ cũ về muộn.
  useEffect(() => {
    const q = query.trim();
    if (recipient || q.length < 2) { setResults([]); setSearching(false); return; }
    let alive = true;
    setSearching(true);
    const timer = setTimeout(() => {
      parcelsApi.recipients(q)
        .then(list => { if (alive) setResults(list); })
        .catch(err => { if (alive) notify(errorText(err), 'error'); })
        .finally(() => { if (alive) setSearching(false); });
    }, 300);
    return () => { alive = false; clearTimeout(timer); };
  }, [query, recipient]);

  function choose(r: ParcelRecipient) { setRecipient(r); setResults([]); }
  function resetForm() { setRecipient(null); setQuery(''); setQuantity(1); setNote(''); setTimeout(() => searchInput.current?.focus(), 0); }

  async function save() {
    if (!recipient) return;
    setSaving(true);
    try {
      await parcelsApi.create({ residentId: recipient.residentId, quantity, note: note.trim() || null });
      notify(`Đã ghi nhận ${quantity} kiện cho ${recipient.fullName} (${recipient.apartmentCode}). Cư dân đã nhận thông báo.`);
      resetForm();
      await load();
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setSaving(false); }
  }

  async function act(p: Parcel, run: () => Promise<unknown>, ok: string) {
    setBusyId(p.id);
    try { await run(); notify(ok); }
    catch (err) { notify(err instanceof ApiError && err.status === 409 ? 'Đơn đã được người khác xử lý.' : errorText(err), 'error'); }
    finally { setBusyId(''); await load(); }
  }
  const handOver = (p: Parcel) => act(p, () => parcelsApi.handOver(p.id), `Đã giao ${p.quantity} kiện cho ${p.residentName}.`);
  async function cancel(p: Parcel) {
    if (!(await confirm({ title: `Hủy đơn ${p.quantity} kiện của ${p.residentName} (${p.apartmentCode})?`, message: 'Chỉ dùng khi nhập nhầm.', confirmText: 'Hủy đơn', danger: true }))) return;
    void act(p, () => parcelsApi.cancel(p.id), 'Đã hủy đơn.');
  }

  const requested = parcels.filter(p => p.status === 'REQUESTED');
  const waiting = parcels.filter(p => p.status === 'WAITING');

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    {loi ? <Alert tone="danger" title="Không tải được danh sách hàng" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>{loi} Đang tự thử lại mỗi 5 giây.</Alert> : null}

    {requested.length > 0 && <Panel style={s.gap} title="Cư dân đang chờ lấy" icon="notifications-outline" actions={<Badge tone="warning">{requested.length}</Badge>}>
      <Text style={text.muted}>Cư dân đã bấm xác nhận và đang xuống quầy. Giao hàng tận tay rồi bấm “Đã giao”.</Text>
      {requested.map(p => <View key={p.id} style={s.dong}>
        <Text style={text.body}><Text style={s.b}>{p.residentName}</Text> · {p.apartmentCode} · <Text style={s.b}>{p.quantity} kiện</Text></Text>
        <Text style={text.muted}>Chờ {waitedText(p.requestedAt ?? p.receivedAt, now)}{p.note ? ` · ${p.note}` : ''}</Text>
        <Button title="Đã giao" icon="checkmark-circle" disabled={busyId === p.id || chiXem} onPress={() => void handOver(p)} />
      </View>)}
    </Panel>}

    <Panel title="Ghi nhận hàng" icon="clipboard-outline">
      <Text style={text.muted}>Shipper đọc SĐT, tên hoặc căn hộ người nhận → tìm → chọn đúng người → nhập số kiện → Lưu. Chỉ người được chọn nhận thông báo.</Text>
      {recipient
        ? <View style={s.chon}>
            <Text style={[text.body, { flex: 1 }]}><Text style={s.b}>{recipient.fullName}</Text> · {recipient.apartmentCode}{recipient.phone ? ` · ${recipient.phone}` : ''}</Text>
            <Button variant="secondary" icon="close" title="Đổi người" onPress={resetForm} />
          </View>
        : <View style={{ gap: space.sm }}>
            <TextInput ref={searchInput} style={s.input} placeholderTextColor={colors.textMuted} autoCorrect={false}
              value={query} onChangeText={setQuery} placeholder="SĐT, tên hoặc căn hộ người nhận (vd 0901, An, A1-101)" accessibilityLabel="Tìm người nhận" />
            {query.trim().length >= 2 && (searching && results.length === 0 ? <Text style={text.muted}>Đang tìm…</Text>
              : results.length === 0 ? <Text style={text.muted}>Không có cư dân có tài khoản khớp “{query.trim()}”.</Text>
              : results.map(r => <Pressable key={r.residentId} style={s.pick} onPress={() => choose(r)}>
                <Text style={[text.body, { flex: 1 }]}><Text style={s.b}>{r.fullName}</Text>{r.phone ? <Text style={text.muted}> · {r.phone}</Text> : null}</Text>
                <Badge tone="primary">{r.apartmentCode}</Badge>
              </Pressable>))}
          </View>}
      {recipient && <>
        <Text style={text.muted}>Số kiện</Text>
        <View style={s.hang}>
          <Button variant="secondary" icon="remove" title="" disabled={quantity <= 1} onPress={() => setQuantity(q => Math.max(1, q - 1))} />
          <TextInput style={[s.input, s.soKien]} keyboardType="number-pad" accessibilityLabel="Số kiện"
            value={String(quantity)} onChangeText={v => setQuantity(Math.min(99, Math.max(1, Number(v) || 1)))} />
          <Button variant="secondary" icon="add" title="" disabled={quantity >= 99} onPress={() => setQuantity(q => Math.min(99, q + 1))} />
        </View>
        <Field label="Ghi chú" maxLength={255} value={note} onChangeText={setNote} placeholder="Không bắt buộc (vd hàng dễ vỡ, để tủ lạnh)" />
        <Button title="Lưu" icon="checkmark-circle" loading={saving} disabled={chiXem} onPress={() => void save()} />
      </>}
    </Panel>

    <Panel title="Đang giữ tại chốt" icon="cube-outline" actions={<Text style={text.muted}>{waiting.length} đơn · {waiting.reduce((n, p) => n + p.quantity, 0)} kiện</Text>}>
      {!loaded ? <LoadingState />
        : waiting.length ? waiting.map(p => <View key={p.id} style={s.dong}>
          <Text style={text.body}><Text style={s.b}>{p.residentName}</Text> · {p.apartmentCode} · <Text style={s.b}>{p.quantity} kiện</Text></Text>
          <Text style={text.muted}>Nhận lúc {timeText(p.receivedAt)}{p.note ? ` · ${p.note}` : ''}</Text>
          <View style={s.hang}>
            <Button style={{ flex: 1 }} title="Đã giao" icon="checkmark-circle" disabled={busyId === p.id || chiXem} onPress={() => void handOver(p)} />
            <Button style={{ flex: 1 }} variant="secondary" title="Hủy" icon="close" disabled={busyId === p.id || chiXem} onPress={() => void cancel(p)} />
          </View>
        </View>)
        : !loi ? <EmptyState icon="cube-outline" title="Không có hàng đang giữ" description="Hàng shipper gửi lại sẽ hiện ở đây sau khi ghi nhận ở khối trên." /> : null}
    </Panel>
  </Screen>;
}

const s = StyleSheet.create({
  b: { fontWeight: '700' },
  gap: { borderColor: colors.warning, borderWidth: 2 },
  dong: { borderTopWidth: 1, borderTopColor: colors.border, paddingTop: space.sm, gap: space.xs },
  hang: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  chon: { flexDirection: 'row', alignItems: 'center', gap: space.sm, padding: space.md, borderRadius: radius.md, backgroundColor: colors.primaryLight },
  input: { minHeight: 44, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, fontSize: 15, color: colors.text, backgroundColor: colors.surface },
  soKien: { width: 64, textAlign: 'center' },
  pick: { flexDirection: 'row', alignItems: 'center', gap: space.sm, padding: space.md, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md },
});
