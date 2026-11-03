import { useCallback, useEffect, useRef, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { doorsApi, type Door } from '../../../api/doors';
import { gatesApi, type Gate } from '../../../api/gates';
import { quetMatApi, type FaceDecided, type FacePending } from '../../../api/quetMat';
import { API_URL, ApiError } from '../../../api/client';
import { REALTIME_DOOR_STATE, REALTIME_FACE_DECIDED, REALTIME_FACE_PENDING } from '../../../realtime/realtime';
import { useRealtime } from '../../../realtime/useRealtime';
import { AnhTrucTiep } from '../../../components/AnhTrucTiep';
import { useAuth } from '../../../auth/useAuth';
import { useQuyen } from '../../../auth/useQuyen';
import { Alert, Badge, Button, EmptyState, HopThoai, LoadingState, Panel, Screen, colors, radius, space, text } from '../../../ui';
import { CongForm } from '../../../features/bao-ve/CongForm';
import { Verdict } from '../../../features/bao-ve/Verdict';
import { errorText, notify, timeText, useBaoVe } from '../../../features/bao-ve/shared';

/** Backend giữ lượt chờ 120 giây (face.pending-ttl-seconds) — quá hạn thì chốt cũng nhận 404. */
const HAN_CHO_MS = 120_000;
/** Đã gửi lệnh mở mà chưa thấy door.state báo mở khóa sau ngần này thì thôi chờ. */
const CHO_LENH_MS = 10_000;

function conHan(p: FacePending, now = Date.now()) {
  const t = Date.parse(p.taoLuc);
  return Number.isNaN(t) || now - t < HAN_CHO_MS;
}
function tenCua(d: Door) { return d.ten?.trim() || d.deviceId; }

function ChamTrucTuyen({ on }: { on: boolean }) {
  return <View style={s.cham}>
    <View style={[s.dot, { backgroundColor: on ? colors.success : colors.danger }]} />
    <Text style={[text.muted, { color: on ? colors.success : colors.danger }]}>{on ? 'Trực tuyến' : 'Mất kết nối'}</Text>
  </View>;
}

/**
 * Cửa không tạo bằng tay: ESP32 tự báo về qua MQTT rồi nằm ở "Thiết bị cửa chưa gắn cổng".
 * App trỏ máy chủ bằng localhost thì không đoán được IP LAN — khi đó nói rõ phải dùng IP LAN.
 */
function HuongDanKetNoi({ soThietBi }: { soThietBi: number }) {
  const host = /^[a-z]+:\/\/([^/:?#]+)/i.exec(API_URL)?.[1] ?? '';
  const laLocal = host === 'localhost' || host === '127.0.0.1';
  return <View style={s.card}>
    <Text style={text.strong}>Kết nối một bộ cửa mới (ESP32)</Text>
    <Text style={text.body}>1. Cắm điện bộ cửa đã nạp firmware door-esp32.</Text>
    <Text style={text.body}>2. Dùng điện thoại kết nối WiFi <Text style={{ fontWeight: '700' }}>SRP-Door-Setup</Text>, trang cấu hình tự mở. Nhập:</Text>
    <Text style={text.muted}>• WiFi của tòa nhà (băng tần 2.4GHz) và mật khẩu</Text>
    <Text style={text.muted}>• Địa chỉ máy chủ: <Text style={{ fontWeight: '700' }}>{laLocal ? 'IP LAN của máy chạy hệ thống (vd 192.168.1.10), không dùng localhost' : host}</Text></Text>
    <Text style={text.muted}>• Mật khẩu thiết bị: quản trị cung cấp (biến MQTT_DOOR_PASSWORD)</Text>
    <Text style={text.body}>3. Trong vài giây, thiết bị hiện ở mục này với mã ESP32-xxxxxx. Bấm <Text style={{ fontWeight: '700' }}>Mở thử</Text> để chắc đúng cửa.</Text>
    <Text style={text.body}>4. Bấm <Text style={{ fontWeight: '700' }}>Tạo cổng với cửa này</Text>, đặt tên cổng và chọn camera quét mặt.</Text>
    <Text style={[text.muted, soThietBi > 0 && { color: colors.success }]}>
      {soThietBi > 0 ? `Có ${soThietBi} thiết bị đang chờ gắn cổng.` : 'Đang chờ thiết bị kết nối…'}
    </Text>
  </View>;
}

type Form = { gate?: Gate; doorIdSan?: string };

/**
 * Cổng ra vào (plan 2026-10-19 cổng ra vào): lượt quét chờ bảo vệ chốt, các cổng (bộ cửa +
 * camera quét mặt) và thiết bị cửa chưa gắn cổng. Trạng thái cửa chỉ đổi theo WS `door.state`
 * — response của lệnh mở chỉ nghĩa là lệnh đã gửi.
 */
export default function CuaTab() {
  const { refreshKey, lamMoi, ngoaiCa, banner } = useBaoVe('cua');
  const { co } = useQuyen();
  const roles = useAuth().user?.roles ?? [];
  // Chốt lượt quét mặt là việc của bảo vệ (ADMIN gồm cả SECURITY); không thuộc quyền nào cấp thêm.
  const baoVe = roles.includes('SECURITY') || roles.includes('ADMIN');
  // Quản lý được cấp DOOR_CONTROL/CAMERA_MANAGE: chỉ hiện nút của quyền mình có, không bị khóa theo ca.
  const coMoCua = co('DOOR_CONTROL');
  const coSuaCong = co('CAMERA_MANAGE');
  const khoaMo = ngoaiCa || !coMoCua;
  const khoaSua = ngoaiCa || !coSuaCong;
  const khoaChot = ngoaiCa || !baoVe;
  const [gates, setGates] = useState<Gate[]>([]);
  const [doors, setDoors] = useState<Door[]>([]);
  const [pending, setPending] = useState<FacePending[]>([]);
  const [daTai, setDaTai] = useState(false);
  const [loiTaiCong, setLoiTaiCong] = useState(false);
  const [busy, setBusy] = useState<string | null>(null);
  const [choMo, setChoMo] = useState<Set<string>>(new Set());
  const [form, setForm] = useState<Form | null>(null);
  const [xoa, setXoa] = useState<Gate | null>(null);
  const [loiXoa, setLoiXoa] = useState('');
  const [moHuongDan, setMoHuongDan] = useState(false);
  const hen = useRef(new Set<ReturnType<typeof setTimeout>>());
  useEffect(() => () => hen.current.forEach(clearTimeout), []);

  const load = useCallback(async () => {
    // Không gọi API ngoài quyền: /doors cần DOOR_CONTROL, lượt quét chờ chỉ bảo vệ.
    const [g, d, p] = await Promise.allSettled([
      gatesApi.list(),
      coMoCua ? doorsApi.list() : Promise.resolve<Door[]>([]),
      baoVe ? quetMatApi.pending() : Promise.resolve<FacePending[]>([]),
    ]);
    if (g.status === 'fulfilled') setGates(g.value);
    setLoiTaiCong(g.status === 'rejected');
    if (d.status === 'fulfilled') setDoors(d.value);
    if (p.status === 'fulfilled') setPending(p.value.filter(x => conHan(x)));
    const loi = [g, d, p].find(r => r.status === 'rejected');
    if (loi) notify(errorText(loi.reason), 'error');
    setDaTai(true);
  }, [coMoCua, baoVe]);

  // eslint-disable-next-line react-hooks/exhaustive-deps -- nạp lại theo refreshKey
  useEffect(() => { void load(); }, [refreshKey]);

  // Gỡ lượt chờ đã quá hạn dù không có bản tin face.decided nào tới.
  useEffect(() => {
    const t = setInterval(() => setPending(cur => {
      const con = cur.filter(x => conHan(x));
      return con.length === cur.length ? cur : con;
    }), 5_000);
    return () => clearInterval(t);
  }, []);

  useRealtime(REALTIME_DOOR_STATE, (data) => {
    const d = data as Door;
    setDoors(cur => cur.some(x => x.id === d.id) ? cur.map(x => x.id === d.id ? d : x) : [...cur, d]);
    setGates(cur => cur.map(g => g.door?.id === d.id ? { ...g, door: d } : g));
    if (d.dangKhoa === false) boCho(d.id);
  }, () => void load());
  useRealtime(REALTIME_FACE_PENDING, (data) => {
    const p = data as FacePending;
    if (!baoVe || !conHan(p)) return;
    setPending(cur => cur.some(x => x.pendingId === p.pendingId) ? cur : [p, ...cur]);
  });
  useRealtime(REALTIME_FACE_DECIDED, (data) => {
    const { pendingId } = data as FaceDecided;
    setPending(cur => cur.filter(x => x.pendingId !== pendingId));
  });

  function boCho(id: string) {
    setChoMo(cur => { if (!cur.has(id)) return cur; const n = new Set(cur); n.delete(id); return n; });
  }

  async function chot(p: FacePending, allow: boolean) {
    setBusy(p.pendingId);
    try {
      await quetMatApi.confirm(p.pendingId, allow);
      setPending(cur => cur.filter(x => x.pendingId !== p.pendingId));
      notify(allow ? 'Đã cho vào và ghi nhật ký.' : 'Đã chặn và ghi nhật ký.');
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setPending(cur => cur.filter(x => x.pendingId !== p.pendingId));
        notify('Lượt này đã được chốt hoặc đã hết hạn.', 'error');
      } else notify(errorText(err), 'error');
    } finally { setBusy(null); }
  }

  function guiLenhMo(id: string) {
    setChoMo(cur => new Set(cur).add(id));
    const t = setTimeout(() => { hen.current.delete(t); boCho(id); }, CHO_LENH_MS);
    hen.current.add(t);
  }

  /** Bảo vệ bấm là mở — không hỏi lại. Nhật ký vẫn ghi người bấm (MANUAL_OPEN). */
  async function moCua(d: Door, lyDo: string, thongBao: string) {
    setBusy(d.id);
    try {
      await doorsApi.open(d.id, lyDo);
      guiLenhMo(d.id);
      notify(thongBao);
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setBusy(null); }
  }

  async function kichHoatLai(d: Door) {
    setBusy(d.id);
    try {
      const moi = await doorsApi.update(d.id, d.ten, 'HOAT_DONG');
      setDoors(cur => cur.map(x => x.id === moi.id ? moi : x));
      setGates(cur => cur.map(g => g.door?.id === moi.id ? { ...g, door: moi } : g));
      notify(`Đã kích hoạt lại cửa "${tenCua(d)}".`);
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setBusy(null); }
  }

  function daLuu(g: Gate) {
    const laMoi = !gates.some(x => x.id === g.id);
    setForm(null);
    notify(laMoi ? `Đã tạo cổng "${g.ten}".` : `Đã lưu cổng "${g.ten}".`);
    // Cửa vừa gắn đã được duyệt và đổi tên ở backend — nạp lại để danh sách thiết bị khớp.
    void load();
  }

  async function xacNhanXoa() {
    if (!xoa) return;
    setBusy(xoa.id);
    setLoiXoa('');
    try {
      await gatesApi.remove(xoa.id);
      setGates(cur => cur.filter(x => x.id !== xoa.id));
      notify(`Đã xóa cổng "${xoa.ten}".`);
      setXoa(null);
      void load();
    } catch (err) { setLoiXoa(errorText(err)); }
    finally { setBusy(null); }
  }

  const daGan = new Set(gates.flatMap(g => g.door ? [g.door.id] : []));
  // Chưa tải được cổng thì không biết cửa nào đã gắn — đừng liệt kê nhầm.
  const tuDo = loiTaiCong ? [] : doors.filter(d => d.trangThai !== 'VO_HIEU' && !daGan.has(d.id))
    .sort((a, b) => (a.trangThai === 'CHO_DUYET' ? 0 : 1) - (b.trangThai === 'CHO_DUYET' ? 0 : 1) || tenCua(a).localeCompare(tenCua(b), 'vi'));

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    {pending.length > 0 && <Panel style={s.gap} title={`Chờ bảo vệ chốt (${pending.length})`} icon="scan-outline">
      <Text style={text.muted}>Máy chưa đủ chắc chắn. Nhìn ảnh camera rồi chốt trong 2 phút.</Text>
      {pending.map(p => {
        const daChuyenDi = p.residentStatus === 'MOVED_OUT';
        return <View key={p.pendingId} style={{ gap: space.sm }}>
          <AnhTrucTiep cameraId={p.cameraId} height={170} />
          <Verdict tone={daChuyenDi ? 'deny' : 'pending'}
            title={daChuyenDi ? 'ĐÃ CHUYỂN ĐI' : 'CHỜ CHỐT'}
            name={p.subjectName ?? 'Không rõ tên'}
            meta={`${p.apartmentCode ? `Căn hộ ${p.apartmentCode}` : 'Chưa rõ căn hộ'} · Thật: ${(p.liveness * 100).toFixed(0)}%`}
            score={p.similarity}
            actions={<>
              <Button style={{ flex: 1 }} title="Cho vào" icon="checkmark" disabled={busy === p.pendingId || khoaChot} onPress={() => void chot(p, true)} />
              <Button style={{ flex: 1 }} title="Chặn" icon="close" variant="danger" disabled={busy === p.pendingId || khoaChot} onPress={() => void chot(p, false)} />
            </>}>
            {`${p.cameraName ?? 'Camera'}${p.gate ? ` · ${p.gate}` : ''}${p.direction ? ` · ${p.direction === 'OUT' ? 'Ra' : 'Vào'}` : ''} · ${timeText(p.taoLuc)}`}
          </Verdict>
        </View>;
      })}
    </Panel>}

    <Panel title="Các cổng" icon="enter-outline" actions={coSuaCong && <Button title="Thêm cổng" icon="add" disabled={loiTaiCong || khoaSua} onPress={() => setForm({})} />}>
      <Text style={text.muted}>Mỗi cổng gồm một bộ cửa và một camera quét mặt. Camera nhận đúng cư dân thì cửa của cổng tự mở.</Text>
      {!daTai ? <LoadingState />
        : loiTaiCong ? <Alert tone="danger" title="Không tải được danh sách cổng" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>Kiểm tra kết nối rồi thử lại.</Alert>
        : gates.length === 0 ? <EmptyState icon="enter-outline" title="Chưa có cổng nào" description="Tạo cổng rồi gắn bộ cửa và camera quét mặt." action={coSuaCong && <Button title="Thêm cổng" icon="add" disabled={khoaSua} onPress={() => setForm({})} />} />
        : gates.map(g => {
          const d = g.door;
          const c = g.camera;
          const dangMo = d?.dangKhoa === false;
          const voHieu = d?.trangThai === 'VO_HIEU';
          return <View key={g.id} style={s.card}>
            <View style={s.hang}>
              <Text style={[text.strong, { flex: 1 }]}>{g.ten} <Text style={text.muted}>{g.ma}</Text></Text>
              {d && (voHieu ? <Badge tone="danger">Cửa đã vô hiệu</Badge> : <ChamTrucTuyen on={d.trucTuyen} />)}
            </View>

            {c?.loai === 'RTSP' && <AnhTrucTiep cameraId={c.id} />}

            {d ? <View style={s.hangWrap}>
              <View style={s.cham}>
                <Ionicons name={dangMo ? 'lock-open' : 'lock-closed'} size={16} color={dangMo ? colors.warning : colors.textSecondary} />
                <Text style={[text.muted, dangMo && { color: colors.warning, fontWeight: '700' }]}>{d.dangKhoa === null ? 'Chưa rõ khóa' : dangMo ? 'Đang mở' : 'Đang khóa'}</Text>
              </View>
              {d.cuaDangMo !== null && <Text style={text.muted}>{d.cuaDangMo ? 'Cánh cửa mở' : 'Cánh cửa đóng'}</Text>}
              <Text style={text.muted}>{d.deviceId}</Text>
            </View> : <Text style={text.muted}>Chưa có bộ cửa — chỉ ghi nhật ký, không tự mở.</Text>}

            {!c
              ? <Text style={text.muted}>Chưa có camera quét mặt.</Text>
              : <View style={s.cham}>
                <Ionicons name={c.loai === 'RTSP' ? 'videocam-outline' : 'camera-outline'} size={16} color={colors.textSecondary} />
                <Text style={[text.muted, { flexShrink: 1 }]} numberOfLines={1}>
                  <Text style={{ color: colors.primary }}>{c.ten}</Text> · {c.loai === 'RTSP' ? 'Camera IP' : 'Webcam'} · {c.direction === 'OUT' ? 'Ra' : 'Vào'}
                </Text>
                {c.loai === 'RTSP' && <View style={[s.dot, { backgroundColor: c.trucTuyen ? colors.success : colors.danger }]} accessibilityLabel={c.trucTuyen ? 'Đang nhận hình' : 'Không nhận được hình'} />}
              </View>}

            <View style={s.hangWrap}>
              {coMoCua && d && !voHieu && <Button style={{ flexGrow: 1 }} title={choMo.has(d.id) ? 'Đã gửi lệnh...' : 'Mở cửa'} icon="lock-open"
                disabled={busy === d.id || choMo.has(d.id) || !d.trucTuyen || khoaMo}
                onPress={() => void moCua(d, 'Bảo vệ mở tay', `Đã gửi lệnh mở cửa "${g.ten}".`)} />}
              {coMoCua && d && voHieu && <Button style={{ flexGrow: 1 }} variant="secondary" title="Kích hoạt lại cửa" disabled={busy === d.id || khoaMo} onPress={() => void kichHoatLai(d)} />}
              {coSuaCong && <>
                <Button variant="secondary" title="Sửa" icon="pencil" disabled={khoaSua} onPress={() => setForm({ gate: g })} />
                <Button variant="secondary" title="Xóa" icon="trash" disabled={khoaSua} onPress={() => { setXoa(g); setLoiXoa(''); }} />
              </>}
            </View>
          </View>;
        })}
    </Panel>

    {coMoCua && <Panel title="Thiết bị cửa chưa gắn cổng" icon="hardware-chip-outline">
      <Text style={text.muted}>Bộ cửa ESP32 tự báo về đây. Bấm Mở thử để chắc đúng cửa, rồi tạo cổng với cửa đó.</Text>
      <Button variant="secondary" title="Cách kết nối bộ cửa" icon={moHuongDan ? 'chevron-up' : 'chevron-down'} onPress={() => setMoHuongDan(v => !v)} />
      {moHuongDan && <HuongDanKetNoi soThietBi={tuDo.length} />}
      {!daTai ? <LoadingState />
        : tuDo.length === 0 ? (!loiTaiCong && <EmptyState icon="hardware-chip-outline" title="Không có thiết bị nào đang chờ" description="Cắm điện bộ cửa ESP32 đã cấu hình WiFi, thiết bị sẽ tự hiện ở đây." />)
        : tuDo.map(d => <View key={d.id} style={s.card}>
          <View style={s.hang}>
            <Text style={[text.strong, { flex: 1 }]}>{d.deviceId}</Text>
            <ChamTrucTuyen on={d.trucTuyen} />
          </View>
          <Text style={text.muted}>
            {[d.trangThai === 'CHO_DUYET' ? 'Mới báo về' : d.ten?.trim() ? `Tên cũ: ${d.ten}` : 'Đã duyệt', d.ip, d.firmware && `FW ${d.firmware}`].filter(Boolean).join(' · ')}
          </Text>
          <View style={s.hangWrap}>
            <Button style={{ flexGrow: 1 }} variant="secondary" icon="lock-open" title={choMo.has(d.id) ? 'Đã gửi lệnh...' : 'Mở thử'}
              disabled={busy === d.id || !d.trucTuyen || khoaMo}
              onPress={() => void moCua(d, 'Mở thử trước khi gắn cổng', `Đã gửi lệnh mở thử tới ${d.deviceId}. Xem cửa có nhả khóa không.`)} />
            {coSuaCong && <Button style={{ flexGrow: 1 }} icon="add" title="Tạo cổng với cửa này" disabled={khoaSua} onPress={() => setForm({ doorIdSan: d.id })} />}
          </View>
        </View>)}
    </Panel>}

    {form && <CongForm gate={form.gate} doorIdSan={form.doorIdSan} doorsTuDo={tuDo} onClose={() => setForm(null)} onSaved={daLuu} />}

    {xoa && <HopThoai title={`Xóa cổng "${xoa.ten}"?`} onClose={() => setXoa(null)}
      footer={<>
        <Button style={{ flex: 1 }} variant="secondary" title="Hủy" onPress={() => setXoa(null)} />
        <Button style={{ flex: 1 }} variant="danger" icon="trash" title="Xóa cổng" disabled={busy === xoa.id || khoaSua} onPress={() => void xacNhanXoa()} />
      </>}>
      <Text style={text.body}>
        {xoa.camera ? `Camera "${xoa.camera.ten}" của cổng bị xóa theo. ` : ''}
        {xoa.door ? 'Bộ cửa giữ nguyên, chuyển về mục Thiết bị cửa chưa gắn cổng.' : 'Nhật ký cũ vẫn giữ.'}
      </Text>
      {loiXoa ? <Alert tone="danger">{loiXoa}</Alert> : null}
    </HopThoai>}
  </Screen>;
}

const s = StyleSheet.create({
  gap: { borderColor: colors.warning, borderWidth: 2 },
  card: { borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.md, gap: space.sm },
  hang: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  hangWrap: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: space.sm },
  cham: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  dot: { width: 8, height: 8, borderRadius: 4 },
});
