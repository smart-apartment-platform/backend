import { useEffect, useState } from 'react';
import { Platform, StyleSheet, Switch, Text, View } from 'react-native';
import QRCode from 'react-native-qrcode-svg';
import { visitorsApi, type Visitor } from '../../api/visitors';
import {
  Alert, Badge, Button, EmptyState, Field, LoadingState, Panel, Screen, Segmented, colors, confirm, space, text, toast, useLoader,
} from '../../ui';
import { HopThoai } from '../../ui';
import { endOfToday, guestStatus, timeRangeText } from '../../features/dich-vu/khachNhan';
import { parseLocalInput, toLocalInput } from '../../features/dich-vu/ngayGio';
import { usePoll } from '../../ui';

const emptyGuestForm = () => ({ fullName: '', phone: '', plateNumber: '', fromLocal: toLocalInput(new Date()), toLocal: toLocalInput(endOfToday()), quaDem: false, cccd: '', soDem: 1 });
// Qua đêm: hạn ra = lúc vào + N×24h (đúng N đêm theo lịch, không quá 7 ngày).
function overnightEnd(from: Date, nights: number) { return new Date(from.getTime() + nights * 24 * 3600 * 1000); }
const errorText = (err: unknown, fallback: string) => err instanceof Error ? err.message : fallback;
const SO_DEM = [1, 2, 3, 4, 5, 6, 7].map(n => ({ value: String(n), label: String(n) }));
const shortDateTime = (v: string) => new Date(v).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });

/** QR chỉ chứa chuỗi mã — đúng thứ ô "Quét mã khách" của bảo vệ đọc ra. */
function GuestQr({ visitor, onClose }: { visitor: Visitor; onClose: () => void }) {
  return <HopThoai title={`Mã ra vào cho ${visitor.fullName}`} onClose={onClose}
    footer={<Button title="Đóng" icon="close" variant="secondary" onPress={onClose} style={{ flex: 1 }} />}>
    <View style={s.qrBox}>
      <View style={s.qr}><QRCode value={visitor.code} size={240} quietZone={8} /></View>
      <Text style={s.code} selectable>{visitor.code}</Text>
      <Text style={[text.muted, s.center]}>Gửi mã này cho khách. Bảo vệ quét QR hoặc gõ mã tại cổng.</Text>
      <Text style={[text.muted, s.center]}>Hiệu lực: {timeRangeText(visitor)} · vào một lần, ra một lần</Text>
    </View>
  </HopThoai>;
}

/** Khách thăm của cư dân — port `VisitorPage` (web: pages/resident/KhachTham.tsx). */
export default function KhachScreen() {
  const { data, setData, error, loading, refreshing, reload, refresh } = useLoader(visitorsApi.mine);
  const guests = data ?? [];
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [busyId, setBusyId] = useState('');
  const [formError, setFormError] = useState('');
  const [qrId, setQrId] = useState('');
  const [rejecting, setRejecting] = useState<Visitor | null>(null);
  const [reason, setReason] = useState('');
  const [form, setForm] = useState(emptyGuestForm);
  const waiting = guests.filter(v => v.createdBy === 'BAO_VE' && v.status === 'CHO_DUYET' && !v.expired);
  const qrVisitor = guests.find(v => v.id === qrId && v.status === 'HIEU_LUC' && !v.expired);

  useEffect(() => { void reload(); }, []);

  async function reloadGuests() { setData(await visitorsApi.mine()); }

  // Poll 5 giây thay cho WebSocket (chưa có): quản lý duyệt hay bảo vệ tạo khách vãng lai thì
  // cư dân thấy ngay. Lỗi mạng thì giữ danh sách cũ, nhịp sau thử lại.
  usePoll(5000, () => { visitorsApi.mine().then(setData).catch(() => undefined); });

  const fromDate = parseLocalInput(form.fromLocal);
  const toDate = form.quaDem ? (fromDate ? overnightEnd(fromDate, form.soDem) : null) : parseLocalInput(form.toLocal);

  // Thay ràng buộc required/pattern/min của form HTML trên web.
  function validate() {
    if (!form.fullName.trim()) return 'Nhập họ tên khách.';
    if (!form.phone.trim()) return 'Nhập số điện thoại của khách.';
    if (!fromDate) return 'Giờ vào chưa đúng định dạng YYYY-MM-DD HH:mm.';
    if (form.quaDem) { if (!/^[0-9]{12}$/.test(form.cccd)) return 'CCCD của khách phải gồm 12 chữ số.'; }
    else if (!toDate) return 'Giờ ra chưa đúng định dạng YYYY-MM-DD HH:mm.';
    else if (toDate < fromDate) return 'Giờ ra phải sau giờ vào.';
    return '';
  }

  async function submit() {
    const invalid = validate();
    if (invalid || !fromDate || !toDate) { setFormError(invalid); return; }
    setSaving(true); setFormError('');
    try {
      await visitorsApi.create({
        fullName: form.fullName.trim(),
        phone: form.phone.trim() || null,
        plateNumber: form.plateNumber.trim() || null,
        apartmentCode: null, // backend lấy căn từ hồ sơ cư dân, không tin thân request
        validFrom: fromDate.toISOString(),
        validTo: toDate.toISOString(),
        note: null,
        quaDem: form.quaDem,
        cccdKhach: form.quaDem ? form.cccd.trim() : null,
      });
      setForm(emptyGuestForm());
      setOpen(false);
      toast('Đã gửi đăng ký khách, chờ ban quản lý duyệt.');
      await reloadGuests();
    } catch (err) { setFormError(errorText(err, 'Không thể đăng ký khách.')); }
    finally { setSaving(false); }
  }

  async function act(id: string, run: () => Promise<unknown>) {
    setBusyId(id);
    try { await run(); }
    catch (err) { toast(errorText(err, 'Không kết nối được máy chủ.'), 'Lỗi'); }
    finally { setBusyId(''); await reloadGuests().catch(() => undefined); }
  }
  // Lý do từ chối nhập trong hộp thoại; bỏ trống thì không gửi.
  function submitReject() {
    const v = rejecting; const reasonText = reason.trim();
    if (!v || !reasonText) return;
    setRejecting(null); setReason('');
    void act(v.id, () => visitorsApi.decide(v.id, { decision: 'TU_CHOI', reason: reasonText }));
  }
  async function cancel(v: Visitor) {
    if (await confirm({ title: `Hủy lượt khách ${v.fullName}?`, message: 'Mã ra vào của khách sẽ không dùng được nữa.', confirmText: 'Hủy lượt khách', danger: true })) void act(v.id, () => visitorsApi.cancel(v.id));
  }
  const openForm = () => { setFormError(''); setOpen(true); };

  if (loading && !data && !error) return <Screen><LoadingState label="Đang tải không gian cư dân…" /></Screen>;

  return <Screen onRefresh={refresh} refreshing={refreshing}>
    {error && <Alert tone="danger" title="Không tải được dữ liệu" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={reload} />}>{error}</Alert>}
    <Text style={text.muted}>Đăng ký khách trước để ban quản lý duyệt; duyệt xong mở QR gửi cho khách. Giao hàng do bảo vệ lập phiếu và xử lý riêng tại chốt.</Text>
    <Button title="Đăng ký khách" icon="add" onPress={openForm} />

    {waiting.length > 0 && <Panel title="Khách đang chờ bạn xác nhận" icon="call-outline">
      <Alert tone="warning">Khách đang đứng ở quầy bảo vệ và nói đến thăm căn của bạn.</Alert>
      {waiting.map(v => <View key={v.id} style={s.row}>
        <Text style={text.strong}>{v.fullName}</Text>
        <Text style={text.muted}>{[v.phone, v.plateNumber].filter(Boolean).join(' · ') || 'Không có SĐT'} · đến {shortDateTime(v.validTo)}</Text>
        <View style={s.actions}>
          <Button title="Cho vào" icon="checkmark-circle-outline" style={s.flex} disabled={busyId === v.id} onPress={() => void act(v.id, () => visitorsApi.decide(v.id, { decision: 'DUYET' }))} />
          <Button title="Từ chối" icon="close" variant="danger" style={s.flex} disabled={busyId === v.id} onPress={() => { setReason(''); setRejecting(v); }} />
        </View>
      </View>)}
    </Panel>}

    <Panel title="Lịch sử khách thăm" icon="people-outline">
      {guests.length ? guests.map(v => {
        const st = guestStatus(v); const usable = v.status === 'HIEU_LUC' && !v.expired;
        const cancellable = v.createdBy === 'CU_DAN' && (v.status === 'CHO_DUYET' || v.status === 'HIEU_LUC') && !v.expired;
        const phu = [v.phone, v.plateNumber].filter(Boolean).join(' · ') + (v.createdBy === 'BAO_VE' ? ' · Vãng lai' : '');
        return <View key={v.id} style={s.row}>
          <View style={s.badges}>
            <Text style={text.strong}>{v.fullName}</Text>
            <Badge tone={st.tone}>{st.label}</Badge>
            {v.quaDem && <Badge tone="primary">Qua đêm · {v.soDem} đêm</Badge>}
          </View>
          <Text style={text.muted}>{timeRangeText(v)}</Text>
          {phu ? <Text style={text.muted}>{phu}</Text> : null}
          {v.status === 'TU_CHOI' && v.rejectReason ? <Text style={s.danger}>Lý do: {v.rejectReason}</Text> : null}
          {!usable && <Text style={[text.muted, s.mono]}>{v.code}</Text>}
          {(usable || cancellable) && <View style={s.actions}>
            {usable && <Button title="Xem QR" icon="qr-code-outline" style={s.flex} onPress={() => setQrId(v.id)} />}
            {cancellable && <Button title="Hủy" variant="ghost" disabled={busyId === v.id} onPress={() => void cancel(v)} />}
          </View>}
        </View>;
      }) : <EmptyState icon="people-outline" title="Chưa có lượt khách thăm nào" description="Đăng ký trước để khách vào cổng nhanh bằng mã QR." action={<Button title="Đăng ký khách" icon="add" onPress={openForm} />} />}
    </Panel>

    {open && <HopThoai title="Đăng ký khách thăm" onClose={() => setOpen(false)}
      footer={<>
        <Button title="Hủy" variant="secondary" style={s.flex} onPress={() => setOpen(false)} />
        <Button title={saving ? 'Đang gửi…' : 'Gửi đăng ký'} style={s.flex} disabled={saving} onPress={() => void submit()} />
      </>}>
      <Field label="Họ tên khách *" maxLength={100} value={form.fullName} onChangeText={fullName => setForm({ ...form, fullName })} placeholder="Ví dụ: Nguyễn Văn A" />
      <Field label="Số điện thoại *" keyboardType="phone-pad" maxLength={20} value={form.phone} onChangeText={phone => setForm({ ...form, phone })} />
      <Field label="Biển số xe" maxLength={20} autoCapitalize="characters" value={form.plateNumber} onChangeText={plateNumber => setForm({ ...form, plateNumber })} placeholder="Không bắt buộc" />
      <Field label="Từ lúc *" value={form.fromLocal} onChangeText={fromLocal => setForm({ ...form, fromLocal })} placeholder="YYYY-MM-DD HH:mm" hint="Định dạng YYYY-MM-DD HH:mm"
        error={form.fromLocal && !fromDate ? 'Sai định dạng, ví dụ 2026-11-03 18:30' : null} />
      <View style={s.switchRow}>
        <Text style={text.body}>Ở qua đêm</Text>
        <Switch value={form.quaDem} onValueChange={quaDem => setForm({ ...form, quaDem })} />
      </View>
      {form.quaDem ? <>
        <Field label="CCCD của khách *" keyboardType="number-pad" maxLength={12} value={form.cccd} onChangeText={t => setForm({ ...form, cccd: t.replace(/\D/g, '') })} placeholder="12 chữ số" />
        <View style={{ gap: 6 }}>
          <Text style={s.label}>Số đêm</Text>
          <Segmented value={String(form.soDem)} options={SO_DEM} onChange={n => setForm({ ...form, soDem: Number(n) })} />
          {toDate && <Text style={text.muted}>Hết hạn: {shortDateTime(toDate.toISOString())}</Text>}
        </View>
      </> : <Field label="Đến lúc *" value={form.toLocal} onChangeText={toLocal => setForm({ ...form, toLocal })} placeholder="YYYY-MM-DD HH:mm" hint="Định dạng YYYY-MM-DD HH:mm"
        error={form.toLocal && !toDate ? 'Sai định dạng, ví dụ 2026-11-03 21:00' : null} />}
      {formError ? <Alert tone="danger">{formError}</Alert> : null}
    </HopThoai>}

    {rejecting && <HopThoai title={`Từ chối khách ${rejecting.fullName}?`} onClose={() => setRejecting(null)}
      footer={<>
        <Button title="Quay lại" variant="secondary" style={s.flex} onPress={() => setRejecting(null)} />
        <Button title="Từ chối" variant="danger" style={s.flex} disabled={!reason.trim()} onPress={submitReject} />
      </>}>
      <Field label="Lý do từ chối *" multiline value={reason} onChangeText={setReason} />
    </HopThoai>}

    {qrVisitor && <GuestQr visitor={qrVisitor} onClose={() => setQrId('')} />}
  </Screen>;
}

const s = StyleSheet.create({
  row: { gap: space.xs, paddingVertical: space.sm, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  badges: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: space.sm },
  actions: { flexDirection: 'row', gap: space.sm, marginTop: space.xs },
  flex: { flex: 1 },
  danger: { fontSize: 13, color: colors.danger },
  mono: { fontFamily: Platform.OS === 'ios' ? 'Menlo' : 'monospace' },
  switchRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  qrBox: { alignItems: 'center', gap: space.md },
  qr: { padding: space.md, backgroundColor: '#fff', borderRadius: 12 },
  code: { fontSize: 22, fontWeight: '700', letterSpacing: 2, color: colors.text },
  center: { textAlign: 'center' },
});
