import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { accessApi, type GateScanResult, type InsideVisitor } from '../../../api/access';
import { visitorsApi, type Visitor } from '../../../api/visitors';
import { ApiError } from '../../../api/client';
import { Alert, Badge, Button, EmptyState, Field, HopThoai, LoadingState, Panel, Screen, Segmented, colors, space, text, usePoll } from '../../../ui';
import { QuetQrCamera } from '../../../features/bao-ve/QuetQrCamera';
import { Verdict } from '../../../features/bao-ve/Verdict';
import { parseLocalInput, toLocalInput } from '../../../features/bao-ve/ngayGio';
import { errorText, notify, timeText, useBaoVe } from '../../../features/bao-ve/shared';

/** Lý do từ ScanService (không dấu) → câu hiển thị. Lý do lạ hiện nguyên văn. */
const LY_DO_QUET: Record<string, string> = {
  'thieu ma': 'Chưa nhập mã',
  'khong tim thay ma': 'Không tìm thấy mã',
  'luot tham da bi huy': 'Lượt thăm đã bị hủy',
  'chua duoc duyet': 'Chưa được duyệt',
  'luot tham da bi tu choi': 'Lượt thăm đã bị từ chối',
  'chua toi gio hen': 'Chưa tới giờ hẹn',
  'ma da het han': 'Mã đã hết hạn',
  'ma da duoc su dung': 'Mã đã được dùng để vào',
  'chua co luot vao': 'Khách chưa có lượt vào',
  'da ghi ra roi': 'Khách đã được ghi ra',
};

function dayRange() {
  const s = new Date(); s.setHours(0, 0, 0, 0);
  const e = new Date(); e.setHours(23, 59, 59, 999);
  return { from: s.toISOString(), to: e.toISOString() };
}
function endOfTodayLocal() {
  const e = new Date(); e.setHours(23, 59, 0, 0);
  return toLocalInput(e);
}
const emptyWalkIn = () => ({ fullName: '', phone: '', apartmentCode: '', plateNumber: '', validToLocal: endOfTodayLocal() });

type KetQua = GateScanResult & { direction: 'IN' | 'OUT'; kind: 'allowed' | 'denied' | 'error'; code: string; at: Date };

export default function KhachTab() {
  const { refreshKey, lamMoi, chiXem, banner } = useBaoVe('khach');
  const [code, setCode] = useState('');
  const [direction, setDirection] = useState<'IN' | 'OUT'>('IN');
  const [result, setResult] = useState<KetQua | null>(null);
  const [scanning, setScanning] = useState(false);
  const [cameraOn, setCameraOn] = useState(false);
  const [cameraReset, setCameraReset] = useState(0);
  const [walkIn, setWalkIn] = useState(emptyWalkIn);
  const [creating, setCreating] = useState(false);
  const [walkIns, setWalkIns] = useState<Visitor[]>([]);
  const [today, setToday] = useState<Visitor[]>([]);
  const [inside, setInside] = useState<InsideVisitor[]>([]);
  const [enteredThisSession, setEnteredThisSession] = useState<Set<string>>(new Set());
  const [enteredCodes, setEnteredCodes] = useState<Set<string>>(new Set());
  const [hidden, setHidden] = useState<Set<string>>(new Set());
  const [busyId, setBusyId] = useState('');
  const [loaded, setLoaded] = useState(false);
  const [loi, setLoi] = useState('');
  const [hoi, setHoi] = useState<{ kind: 'xacNhan' | 'tuChoi'; v: Visitor; note: string; reason: string } | null>(null);

  const loadSeq = useRef(0);
  const load = useCallback(async (quiet = false) => {
    const seq = ++loadSeq.current;
    try {
      const { from, to } = dayRange();
      const [w, t, i, ev] = await Promise.all([
        visitorsApi.listAll({ createdBy: 'BAO_VE', from, to }),
        visitorsApi.listAll({ createdBy: 'CU_DAN', status: 'HIEU_LUC', from, to }),
        accessApi.gateInside(),
        accessApi.events(),
      ]);
      if (seq !== loadSeq.current) return; // đã có lần nạp mới hơn, bỏ kết quả cũ
      setWalkIns(w); setToday(t); setInside(i);
      // events() chỉ trả 100 sự kiện mới nhất; mã vào quá xa được bù bằng enteredThisSession khi quét báo "đã dùng".
      setEnteredCodes(new Set(ev
        .filter(e => e.direction === 'IN' && e.decision === 'ALLOWED' && e.accessMethod === 'GATE_SCAN')
        .map(e => e.identifier.replace(/[\s-]/g, '').toUpperCase())));
      setLoi(''); setLoaded(true);
    } catch (err) { if (!quiet) { setLoi(errorText(err)); setLoaded(true); } }
  }, []);

  useEffect(() => { void load(); }, [load, refreshKey]);
  // Khách vãng lai đứng chờ ở quầy: hỏi lại mỗi 5 giây khi màn đang mở.
  usePoll(5_000, () => void load(true));

  const insideCodes = useMemo(() => new Set(inside.map(v => v.code)), [inside]);
  const pending = walkIns.filter(v => !hidden.has(v.id) && (
    v.status === 'CHO_DUYET'
    || (v.status === 'HIEU_LUC' && !v.expired && !insideCodes.has(v.code) && !enteredCodes.has(v.code) && !enteredThisSession.has(v.code))
    || v.status === 'TU_CHOI'));

  async function scan(rawCode: string, dir: 'IN' | 'OUT') {
    setScanning(true); setResult(null);
    const norm = rawCode.replace(/[\s-]/g, '').toUpperCase();
    try {
      const r = await accessApi.gateScan(rawCode, dir);
      setResult({ ...r, direction: dir, kind: r.allowed ? 'allowed' : 'denied', code: norm, at: new Date() });
      if ((r.allowed && dir === 'IN') || (dir === 'IN' && r.reason === 'ma da duoc su dung')) setEnteredThisSession(s => new Set(s).add(norm));
      await load();
    } catch (err) {
      setCameraReset(n => n + 1);
      setResult({ allowed: false, reason: errorText(err), fullName: null, apartmentCode: null, direction: dir, kind: 'error', code: norm, at: new Date() });
    } finally { setScanning(false); }
  }

  function submitCode() { void scan(code, direction); setCode(''); }

  async function createWalkIn() {
    if (!walkIn.fullName.trim() || !walkIn.apartmentCode.trim()) { notify('Nhập họ tên và căn hộ.', 'error'); return; }
    const validTo = parseLocalInput(walkIn.validToLocal);
    if (!validTo) { notify('Hiệu lực đến phải có dạng YYYY-MM-DD HH:mm.', 'error'); return; }
    setCreating(true);
    try {
      await visitorsApi.create({
        fullName: walkIn.fullName.trim(),
        phone: walkIn.phone.trim() || null,
        plateNumber: walkIn.plateNumber.trim() || null,
        apartmentCode: walkIn.apartmentCode.trim(),
        validFrom: new Date().toISOString(),
        validTo: validTo.toISOString(),
        note: null,
      });
      setWalkIn(emptyWalkIn());
      notify('Đã tạo lượt khách vãng lai. Cư dân căn hộ đã nhận thông báo xác nhận.');
      await load();
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setCreating(false); }
  }

  async function act(v: Visitor, fn: () => Promise<unknown>, ok: string) {
    setBusyId(v.id);
    try { await fn(); notify(ok); }
    catch (err) {
      if (err instanceof ApiError && err.status === 409) notify('Lượt đã được xử lý.', 'error');
      else notify(errorText(err), 'error');
    } finally { setBusyId(''); await load(); }
  }

  /** Hộp thoại hỏi "đã gọi ai" (và lý do từ chối). */
  function guiHoi() {
    if (!hoi) return;
    const note = hoi.note.trim(), reason = hoi.reason.trim();
    if (!note || (hoi.kind === 'tuChoi' && !reason)) return;
    const v = hoi.v;
    setHoi(null);
    if (hoi.kind === 'xacNhan') void act(v, () => visitorsApi.decide(v.id, { decision: 'DUYET', note }), 'Đã ghi nhận xác nhận qua điện thoại.');
    else void act(v, () => visitorsApi.decide(v.id, { decision: 'TU_CHOI', reason, note }), 'Đã ghi nhận cư dân từ chối.');
  }

  const verdictTone = result?.kind === 'allowed' ? 'allow' : result?.kind === 'error' ? 'pending' : 'deny';
  const resultText = result && (result.kind === 'allowed'
    ? (result.direction === 'IN' ? 'CHO VÀO' : 'ĐÃ GHI RA')
    : result.kind === 'error' ? 'LỖI – THỬ LẠI' : 'TỪ CHỐI');

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    {loi ? <Alert tone="danger" title="Không tải được danh sách khách" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>{loi}</Alert> : null}

    <Panel title="Quét mã khách" icon="log-in-outline">
      <Segmented value={direction} onChange={setDirection} options={[{ value: 'IN', label: 'Vào' }, { value: 'OUT', label: 'Ra' }]} />
      <Field label="Mã khách" value={code} onChangeText={setCode} placeholder="Gõ mã 12 ký tự, có hay không có gạch đều được"
        autoCapitalize="characters" autoCorrect={false} returnKeyType="go" onSubmitEditing={submitCode} />
      <View style={s.hang}>
        <Button style={{ flex: 1 }} title="Kiểm tra" icon="checkmark-circle" loading={scanning} disabled={chiXem} onPress={submitCode} />
        <Button style={{ flex: 1 }} variant="secondary" disabled={chiXem} onPress={() => setCameraOn(on => !on)}
          icon={cameraOn ? 'videocam-off' : 'qr-code'} title={cameraOn ? 'Tắt camera' : 'Quét QR'} />
      </View>
      {cameraOn && <QuetQrCamera paused={scanning} direction={direction} resetKey={cameraReset} onCode={qr => void scan(qr, direction)} />}
      {result && <Verdict tone={verdictTone}
        icon={result.kind === 'error' ? 'warning' : undefined}
        title={resultText}
        name={result.kind === 'error' ? result.reason : `${result.fullName ?? 'Không rõ tên'}${result.apartmentCode ? ` · Căn ${result.apartmentCode}` : ''}`}
        meta={result.kind === 'denied' && result.reason ? (LY_DO_QUET[result.reason] ?? result.reason) : undefined}>
        {`Mã ${result.code ? `${result.code.slice(0, 4)}…` : '(trống)'} · ${result.at.toLocaleTimeString('vi-VN')}`}
      </Verdict>}
    </Panel>

    <Panel title="Tạo khách vãng lai" icon="person-add-outline">
      <Field label="Họ tên *" maxLength={100} value={walkIn.fullName} onChangeText={fullName => setWalkIn({ ...walkIn, fullName })} />
      <Field label="Số điện thoại" keyboardType="phone-pad" maxLength={20} value={walkIn.phone} onChangeText={phone => setWalkIn({ ...walkIn, phone })} placeholder="09…" />
      <Field label="Căn hộ *" maxLength={20} autoCapitalize="characters" value={walkIn.apartmentCode} onChangeText={apartmentCode => setWalkIn({ ...walkIn, apartmentCode })} placeholder="A1-101" />
      <Field label="Biển số" maxLength={20} autoCapitalize="characters" value={walkIn.plateNumber} onChangeText={plateNumber => setWalkIn({ ...walkIn, plateNumber })} placeholder="Không bắt buộc" />
      <Field label="Hiệu lực đến *" value={walkIn.validToLocal} onChangeText={validToLocal => setWalkIn({ ...walkIn, validToLocal })} placeholder="YYYY-MM-DD HH:mm" hint="Định dạng YYYY-MM-DD HH:mm" />
      <Button title="Tạo lượt" icon="person-add" loading={creating} disabled={chiXem} onPress={() => void createWalkIn()} />
    </Panel>

    <Panel style={pending.some(v => v.status === 'HIEU_LUC') ? s.gap : undefined} title="Đang chờ cư dân xác nhận" icon="call-outline" actions={<Text style={text.muted}>Tự cập nhật 5 giây</Text>}>
      {!loaded ? <LoadingState />
        : pending.length ? pending.map(v => <View key={v.id} style={s.dong}>
          <Text style={text.strong}>{v.fullName}</Text>
          <Text style={text.muted}>Căn {v.apartmentCode}{v.phone ? ` · ${v.phone}` : ''} · tạo {timeText(v.validFrom)}</Text>
          {v.status === 'TU_CHOI' && <Text style={[text.muted, { color: colors.danger }]}>Từ chối: {v.rejectReason}</Text>}
          {v.status === 'CHO_DUYET' && <>
            <Badge tone="warning">Chờ cư dân</Badge>
            <Button variant="secondary" icon="call" title="Đã xác nhận qua điện thoại" disabled={busyId === v.id || chiXem} onPress={() => setHoi({ kind: 'xacNhan', v, note: '', reason: '' })} />
            <View style={s.hang}>
              <Button style={{ flex: 1 }} variant="danger" icon="close-circle" title="Từ chối hộ" disabled={busyId === v.id || chiXem} onPress={() => setHoi({ kind: 'tuChoi', v, note: '', reason: '' })} />
              <Button style={{ flex: 1 }} variant="ghost" title="Hủy" disabled={busyId === v.id || chiXem} onPress={() => void act(v, () => visitorsApi.cancel(v.id), 'Đã hủy lượt khách.')} />
            </View>
          </>}
          {v.status === 'HIEU_LUC' && <>
            <Badge tone="success">{v.approvalMethod === 'BAO_VE_GOI_DIEN' ? 'Đã xác nhận qua điện thoại' : 'Cư dân đã đồng ý'}</Badge>
            <Button icon="log-in" title="Cho vào" disabled={scanning || chiXem} onPress={() => void scan(v.code, 'IN')} />
          </>}
          {v.status === 'TU_CHOI' && <Button variant="secondary" title="Ẩn" onPress={() => setHidden(h => new Set(h).add(v.id))} />}
        </View>)
        : !loi && <EmptyState icon="people-outline" title="Không có khách vãng lai đang chờ" description="Tạo lượt ở khối trên; cư dân đồng ý xong khách sẽ hiện nút Cho vào." />}
    </Panel>

    <Panel title="Khách đăng ký hôm nay" icon="people-outline">
      {!loaded ? <LoadingState />
        : today.length ? today.map(v => <View key={v.id} style={s.dong}>
          <Text style={text.strong}>{v.fullName}</Text>
          <Text style={text.muted}>Căn {v.apartmentCode} · {timeText(v.validFrom)} – {timeText(v.validTo)}{v.plateNumber ? ` · ${v.plateNumber}` : ''}</Text>
        </View>)
        : !loi && <EmptyState icon="people-outline" title="Hôm nay chưa có khách đăng ký trước" description="Khách do cư dân đăng ký trong ngày sẽ hiện ở đây." />}
    </Panel>

    <Panel title="Đang trong tòa" icon="log-out-outline" actions={<Badge tone="neutral">{inside.length}</Badge>}>
      {!loaded ? <LoadingState />
        : inside.length ? inside.map(v => <View key={v.code} style={[s.dong, s.hang, { alignItems: 'center' }]}>
          <View style={{ flex: 1, gap: 2 }}>
            <View style={s.hang}><Text style={text.strong}>{v.fullName}</Text>{v.quaDem && <Badge tone="primary">Qua đêm</Badge>}</View>
            <Text style={text.muted}>Căn {v.apartmentCode ?? '—'} · vào {timeText(v.enteredAt)}{v.quaDem && v.validTo ? ` · hạn ra ${timeText(v.validTo)}` : ''}</Text>
            {v.overdue && <Text style={[text.muted, { color: colors.warning }]}>Quá giờ, chưa ra</Text>}
          </View>
          <Button variant="secondary" icon="log-out" title="Ghi ra" disabled={scanning || chiXem} onPress={() => void scan(v.code, 'OUT')} />
        </View>)
        : !loi && <EmptyState icon="log-out-outline" title="Không có khách trong tòa" description="Khách quét mã vào sẽ hiện ở đây cho tới khi ghi ra." />}
    </Panel>

    {hoi && <HopThoai title={hoi.kind === 'xacNhan' ? `Xác nhận qua điện thoại — ${hoi.v.fullName}` : `Cư dân từ chối — ${hoi.v.fullName}`}
      onClose={() => setHoi(null)}
      footer={<>
        <Button style={{ flex: 1 }} variant="secondary" title="Hủy" onPress={() => setHoi(null)} />
        <Button style={{ flex: 1 }} variant={hoi.kind === 'xacNhan' ? 'primary' : 'danger'}
          title={hoi.kind === 'xacNhan' ? 'Ghi nhận đồng ý' : 'Ghi nhận từ chối'}
          disabled={!hoi.note.trim() || (hoi.kind === 'tuChoi' && !hoi.reason.trim())} onPress={guiHoi} />
      </>}>
      {hoi.kind === 'tuChoi' && <Field label="Lý do cư dân từ chối *" autoFocus value={hoi.reason} onChangeText={reason => setHoi({ ...hoi, reason })} />}
      <Field label="Đã gọi xác nhận với ai? *" hint="Ví dụ: chị Lan 0905…" value={hoi.note} onChangeText={note => setHoi({ ...hoi, note })} />
    </HopThoai>}
  </Screen>;
}

const s = StyleSheet.create({
  hang: { flexDirection: 'row', gap: space.sm, alignItems: 'center' },
  dong: { borderTopWidth: 1, borderTopColor: colors.border, paddingTop: space.sm, gap: space.xs },
  gap: { borderColor: colors.warning, borderWidth: 2 },
});
