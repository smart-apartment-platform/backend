import { useState } from 'react';
import { router, useLocalSearchParams } from 'expo-router';
import { Text } from 'react-native';
import { ApiError } from '../api/client';
import { authApi } from '../api/auth';
import { PasswordPolicyHint } from '../features/ca-nhan/PasswordPolicyHint';
import { loiMatKhau } from '../features/ca-nhan/passwordPolicy';
import { Alert, Button, Field, Panel, Screen, text, toast } from '../ui';

/** Lấy token từ liên kết dán vào (…/dat-lai-mat-khau?token=…) hoặc coi cả chuỗi là mã. */
function tachToken(s: string): string {
  const v = s.trim();
  const m = /[?&]token=([^&#\s]+)/.exec(v);
  return m ? decodeURIComponent(m[1]) : v;
}

/** Đặt mật khẩu mới từ liên kết trong email (deep link ?token=…) hoặc mã/liên kết dán vào. */
export default function DatLaiMatKhauScreen() {
  const params = useLocalSearchParams<{ token?: string }>();
  const [dan, setDan] = useState(typeof params.token === 'string' ? params.token : '');
  const token = tachToken(dan);
  const [mk, setMk] = useState({ moi: '', nhapLai: '' });
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  async function gui() {
    setError('');
    if (!token) { setError('Dán liên kết hoặc mã đặt lại trong email.'); return; }
    const loi = loiMatKhau(mk.moi);
    if (loi) { setError(loi); return; }
    if (mk.moi !== mk.nhapLai) { setError('Hai lần nhập mật khẩu mới không khớp.'); return; }
    setSubmitting(true);
    try {
      await authApi.resetPassword(token, mk.moi);
      toast('Đã đặt lại mật khẩu. Hãy đăng nhập bằng mật khẩu mới.');
      router.replace('/login');
    } catch (err) {
      setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.');
    } finally { setSubmitting(false); }
  }

  return (
    <Screen>
      <Panel title="Đặt lại mật khẩu" icon="key-outline">
        <Text style={text.muted}>Chọn mật khẩu mới cho tài khoản của bạn</Text>
        {!params.token && (
          <Field label="Liên kết hoặc mã trong email *" autoCapitalize="none" autoCorrect={false} multiline
            placeholder="Dán liên kết …/dat-lai-mat-khau?token=… hoặc mã" value={dan} onChangeText={setDan} />
        )}
        <Field label="Mật khẩu mới *" secureTextEntry autoComplete="new-password"
          value={mk.moi} onChangeText={moi => setMk(m => ({ ...m, moi }))} />
        <PasswordPolicyHint password={mk.moi} />
        <Field label="Nhập lại mật khẩu mới *" secureTextEntry autoComplete="new-password"
          value={mk.nhapLai} onChangeText={nhapLai => setMk(m => ({ ...m, nhapLai }))} />
        {error ? (
          <Alert tone="danger" action={error.includes('hết hạn')
            ? <Button title="Gửi yêu cầu mới" variant="ghost" onPress={() => router.replace('/quen-mat-khau')} />
            : undefined}>
            {error}
          </Alert>
        ) : null}
        <Button title={submitting ? 'Đang lưu…' : 'Đặt mật khẩu mới'} icon="save-outline" loading={submitting} onPress={gui} />
        <Button title="Quay lại đăng nhập" variant="ghost" onPress={() => router.replace('/login')} />
      </Panel>
    </Screen>
  );
}
