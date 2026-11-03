import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { authApi } from '../../../api/auth';
import { ApiError } from '../../../api/client';
import { residentsApi, type ResidentProfile } from '../../../api/residents';
import { useAuth } from '../../../auth/useAuth';
import { DangKyKhuonMat } from '../../../components/DangKyKhuonMat';
import { PasswordPolicyHint } from '../../../features/ca-nhan/PasswordPolicyHint';
import { loiMatKhau } from '../../../features/ca-nhan/passwordPolicy';
import { ProfileChangeRequest } from '../../../features/ca-nhan/ProfileChangeRequest';
import { ThongBaoEmail } from '../../../features/ca-nhan/ThongBaoEmail';
import { XacThucCccd } from '../../../features/ca-nhan/XacThucCccd';
import { Alert, Badge, Button, Field, Panel, Screen, Segmented, colors, confirm, space, text, toast } from '../../../ui';

/**
 * Hồ sơ của người đang đăng nhập (ProfilePage web) — đọc và ghi thẳng vào identity-service;
 * cư dân sửa thêm số điện thoại/email ở hồ sơ residence-service, có thêm phần
 * "Xác thực CCCD" và "Khuôn mặt của tôi".
 */
export default function TaiKhoanScreen() {
  const { user, updateUser, logout } = useAuth();
  const [tab, setTab] = useState<'info' | 'security' | 'cccd' | 'face'>('info');

  // --- Thông tin chung ---
  const [dangSua, setDangSua] = useState(false);
  const [form, setForm] = useState({ fullName: user?.fullName ?? '', email: user?.email ?? '', phone: '' });
  const [dangLuu, setDangLuu] = useState(false);
  const [loi, setLoi] = useState('');

  // --- Bảo mật ---
  const [mk, setMk] = useState({ hienTai: '', moi: '', nhapLai: '' });
  const [dangDoiMk, setDangDoiMk] = useState(false);
  const [loiMk, setLoiMk] = useState('');

  const [hoSoCuDan, setHoSoCuDan] = useState<ResidentProfile | null>(null);
  const [dangTaiHoSo, setDangTaiHoSo] = useState(false);
  const [loiHoSo, setLoiHoSo] = useState('');
  const [lanTaiHoSo, setLanTaiHoSo] = useState(0);

  const isResident = user?.roles.includes('RESIDENT') ?? false;

  // Tải hồ sơ cư dân ngay khi mở để có số điện thoại / email hồ sơ.
  useEffect(() => {
    if (!isResident || hoSoCuDan) return;
    setDangTaiHoSo(true);
    setLoiHoSo('');
    residentsApi.getMe()
      .then(setHoSoCuDan)
      .catch((err: unknown) => setLoiHoSo(err instanceof ApiError ? err.detail : 'Không tải được hồ sơ cư dân.'))
      .finally(() => setDangTaiHoSo(false));
  }, [isResident, hoSoCuDan, lanTaiHoSo]);

  if (!user) return null;

  /** Email hiển thị/sửa: cư dân dùng email HỒ SƠ (nơi nhận thông báo), còn lại dùng email tài khoản. */
  const emailHoSo = isResident ? (hoSoCuDan?.email ?? user.email ?? '') : (user.email ?? '');
  const emailLech = isResident && !!hoSoCuDan?.email && !!user.email
    && hoSoCuDan.email.trim().toLowerCase() !== user.email.trim().toLowerCase();

  const batDauSua = () => {
    setForm({ fullName: user.fullName, email: emailHoSo, phone: hoSoCuDan?.phone ?? '' });
    setTab('info');
    setLoi('');
    setDangSua(true);
  };

  const doiLoi = (err: unknown) => err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.';

  const luuHoSo = async () => {
    // Thay cho `required`/`pattern` của form web.
    if (!form.fullName.trim()) { setLoi('Vui lòng nhập họ và tên.'); return; }
    if (isResident && !/^0[0-9]{9}$/.test(form.phone)) { setLoi('Số điện thoại gồm 10 số, bắt đầu bằng 0.'); return; }
    setDangLuu(true);
    setLoi('');
    try {
      const account = await authApi.updateMe({ fullName: form.fullName, email: form.email });
      if (isResident) {
        setHoSoCuDan(await residentsApi.updateMe({ name: form.fullName, phone: form.phone, email: form.email }));
      }
      updateUser(account);
      setDangSua(false);
      toast('Đã cập nhật hồ sơ.');
    } catch (err) {
      setLoi(doiLoi(err));
    } finally {
      setDangLuu(false);
    }
  };

  const doiMatKhau = async () => {
    setLoiMk('');
    if (!mk.hienTai) { setLoiMk('Vui lòng nhập mật khẩu hiện tại.'); return; }
    const loiChinhSach = loiMatKhau(mk.moi, user.username);
    if (loiChinhSach) { setLoiMk(loiChinhSach); return; }
    if (mk.moi !== mk.nhapLai) { setLoiMk('Hai lần nhập mật khẩu mới không khớp.'); return; }
    setDangDoiMk(true);
    try {
      await authApi.updateMe({ currentPassword: mk.hienTai, newPassword: mk.moi });
      setMk({ hienTai: '', moi: '', nhapLai: '' });
      toast('Đã đổi mật khẩu.');
    } catch (err) {
      setLoiMk(doiLoi(err));
    } finally {
      setDangDoiMk(false);
    }
  };

  const dangXuat = async () => {
    if (await confirm({ title: 'Đăng xuất?', message: 'Bạn sẽ cần đăng nhập lại để dùng ứng dụng.', confirmText: 'Đăng xuất', danger: true })) {
      await logout();
    }
  };

  return (
    <Screen>
      <View style={s.head}>
        <View style={s.avatar}><Text style={s.avatarText}>{user.username.slice(0, 1).toUpperCase()}</Text></View>
        <View style={{ flex: 1, gap: 4 }}>
          <Text style={text.h2}>{user.fullName}</Text>
          <View style={s.row}>
            {(user.roles.includes('ADMIN') ? ['ADMIN'] : user.roles).map(r => <Badge key={r}>{r}</Badge>)}
            <Text style={text.muted}>@{user.username}</Text>
          </View>
        </View>
      </View>

      <Segmented value={tab} onChange={setTab} options={[
        { value: 'info', label: isResident ? 'Thông tin' : 'Thông tin chung' },
        { value: 'security', label: 'Bảo mật' },
        ...(isResident ? [
          // Dấu chấm báo khi CCCD chưa xác thực (chấm đỏ của tab web).
          { value: 'cccd' as const, label: hoSoCuDan && hoSoCuDan.verificationStatus !== 'VERIFIED' ? 'CCCD •' : 'CCCD' },
          { value: 'face' as const, label: 'Khuôn mặt' },
        ] : []),
      ]} />

      {tab === 'info' && <>
        {loiHoSo ? <Alert tone="danger" title="Không tải được hồ sơ cư dân"
          action={<Button variant="secondary" icon="refresh" title="Thử lại" onPress={() => setLanTaiHoSo(n => n + 1)} />}>{loiHoSo}</Alert> : null}

        <Panel title="Danh tính" icon="person-outline"
          actions={!dangSua && <Button variant="ghost" icon="create-outline" title="Chỉnh sửa" onPress={batDauSua} />}>
          <Field label="Tên đăng nhập" value={user.username} editable={false} />
          <Field label="Họ và tên" value={dangSua ? form.fullName : user.fullName} editable={dangSua}
            onChangeText={fullName => setForm(f => ({ ...f, fullName }))} />
        </Panel>

        <Panel title="Liên hệ" icon="mail-outline">
          <Field label="Email" placeholder="chưa có" keyboardType="email-address" autoCapitalize="none"
            value={dangSua ? form.email : emailHoSo} editable={dangSua} onChangeText={email => setForm(f => ({ ...f, email }))}
            hint={isResident ? 'Dùng để nhận thông báo và đặt lại mật khẩu. Lưu hồ sơ sẽ cập nhật cả email đăng nhập.'
              + (emailLech && !dangSua ? ` Email đăng nhập hiện là ${user.email} — bấm "Chỉnh sửa" rồi lưu để đồng bộ.` : '') : undefined} />
          {isResident && (
            <Field label="Số điện thoại" placeholder="09xxxxxxxx" keyboardType="phone-pad" maxLength={10}
              value={dangSua ? form.phone : (hoSoCuDan?.phone ?? '')} editable={dangSua} onChangeText={phone => setForm(f => ({ ...f, phone }))} />
          )}
          <Text style={text.muted}>
            {isResident
              ? 'Số điện thoại được lưu vào hồ sơ cư dân và dùng để hoàn thiện đăng ký tạm trú.'
              : 'Thông tin liên hệ của tài khoản được dùng để nhận các thông báo từ hệ thống.'}
          </Text>
        </Panel>

        {loi ? <Alert tone="danger">{loi}</Alert> : null}

        {dangSua && (
          <View style={s.row}>
            <Button style={{ flex: 1 }} variant="secondary" title="Hủy bỏ" onPress={() => { setDangSua(false); setLoi(''); }} />
            <Button style={{ flex: 1 }} icon="save-outline" title={dangLuu ? 'Đang lưu…' : 'Lưu thay đổi'} loading={dangLuu} onPress={() => void luuHoSo()} />
          </View>
        )}

        {isResident && <ThongBaoEmail email={emailHoSo} onDoiEmail={batDauSua} />}
        {isResident && <ProfileChangeRequest profile={hoSoCuDan} />}
      </>}

      {tab === 'cccd' && isResident && (
        <XacThucCccd hoSoCuDan={hoSoCuDan} setHoSoCuDan={setHoSoCuDan} dangTaiHoSo={dangTaiHoSo}
          loiHoSo={loiHoSo} onThuLai={() => setLanTaiHoSo(n => n + 1)} />
      )}

      {tab === 'face' && isResident && <DangKyKhuonMat />}

      {tab === 'security' && (
        <Panel title="Đổi mật khẩu" icon="key-outline">
          <Field label="Mật khẩu hiện tại" secureTextEntry autoComplete="off" autoCapitalize="none"
            value={mk.hienTai} onChangeText={hienTai => setMk(m => ({ ...m, hienTai }))} />
          <Field label="Mật khẩu mới" secureTextEntry autoComplete="new-password" autoCapitalize="none"
            value={mk.moi} onChangeText={moi => setMk(m => ({ ...m, moi }))} />
          <PasswordPolicyHint password={mk.moi} username={user.username} />
          <Field label="Nhập lại mật khẩu mới" secureTextEntry autoComplete="new-password" autoCapitalize="none"
            value={mk.nhapLai} onChangeText={nhapLai => setMk(m => ({ ...m, nhapLai }))} />
          {loiMk ? <Alert tone="danger">{loiMk}</Alert> : null}
          <Button title={dangDoiMk ? 'Đang cập nhật…' : 'Cập nhật mật khẩu'} loading={dangDoiMk} onPress={() => void doiMatKhau()} />
        </Panel>
      )}

      <Button variant="danger" icon="log-out-outline" title="Đăng xuất" onPress={() => void dangXuat()} />
    </Screen>
  );
}

const s = StyleSheet.create({
  head: { flexDirection: 'row', alignItems: 'center', gap: space.md, backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1, borderColor: colors.border, padding: space.lg },
  avatar: { width: 56, height: 56, borderRadius: 28, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
  avatarText: { color: '#fff', fontSize: 24, fontWeight: '700' },
  row: { flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap', gap: space.sm },
});
