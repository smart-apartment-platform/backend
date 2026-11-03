import { useState } from 'react';
import { Switch, Text, View } from 'react-native';
import { gatesApi, type Gate, type GateCamera, type GateCameraType, type GateDirection } from '../../api/gates';
import type { Door } from '../../api/doors';
import { Alert, Button, ChonMot, Field, HopThoai, Panel, Segmented, space, text } from '../../ui';
import { errorText } from './shared';

/** URL đã che do backend trả: `rtsp://user:***@ip:554/streamX` → tách lại thành các ô. */
const RTSP_GHEP = /^rtsp:\/\/([^:/@]+):(.*)@([^:/@]+)(?::554)?\/(stream[12])$/;

interface FormCamera {
  /** Id camera hiện tại của cổng — gửi lại để backend giữ camera đó. */
  id?: string;
  ten: string;
  /** '' = cổng chưa có camera. */
  loai: GateCameraType | '';
  direction: GateDirection;
  ip: string;
  taiKhoan: string;
  matKhau: string;
  luong: string;
  nhapUrl: boolean;
  urlDayDu: string;
  /** Camera IP đã lưu: để trống mật khẩu = gửi `***`, backend giữ mật khẩu cũ. */
  daCoMatKhau: boolean;
}

function camTuGate(c: GateCamera | null | undefined, laSua: boolean): FormCamera {
  if (!c) return { ten: '', loai: laSua ? '' : 'KIOSK', direction: 'IN', ip: '', taiKhoan: '', matKhau: '', luong: 'stream2', nhapUrl: false, urlDayDu: '', daCoMatKhau: false };
  const tach = c.rtspUrl ? RTSP_GHEP.exec(c.rtspUrl) : null;
  return {
    id: c.id, ten: c.ten, loai: c.loai, direction: c.direction,
    ip: tach?.[3] ?? '', taiKhoan: tach?.[1] ?? '', matKhau: '', luong: tach?.[4] ?? 'stream2',
    nhapUrl: c.loai === 'RTSP' && !tach, urlDayDu: c.rtspUrl ?? '', daCoMatKhau: !!tach,
  };
}

/** Ghép URL RTSP từ form; trả lỗi nếu thiếu thông tin. */
function ghepUrl(d: FormCamera): { url: string } | { loi: string } {
  if (d.nhapUrl) {
    const url = d.urlDayDu.trim();
    if (!/^rtsp:\/\/\S+$/.test(url)) return { loi: 'URL camera phải bắt đầu bằng rtsp:// và không có dấu cách.' };
    return { url };
  }
  const ip = d.ip.trim();
  const user = d.taiKhoan.trim();
  if (!/^[A-Za-z0-9.-]+$/.test(ip) || ip.endsWith('.')) return { loi: 'Nhập địa chỉ IP của camera.' };
  if (!user) return { loi: 'Nhập tài khoản camera.' };
  if (/[:/@]/.test(user)) return { loi: 'Tài khoản camera không được chứa : / @' };
  if (!d.matKhau && !d.daCoMatKhau) return { loi: 'Nhập mật khẩu camera.' };
  if (/[/@]/.test(d.matKhau)) return { loi: 'Mật khẩu có / hoặc @ — dùng "Nhập URL đầy đủ" và mã hóa ký tự đó.' };
  return { url: `rtsp://${user}:${d.matKhau || '***'}@${ip}:554/${d.luong}` };
}

/**
 * Thêm/Sửa một cổng: tên, một bộ cửa và tối đa một camera quét mặt (plan 2026-10-19 cổng ra vào).
 * Chọn "Chưa có camera" khi sửa = gửi camera null, backend xóa camera hiện tại.
 *
 * @param doorsTuDo cửa chưa thuộc cổng nào (chờ duyệt hoặc đang hoạt động) — chọn được cho cổng này.
 * @param doorIdSan mở từ "Tạo cổng với cửa này": chọn sẵn cửa đó.
 */
export function CongForm({ gate, doorsTuDo, doorIdSan, onClose, onSaved }: {
  gate?: Gate; doorsTuDo: Door[]; doorIdSan?: string; onClose: () => void; onSaved: (g: Gate) => void;
}) {
  const laSua = !!gate;
  const [ten, setTen] = useState(gate?.ten ?? '');
  const [doorId, setDoorId] = useState<string>(gate?.door?.id ?? doorIdSan ?? '');
  const [cam, setCam] = useState<FormCamera>(() => camTuGate(gate?.camera, laSua));
  const [dangLuu, setDangLuu] = useState(false);
  const [loi, setLoi] = useState('');
  // Đang lưu thì không cho đóng để khỏi mất phản hồi của lần lưu.
  const dong = () => { if (!dangLuu) onClose(); };

  const cuaChon = [...(gate?.door ? [gate.door] : []), ...doorsTuDo];
  const sua = (p: Partial<FormCamera>) => setCam(cur => ({ ...cur, ...p }));

  async function luu() {
    setLoi('');
    const tenCong = ten.trim();
    if (!tenCong) { setLoi('Nhập tên cổng.'); return; }
    let camera = null;
    if (cam.loai) {
      const tenCam = cam.ten.trim();
      if (!tenCam) { setLoi('Nhập tên camera.'); return; }
      let rtspUrl: string | null = null;
      if (cam.loai === 'RTSP') {
        const kq = ghepUrl(cam);
        if ('loi' in kq) { setLoi(kq.loi); return; }
        rtspUrl = kq.url;
      }
      camera = { ...(cam.id ? { id: cam.id } : {}), ten: tenCam, loai: cam.loai, rtspUrl, direction: cam.direction };
    }
    const body = { ten: tenCong, doorId: doorId || null, camera };
    setDangLuu(true);
    try {
      onSaved(laSua ? await gatesApi.update(gate!.id, body) : await gatesApi.create(body));
    } catch (err) { setLoi(errorText(err)); }
    finally { setDangLuu(false); }
  }

  return <HopThoai title={laSua ? `Sửa cổng "${gate!.ten}"` : 'Thêm cổng'} onClose={dong}
    footer={<>
      <Button style={{ flex: 1 }} title="Hủy" variant="secondary" disabled={dangLuu} onPress={onClose} />
      <Button style={{ flex: 1 }} title={dangLuu ? 'Đang lưu...' : laSua ? 'Lưu thay đổi' : 'Tạo cổng'} icon="save" disabled={dangLuu} onPress={() => void luu()} />
    </>}>
    <Field label="Tên cổng *" maxLength={120} placeholder="VD: Cổng chính" value={ten} onChangeText={setTen}
      hint={laSua ? `Mã cổng ${gate!.ma} giữ nguyên khi đổi tên.` : undefined} />

    <ChonMot label="Bộ cửa" value={doorId} onChange={setDoorId} options={[
      { value: '', label: 'Chưa có bộ cửa' },
      ...cuaChon.map(d => ({ value: d.id, label: `${d.ten?.trim() ? `${d.ten} (${d.deviceId})` : d.deviceId}${d.trangThai === 'CHO_DUYET' ? ' · mới' : ''}${d.trucTuyen ? '' : ' · mất kết nối'}` })),
    ]} />
    <Text style={text.muted}>{cuaChon.length === 0 ? 'Chưa có bộ cửa nào báo về. Cắm điện bộ cửa ESP32 rồi gắn sau.' : 'Cửa được chọn sẽ tự mở khi camera của cổng nhận đúng cư dân.'}</Text>

    <Panel title="Camera quét mặt">
      <ChonMot label="Loại" value={cam.loai} onChange={loai => sua({ loai })} options={[
        { value: '', label: 'Chưa có camera' }, { value: 'KIOSK', label: 'Webcam tại kiosk' }, { value: 'RTSP', label: 'Camera IP' },
      ]} />
      {cam.loai ? <>
        <Field label="Tên *" maxLength={120} placeholder={cam.loai === 'RTSP' ? 'VD: Camera cổng vào' : 'VD: Webcam quầy bảo vệ'} value={cam.ten} onChangeText={t => sua({ ten: t })} />
        <Text style={text.muted}>Chiều</Text>
        <Segmented value={cam.direction} onChange={direction => sua({ direction })} options={[{ value: 'IN', label: 'Vào' }, { value: 'OUT', label: 'Ra' }]} />
      </> : null}

      {!cam.loai && <Text style={text.muted}>Cổng không có camera thì chỉ mở cửa bằng tay.</Text>}
      {cam.loai === 'KIOSK' && <Text style={text.muted}>Mở trang Quét mặt tại cổng trên máy có webcam, chọn cổng này.</Text>}

      {cam.loai === 'RTSP' && <View style={{ gap: space.md }}>
        <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.sm }}>
          <Switch value={cam.nhapUrl} onValueChange={nhapUrl => sua({ nhapUrl })} />
          <Text style={text.body}>Nhập URL đầy đủ (camera hãng khác)</Text>
        </View>
        {cam.nhapUrl
          ? <Field label="URL RTSP *" maxLength={300} autoCapitalize="none" autoCorrect={false} placeholder="rtsp://user:pass@192.168.1.10:554/..." value={cam.urlDayDu} onChangeText={t => sua({ urlDayDu: t })}
            hint={cam.urlDayDu.includes('***') ? 'Giữ nguyên *** để dùng lại mật khẩu cũ.' : undefined} />
          : <>
            <Field label="Địa chỉ IP *" keyboardType="decimal-pad" placeholder="192.168.1.20" value={cam.ip} onChangeText={t => sua({ ip: t })} />
            <Field label="Tài khoản *" autoCapitalize="none" autoCorrect={false} value={cam.taiKhoan} onChangeText={t => sua({ taiKhoan: t })} />
            <Field label={cam.daCoMatKhau ? 'Mật khẩu' : 'Mật khẩu *'} secureTextEntry autoCapitalize="none" placeholder={cam.daCoMatKhau ? 'Để trống = giữ cũ' : ''} value={cam.matKhau} onChangeText={t => sua({ matKhau: t })} />
            <ChonMot label="Luồng" value={cam.luong} onChange={luong => sua({ luong })} options={[
              { value: 'stream2', label: 'stream2 (nhẹ, nên dùng)' }, { value: 'stream1', label: 'stream1 (nét)' },
            ]} />
            <Text style={text.muted}>rtsp://{cam.taiKhoan || 'user'}:***@{cam.ip || 'ip'}:554/{cam.luong}</Text>
          </>}
      </View>}
    </Panel>

    {loi ? <Alert tone="danger">{loi}</Alert> : null}
  </HopThoai>;
}
