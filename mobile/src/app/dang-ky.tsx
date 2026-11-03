import { useEffect, useRef, useState } from 'react';
import { router } from 'expo-router';
import { ApiError } from '../api/client';
import { authApi } from '../api/auth';
import { PasswordPolicyHint } from '../features/ca-nhan/PasswordPolicyHint';
import { loiMatKhau } from '../features/ca-nhan/passwordPolicy';
import { Alert, Button, Field, Panel, Screen, text } from '../ui';
import { Text } from 'react-native';

const NGAY = /^\d{4}-\d{2}-\d{2}$/;

/** Tạo tài khoản bằng mã mời của chủ hộ: tài khoản gắn vào hồ sơ đã có trong sổ hộ. */
export default function DangKyScreen() {
  const [form, setForm] = useState({ inviteCode: '', ngaySinh: '', username: '', password: '', fullName: '', email: '' });
  const [error, setError] = useState('');
  const [xong, setXong] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const hen = useRef<ReturnType<typeof setTimeout>>(undefined);
  const doi = (k: keyof typeof form) => (v: string) => setForm(f => ({ ...f, [k]: v }));

  useEffect(() => () => clearTimeout(hen.current), []);

  async function gui() {
    setError('');
    if (!form.inviteCode.trim() || !form.fullName.trim() || !form.username.trim()) { setError('Điền đủ các ô bắt buộc.'); return; }
    if (!NGAY.test(form.ngaySinh)) { setError('Ngày sinh theo dạng YYYY-MM-DD.'); return; }
    const loiMk = loiMatKhau(form.password, form.username);
    if (loiMk) { setError(loiMk); return; }
    setSubmitting(true);
    try {
      await authApi.register({
        username: form.username, password: form.password, fullName: form.fullName, email: form.email.trim() || undefined,
        inviteCode: form.inviteCode.trim().toUpperCase(), ngaySinh: form.ngaySinh,
      });
      setXong(true);
      // Liên kết hồ sơ chạy bất đồng bộ — cho vài giây trước khi về trang đăng nhập.
      hen.current = setTimeout(() => router.replace('/login'), 4000);
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.');
    } finally { setSubmitting(false); }
  }

  return (
    <Screen>
      <Panel title="Tạo tài khoản" icon="person-add-outline">
        <Text style={text.muted}>Dùng mã mời chủ hộ gửi cho bạn. Ngày sinh phải khớp với sổ hộ.</Text>
        {xong ? (
          <Alert tone="success" title="Đăng ký xong">
            Tài khoản sẽ được liên kết sau vài giây. Đang chuyển về trang đăng nhập…
          </Alert>
        ) : (
          <>
            <Field label="Mã mời *" placeholder="VD: ABCD2345EF" maxLength={12} autoCapitalize="characters" autoCorrect={false}
              value={form.inviteCode} onChangeText={doi('inviteCode')} />
            <Field label="Ngày sinh *" placeholder="YYYY-MM-DD" maxLength={10} keyboardType="numbers-and-punctuation"
              value={form.ngaySinh} onChangeText={doi('ngaySinh')} />
            <Field label="Họ tên *" maxLength={100} autoComplete="name" value={form.fullName} onChangeText={doi('fullName')} />
            <Field label="Tên đăng nhập *" hint="3–50 ký tự" maxLength={50} autoCapitalize="none" autoCorrect={false}
              value={form.username} onChangeText={doi('username')} />
            <Field label="Mật khẩu *" secureTextEntry autoComplete="new-password" value={form.password} onChangeText={doi('password')} />
            <PasswordPolicyHint password={form.password} username={form.username} />
            <Field label="Email (nếu có)" keyboardType="email-address" autoCapitalize="none" maxLength={150}
              value={form.email} onChangeText={doi('email')} />
            {error ? <Alert tone="danger">{error}</Alert> : null}
            <Button title={submitting ? 'Đang tạo…' : 'Tạo tài khoản'} icon="person-add-outline" loading={submitting} onPress={gui} />
          </>
        )}
        <Button title="Đã có tài khoản? Đăng nhập" variant="ghost" onPress={() => router.replace('/login')} />
      </Panel>
    </Screen>
  );
}
