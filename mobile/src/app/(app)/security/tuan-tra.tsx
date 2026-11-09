import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import * as ImagePicker from 'expo-image-picker';
import { patrolGuardApi, type CaHienTai, type DiemChecklist } from '../../../api/patrol';
import { filesApi, type TepChon } from '../../../api/files';
import { Alert, AnhXacThuc, Badge, Button, EmptyState, Field, LoadingState, Panel, Screen, colors, radius, space, text, toast } from '../../../ui';
import { BaoCaoPanel } from '../../../features/tuan-tra/BaoCaoPanel';
import { gio, loiCua } from '../../../features/tuan-tra/chung';
import { nhanCa } from '../../../features/tuan-tra/tuan';
import { BanGiaoKhoi } from '../../../features/bao-ve/BanGiaoKhoi';
import { useBaoVe } from '../../../features/bao-ve/shared';

/** Checklist tuần tra của ca hiện tại. Ngoài ca: chỉ xem (backend cũng chặn ghi — Q2). */
export default function TuanTraTab() {
  const { banner } = useBaoVe('tuan-tra');
  const [ca, setCa] = useState<CaHienTai | null>(null);
  const [loi, setLoi] = useState<string | null>(null);
  const [moVanDe, setMoVanDe] = useState<string | null>(null);
  const [ghiChu, setGhiChu] = useState('');
  const [anh, setAnh] = useState<TepChon | null>(null);
  const [dangGui, setDangGui] = useState(false);
  const [lamMoi, setLamMoi] = useState(0);

  const tai = useCallback(async () => {
    try { setCa(await patrolGuardApi.current()); setLoi(null); } catch (e) { setLoi(loiCua(e)); }
  }, []);
  useEffect(() => { void tai(); }, [tai]);

  /** Thay `<input type="file" capture>` của web: chụp ảnh, không có quyền camera thì chọn từ thư viện. */
  async function chupAnh() {
    const quyen = await ImagePicker.requestCameraPermissionsAsync();
    const kq = quyen.granted
      ? await ImagePicker.launchCameraAsync({ mediaTypes: ['images'] })
      : await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'] });
    if (kq.canceled || !kq.assets.length) return;
    const a = kq.assets[0];
    setAnh({ uri: a.uri, name: a.fileName ?? a.uri.split('/').pop() ?? 'anh.jpg', type: a.mimeType ?? 'image/jpeg', size: a.fileSize });
  }

  const danhDau = async (d: DiemChecklist, trangThai: 'OK' | 'VAN_DE') => {
    if (!ca?.phanCong) return;
    setDangGui(true);
    try {
      let anhUrl: string | null = null;
      if (trangThai === 'VAN_DE') {
        if (!ghiChu.trim() || !anh) { toast('Có vấn đề thì phải ghi chú và chụp ảnh.'); return; }
        anhUrl = await filesApi.upload(anh);
      }
      await patrolGuardApi.mark(ca.phanCong.id, d.diemId, { trangThai, ghiChu: trangThai === 'VAN_DE' ? ghiChu.trim() : null, anhUrl });
      setMoVanDe(null); setGhiChu(''); setAnh(null);
      toast(trangThai === 'OK' ? `Đã ghi nhận "${d.ten}" OK.` : `Đã gửi báo cáo vấn đề tại "${d.ten}".`);
      await tai();
      setLamMoi(n => n + 1);
    } catch (e) { toast(loiCua(e), 'Lỗi'); } finally { setDangGui(false); }
  };

  const nutThuLai = <Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void tai()} />;
  const keoLamMoi = () => { void tai(); setLamMoi(n => n + 1); };

  if (!ca) {
    return <Screen onRefresh={keoLamMoi} refreshing={false}>
      {banner}
      {loi
        ? <Alert tone="danger" title="Không tải được ca tuần tra" action={nutThuLai}>{loi}</Alert>
        : <LoadingState label="Đang tải ca tuần tra…" />}
    </Screen>;
  }
  const pc = ca.phanCong;
  const chiXem = !ca.dangTrongCa || ca.daBanGiao;
  const phanTram = ca.tongDiem ? Math.round((ca.daKiemTra / ca.tongDiem) * 100) : 0;
  const caSapToi = !!ca.batDau && new Date(ca.batDau) > new Date();
  // Lý do nút ghi bị khóa — hiện ở nhãn khóa.
  const lyDoKhoa = !ca.dangTrongCa
    ? (caSapToi ? 'Ca sắp tới — chỉ xem' : 'Ngoài ca trực — chỉ xem')
    : ca.daBanGiao ? 'Ca đã bàn giao — kết quả tuần tra đã khóa' : undefined;

  return (
    <Screen onRefresh={keoLamMoi} refreshing={false}>
      {banner}
      {loi ? <Alert tone="danger" title="Không cập nhật được ca tuần tra" action={nutThuLai}>{loi}</Alert> : null}

      <Panel title="Tuần tra" icon="walk-outline"
        actions={pc && <Text style={text.strong}>{ca.daKiemTra}/{ca.tongDiem} điểm</Text>}>
        <BanGiaoKhoi ca={ca} onDoi={() => { void tai(); setLamMoi(n => n + 1); }} />
        {!pc ? (
          <EmptyState icon="walk-outline" title="Không có ca trực" description="Bạn không có ca trực nào hôm nay hoặc trong 7 ngày tới." />
        ) : (
          <>
            <View style={{ gap: space.sm }}>
              <Text style={text.body}><Text style={{ fontWeight: '700' }}>{pc.khuVucTen}</Text> · {nhanCa(pc.caTrucTen)} · {gio(ca.batDau)} – {gio(ca.ketThuc)}</Text>
              {!ca.dangTrongCa && <Badge tone="warning">{lyDoKhoa}</Badge>}
              <View style={s.thanh} accessibilityRole="progressbar" accessibilityLabel="Tiến độ tuần tra" accessibilityValue={{ min: 0, max: 100, now: phanTram }}>
                <View style={[s.daChay, { width: `${phanTram}%` }]} />
              </View>
            </View>
            {ca.daBanGiao && <Alert tone="info" title="Ca đã bàn giao">Kết quả tuần tra đã khóa.</Alert>}
            {ca.diem.length === 0 && <EmptyState icon="checkmark-circle-outline" title="Khu vực chưa có điểm kiểm tra" description="Báo quản lý thêm điểm kiểm tra cho khu vực này." />}
            {ca.diem.map(d => (
              <View key={d.diemId} style={[s.diem, d.trangThai === 'OK' && s.ok, d.trangThai === 'VAN_DE' && s.vanDe, !d.dangDung && { opacity: 0.5 }]}>
                <Text style={text.strong}>{d.thuTu + 1}. {d.ten}</Text>
                {d.huongDan ? <Text style={text.muted}>{d.huongDan}</Text> : null}
                <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: space.sm }}>
                  {d.trangThai === 'OK' && <Badge tone="success">OK · {gio(d.kiemTraLuc)}</Badge>}
                  {d.trangThai === 'VAN_DE' && <Badge tone="warning">Có vấn đề · {gio(d.kiemTraLuc)}</Badge>}
                  {!d.dangDung && <Badge tone="neutral">Điểm đã tắt</Badge>}
                </View>
                {d.trangThai === 'VAN_DE' && (d.anhUrl || d.ghiChu) && (
                  <View style={{ flexDirection: 'row', gap: space.sm, alignItems: 'flex-start' }}>
                    {d.anhUrl ? <AnhXacThuc src={d.anhUrl} style={s.anh} /> : null}
                    <Text style={[text.body, { flex: 1 }]}>{d.ghiChu}</Text>
                  </View>
                )}
                {d.dangDung && (
                  <View style={{ flexDirection: 'row', gap: space.sm }}>
                    <Button style={{ flex: 1 }} title="OK" icon="checkmark-circle" disabled={chiXem || dangGui} onPress={() => void danhDau(d, 'OK')} />
                    <Button style={{ flex: 1 }} title="Có vấn đề" icon="warning" variant="secondary" disabled={chiXem || dangGui}
                      onPress={() => { setMoVanDe(moVanDe === d.diemId ? null : d.diemId); setGhiChu(''); setAnh(null); }} />
                  </View>
                )}
                {moVanDe === d.diemId && !chiXem && (
                  <View style={{ gap: space.sm }}>
                    <Field label="Mô tả vấn đề *" multiline placeholder="Mô tả vấn đề (bắt buộc)" value={ghiChu} onChangeText={setGhiChu} />
                    <Button variant="secondary" icon="camera" title={anh ? anh.name : 'Chụp / chọn ảnh (bắt buộc)'} onPress={() => void chupAnh()} />
                    <Button icon="send" title={dangGui ? 'Đang gửi…' : 'Gửi báo cáo vấn đề'}
                      disabled={dangGui || !ghiChu.trim() || !anh} onPress={() => void danhDau(d, 'VAN_DE')} />
                  </View>
                )}
              </View>
            ))}
          </>
        )}
      </Panel>

      <Text style={text.h2}>Báo cáo của tôi</Text>
      <BaoCaoPanel coLoc={false} lamMoi={lamMoi} />
    </Screen>
  );
}

const s = StyleSheet.create({
  thanh: { height: 8, borderRadius: 4, backgroundColor: '#eef1f5', overflow: 'hidden' },
  daChay: { height: 8, backgroundColor: colors.success },
  diem: { borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.md, gap: space.sm },
  ok: { borderLeftWidth: 4, borderLeftColor: colors.success },
  vanDe: { borderLeftWidth: 4, borderLeftColor: colors.warning },
  anh: { width: 96, height: 96, borderRadius: radius.sm, backgroundColor: colors.bg },
});
