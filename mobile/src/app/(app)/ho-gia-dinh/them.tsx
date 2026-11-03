import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { hoGiaDinhApi, type ThemThanhVienInput } from '../../../api/hoGiaDinh';
import { Alert, Button, EmptyState, Field, LoadingState, Panel, Screen, Segmented, colors, space, text } from '../../../ui';
import { ChonMot } from '../../../ui';
import { NHAN_QUAN_HE, docNgaySinh, loi } from '../../../features/ho-gia-dinh/hoGiaDinhNhan';

const FORM_TRONG: ThemThanhVienInput = { fullName: '', relation: 'CHILD', dob: '', gender: 'MALE', idCard: '', phone: '' };
const QUAN_HE = Object.entries(NHAN_QUAN_HE).map(([value, label]) => ({ value, label }));

/** Chủ hộ thêm người vào sổ hộ; lưu xong quay về danh sách. */
export default function ResidentAddMemberPage() {
  const [laChuHo, setLaChuHo] = useState<boolean | null>(null);
  const [form, setForm] = useState<ThemThanhVienInput>(FORM_TRONG);
  const [dangLuu, setDangLuu] = useState(false);
  const [thongBao, setThongBao] = useState('');
  const [loiO, setLoiO] = useState<Partial<Record<'fullName' | 'dob' | 'idCard' | 'phone', string>>>({});

  useEffect(() => { hoGiaDinhApi.xem().then(v => setLaChuHo(v.laChuHo)).catch(err => { setLaChuHo(false); setThongBao(loi(err, 'Không tải được hộ gia đình.')); }); }, []);

  async function them() {
    // Thay cho required/pattern/max của form web.
    const dob = docNgaySinh(form.dob);
    const idCard = form.idCard?.trim() || undefined;
    const phone = form.phone?.trim() || undefined;
    const loiMoi = {
      fullName: form.fullName.trim() ? undefined : 'Vui lòng nhập họ tên.',
      dob: dob ? undefined : 'Nhập ngày sinh dạng dd/mm/yyyy, không ở tương lai.',
      idCard: !idCard || /^([0-9]{9}|[0-9]{12})$/.test(idCard) ? undefined : 'CCCD gồm 9 hoặc 12 chữ số.',
      phone: !phone || /^0[0-9]{9}$/.test(phone) ? undefined : 'Số điện thoại gồm 10 chữ số, bắt đầu bằng 0.',
    };
    setLoiO(loiMoi);
    if (Object.values(loiMoi).some(Boolean) || !dob) return;
    setDangLuu(true); setThongBao('');
    try {
      await hoGiaDinhApi.them({ ...form, dob, idCard, phone });
      router.back();
    } catch (err) { setThongBao(loi(err, 'Không thêm được thành viên.')); setDangLuu(false); }
  }

  return (
    <Screen>
      <Text style={text.muted}>Người được thêm sẽ có trong sổ hộ; sau đó có thể đăng ký khuôn mặt hoặc mời tạo tài khoản.</Text>
      {thongBao ? <Alert tone="danger">{thongBao}</Alert> : null}
      {laChuHo === null ? <LoadingState /> : !laChuHo ? <Panel><EmptyState icon="people-outline" title="Chỉ chủ hộ mới thêm được thành viên." /></Panel> :
        <Panel title="Thông tin thành viên" icon="person-add-outline">
          <Field label="Họ tên *" maxLength={100} value={form.fullName} error={loiO.fullName} onChangeText={v => setForm({ ...form, fullName: v })} />
          <ChonMot label="Quan hệ với chủ hộ" value={form.relation} options={QUAN_HE} onChange={v => setForm({ ...form, relation: v })} />
          <Field label="Ngày sinh *" placeholder="dd/mm/yyyy" keyboardType="numbers-and-punctuation" maxLength={10} value={form.dob} error={loiO.dob} onChangeText={v => setForm({ ...form, dob: v })} />
          <View style={{ gap: 6 }}>
            <Text style={s.label}>Giới tính</Text>
            <Segmented value={form.gender} options={[{ value: 'MALE', label: 'Nam' }, { value: 'FEMALE', label: 'Nữ' }]} onChange={v => setForm({ ...form, gender: v })} />
          </View>
          <Field label="CCCD (nếu có)" keyboardType="number-pad" maxLength={12} placeholder="Trẻ em có thể bỏ trống" value={form.idCard} error={loiO.idCard} onChangeText={v => setForm({ ...form, idCard: v })} />
          <Field label="Số điện thoại (nếu có)" keyboardType="phone-pad" maxLength={10} value={form.phone} error={loiO.phone} onChangeText={v => setForm({ ...form, phone: v })} />
          <View style={{ gap: space.sm }}>
            <Button title={dangLuu ? 'Đang lưu…' : 'Thêm vào sổ hộ'} disabled={dangLuu} onPress={() => void them()} />
            <Button title="Hủy" variant="secondary" onPress={() => router.back()} />
          </View>
        </Panel>}
    </Screen>
  );
}

const s = StyleSheet.create({
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
});
