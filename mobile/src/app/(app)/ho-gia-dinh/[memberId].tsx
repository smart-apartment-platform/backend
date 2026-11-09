import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router, useLocalSearchParams } from 'expo-router';
import * as Clipboard from 'expo-clipboard';
import { hoGiaDinhApi, type HoGiaDinhView, type MaMoi } from '../../../api/hoGiaDinh';
import { facesApiFor } from '../../../api/faces';
import { DangKyKhuonMat } from '../../../components/DangKyKhuonMat';
import { Alert, Badge, Button, EmptyState, InfoRow, LoadingState, Panel, Screen, colors, confirm, space, text, toast } from '../../../ui';
import { loi, ngay, quanHe } from '../../../features/ho-gia-dinh/hoGiaDinhNhan';

/**
 * Một người trong sổ hộ. Quyền giữ như danh sách cũ: chỉ chủ hộ thao tác trên người có hồ sơ
 * cư dân; mời/xóa chỉ với người chưa có tài khoản và không phải chủ hộ. Khuôn mặt của chính mình
 * đi qua API /me (ai cũng tự đăng ký được, như ở trang Hồ sơ).
 */
export default function ResidentMemberDetailPage() {
  const { memberId = '' } = useLocalSearchParams<{ memberId: string }>();
  const [ho, setHo] = useState<HoGiaDinhView | null>(null);
  const [loiTai, setLoiTai] = useState('');
  const [dangKy, setDangKy] = useState(false);
  const [maMoi, setMaMoi] = useState<MaMoi | null>(null);
  const [dangXoa, setDangXoa] = useState(false);

  const tai = useCallback(() => hoGiaDinhApi.xem().then(v => { setHo(v); setLoiTai(''); }).catch(err => setLoiTai(loi(err, 'Không tải được hộ gia đình.'))), []);
  useEffect(() => { void tai(); }, [tai]);

  const m = ho?.members.find(x => x.memberId === memberId);

  if (loiTai) return <Screen><Alert tone="danger" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void tai()} />}>{loiTai}</Alert></Screen>;
  if (!ho) return <Screen><LoadingState /></Screen>;
  if (!m) return <Screen><Panel><EmptyState icon="person-outline" title="Không tìm thấy thành viên này trong sổ hộ." /></Panel></Screen>;

  const coQuyen = ho.laChuHo && !!m.residentId;
  const quanLyMat = m.laToi || coQuyen;
  const coTheMoiXoa = coQuyen && !m.isHead && !m.coTaiKhoan;
  // Chính mình → /me; người khác → API sổ hộ theo memberId.
  const matMemberId = m.laToi ? undefined : m.memberId;

  async function xoaKhuonMat() {
    if (!m || !(await confirm({ title: `Xóa toàn bộ ảnh khuôn mặt của ${m.fullName}?`, message: 'Camera ở cổng sẽ không nhận diện được người này cho tới khi đăng ký lại.', confirmText: 'Xóa khuôn mặt', danger: true }))) return;
    try { const { deleted } = await facesApiFor(matMemberId).remove(); toast(`Đã xóa ${deleted} ảnh khuôn mặt của ${m.fullName}.`); await tai(); }
    catch (err) { toast(loi(err, 'Không xóa được khuôn mặt.'), 'Lỗi'); }
  }

  async function moiTaoTaiKhoan() {
    if (!m) return;
    try { setMaMoi(await hoGiaDinhApi.moi(m.memberId)); }
    catch (err) { toast(loi(err, 'Không tạo được mã mời.'), 'Lỗi'); }
  }

  async function saoChepMa(code: string) {
    await Clipboard.setStringAsync(code);
    toast('Đã sao chép mã mời.');
  }

  async function xoaThanhVien() {
    if (!m || !(await confirm({ title: `Xóa ${m.fullName} khỏi sổ hộ?`, message: 'Khuôn mặt đã đăng ký cũng bị xóa; không hoàn tác được.', confirmText: 'Xóa khỏi sổ hộ', danger: true }))) return;
    setDangXoa(true);
    try { await hoGiaDinhApi.xoa(m.memberId); toast(`Đã xóa ${m.fullName} khỏi sổ hộ.`); router.back(); }
    catch (err) { toast(loi(err, 'Không xóa được thành viên.'), 'Lỗi'); setDangXoa(false); }
  }

  return (
    <Screen onRefresh={() => void tai()}>
      <View>
        <Text style={text.h1}>{m.fullName}</Text>
        <Text style={text.muted}>{quanHe(m)} · Căn hộ {ho.apartmentCode}{m.laToi && ' · Tài khoản của bạn'}</Text>
      </View>

      <Panel title="Thông tin" icon="person-outline">
        <View>
          {[['Họ tên', m.fullName], ['Quan hệ với chủ hộ', quanHe(m)], ['Ngày sinh', ngay(m.dob)], ['Hồ sơ cư dân', m.residentId ? 'Đã có' : 'Chỉ có tên trong sổ hộ']].map(([l, v]) => <InfoRow key={l} label={l} value={v} />)}
        </View>
      </Panel>

      <Panel title="Khuôn mặt" icon="scan-outline">
        <Badge tone={m.soAnhKhuonMat > 0 ? 'success' : 'warning'}>{m.soAnhKhuonMat > 0 ? `${m.soAnhKhuonMat} ảnh khuôn mặt` : 'Chưa có khuôn mặt'}</Badge>
        <Text style={text.muted}>Dùng để camera ở cổng nhận diện khi ra vào.</Text>
        {quanLyMat && !dangKy && <View style={s.actions}>
          <Button title={m.soAnhKhuonMat > 0 ? 'Đăng ký lại' : 'Đăng ký khuôn mặt'} icon="scan-outline" onPress={() => setDangKy(true)} />
          {m.soAnhKhuonMat > 0 && <Button title="Xóa khuôn mặt" variant="secondary" onPress={() => void xoaKhuonMat()} />}
        </View>}
        {!quanLyMat && <Text style={s.hint}>{m.residentId ? 'Chỉ chủ hộ mới đăng ký khuôn mặt thay cho thành viên.' : 'Thành viên này chưa có hồ sơ cư dân nên chưa đăng ký khuôn mặt được.'}</Text>}
        {dangKy && <View style={{ gap: space.md }}>
          <Button title="Đóng" icon="close" variant="secondary" style={{ alignSelf: 'flex-end' }} onPress={() => { setDangKy(false); void tai(); }} />
          <DangKyKhuonMat key={m.memberId} memberId={matMemberId} />
        </View>}
      </Panel>

      <Panel title="Tài khoản" icon="key-outline">
        <Badge tone={m.coTaiKhoan ? 'success' : 'primary'}>{m.coTaiKhoan ? 'Có tài khoản' : 'Chưa có tài khoản'}</Badge>
        <Text style={text.muted}>{m.coTaiKhoan ? 'Thành viên tự đăng nhập để dùng ứng dụng cư dân.' : 'Mã mời dùng ở trang Đăng ký tài khoản, kèm ngày sinh.'}</Text>
        {coTheMoiXoa && <Button title="Mời tạo tài khoản" icon="send-outline" variant="secondary" onPress={() => void moiTaoTaiKhoan()} />}
        {maMoi && <View style={s.invite}>
          <Text style={text.body}>Mã mời</Text>
          <Text style={s.code} selectable>{maMoi.code}</Text>
          <Text style={text.muted}>Hết hạn {new Date(maMoi.expiresAt).toLocaleString('vi-VN')} · nhập ở trang Đăng ký tài khoản</Text>
          <Button title="Sao chép" icon="copy-outline" variant="secondary" onPress={() => void saoChepMa(maMoi.code)} />
        </View>}
      </Panel>

      {coTheMoiXoa && <Panel title={<Text style={[text.h2, { color: colors.danger }]}>Xóa thành viên</Text>} icon="trash-outline" style={{ borderColor: colors.danger }}>
        <Text style={text.muted}>Gỡ {m.fullName} khỏi sổ hộ. Khuôn mặt đã đăng ký cũng bị xóa; không hoàn tác được.</Text>
        <Button title={dangXoa ? 'Đang xóa…' : 'Xóa khỏi sổ hộ'} icon="trash-outline" variant="danger" disabled={dangXoa} onPress={() => void xoaThanhVien()} />
      </Panel>}
    </Screen>
  );
}

const s = StyleSheet.create({
  hint: { fontSize: 12, color: colors.textMuted },
  actions: { gap: space.sm },
  invite: { gap: space.xs, padding: space.md, borderRadius: 10, backgroundColor: colors.primaryLight },
  code: { fontSize: 24, fontWeight: '700', letterSpacing: 2, color: colors.primary },
});
