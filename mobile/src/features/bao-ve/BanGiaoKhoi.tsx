import { useCallback, useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { patrolHandoverApi, type BanGiaoCuaToi, type CaHienTai } from '../../api/patrol';
import { Alert, Button, Field, Panel, colors, space, text, toast } from '../../ui';
import { BanGiaoChiTiet } from '../tuan-tra/BanGiaoChiTiet';
import { loiCua } from '../tuan-tra/chung';
import { nhanCa } from '../tuan-tra/tuan';

/** Biên bản chờ mình nhận (đầu ca) và nút bàn giao ca của mình (cuối ca). */
export function BanGiaoKhoi({ ca, onDoi }: { ca: CaHienTai; onDoi: () => void }) {
  const [bg, setBg] = useState<BanGiaoCuaToi | null>(null);
  const [loi, setLoi] = useState<string | null>(null);
  const [moForm, setMoForm] = useState(false);
  const [ghiChu, setGhiChu] = useState('');
  const [dangGui, setDangGui] = useState(false);

  const tai = useCallback(async () => {
    try { setBg(await patrolHandoverApi.mine()); setLoi(null); } catch (e) { setLoi(loiCua(e)); }
  }, []);
  useEffect(() => {
    void tai();
    const t = setInterval(() => { void tai(); }, 60_000);
    return () => clearInterval(t);
  }, [tai]);

  const lam = async (viec: () => Promise<unknown>, xong: string) => {
    setDangGui(true);
    try { await viec(); toast(xong); await tai(); onDoi(); } catch (e) { toast(loiCua(e), 'Lỗi'); } finally { setDangGui(false); }
  };

  const nutThuLai = <Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void tai()} />;

  if (!bg) return loi ? <Alert tone="danger" title="Không tải được biên bản bàn giao" action={nutThuLai}>{loi}</Alert> : null;
  const pc = ca.phanCong;
  const cuaCaNay = pc ? bg.daGiao.find(b => b.phanCongGiaoId === pc.id) : undefined;
  // Không có gì để hiện thì không chiếm chỗ trong trang.
  if (!loi && bg.choNhan.length === 0 && !(pc && (cuaCaNay || ca.dangTrongCa))) return null;

  return (
    <View style={{ gap: space.md }}>
      {loi ? <Alert tone="danger" title="Không cập nhật được biên bản bàn giao" action={nutThuLai}>{loi}</Alert> : null}
      {bg.choNhan.map(b => (
        <Panel key={b.id} style={{ borderColor: colors.warning }} title="Biên bản bàn giao chờ bạn nhận" icon="swap-horizontal">
          <BanGiaoChiTiet bg={b} />
          {!b.coTheNhan && <Text style={text.muted}>Xác nhận được khi vào ca</Text>}
          <Button title="Đã nhận" icon="checkmark-circle" disabled={dangGui || !b.coTheNhan}
            onPress={() => void lam(() => patrolHandoverApi.receive(b.id), 'Đã nhận bàn giao ca.')} />
        </Panel>
      ))}
      {pc && cuaCaNay && (
        cuaCaNay.nguoiNhan
          ? <Alert tone="success" title="Đã bàn giao">{cuaCaNay.nguoiNhan} đã nhận.</Alert>
          : <Alert tone="info" title="Đã bàn giao">{cuaCaNay.nhanCaTruc ? `Chờ ${nhanCa(cuaCaNay.nhanCaTruc)} nhận.` : 'Không có ca sau, chờ quản lý xem.'}</Alert>
      )}
      {pc && !cuaCaNay && ca.dangTrongCa && (
        !moForm
          ? <Button title="Bàn giao ca" icon="swap-horizontal" variant="secondary" onPress={() => setMoForm(true)} />
          : <Panel title="Bàn giao ca" icon="swap-horizontal">
              <Text style={text.muted}>Biên bản tự gom tiến độ tuần tra ({ca.daKiemTra}/{ca.tongDiem} điểm), các điểm có vấn đề và sự cố đang mở.</Text>
              <Field label="Ghi chú cho ca sau" hint="Không bắt buộc, tối đa 1000 ký tự." multiline maxLength={1000} value={ghiChu} onChangeText={setGhiChu} />
              <View style={{ flexDirection: 'row', gap: space.sm }}>
                <Button style={{ flex: 1 }} title="Hủy" variant="secondary" onPress={() => setMoForm(false)} disabled={dangGui} />
                <Button style={{ flex: 1 }} title={dangGui ? 'Đang gửi…' : 'Xác nhận bàn giao'} disabled={dangGui}
                  onPress={() => void lam(async () => { await patrolHandoverApi.handover(pc.id, ghiChu.trim() || null); setMoForm(false); setGhiChu(''); }, 'Đã bàn giao ca.')} />
              </View>
            </Panel>
      )}
    </View>
  );
}
