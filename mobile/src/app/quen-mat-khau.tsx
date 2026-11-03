import { useState } from 'react';
import { router } from 'expo-router';
import { Text } from 'react-native';
import { ApiError } from '../api/client';
import { authApi } from '../api/auth';
import { Alert, Button, Field, Panel, Screen, text } from '../ui';

const DA_GUI = 'Nếu tài khoản tồn tại và có email, chúng tôi đã gửi liên kết đặt lại mật khẩu.';

/** Nhập tên đăng nhập hoặc email để nhận liên kết đặt lại mật khẩu (màn công khai). */
export default function QuenMatKhauScreen() {
  const [login, setLogin] = useState('');
  const [daGui, setDaGui] = useState(false);
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  async function gui() {
    setError(''); setSubmitting(true);
    try {
      await authApi.forgotPassword(login.trim());
      setDaGui(true);
    } catch (err) {
      // Backend luôn trả 202; lỗi ở đây chỉ có thể là quá tải hoặc mất kết nối.
      setError(err instanceof ApiError
        ? err.status === 429 ? 'Bạn gửi quá nhiều yêu cầu. Đợi một lát rồi thử lại.' : err.detail
        : 'Không kết nối được máy chủ.');
    } finally { setSubmitting(false); }
  }

  return (
    <Screen>
      <Panel title="Quên mật khẩu" icon="key-outline">
        <Text style={text.muted}>Nhập tên đăng nhập hoặc email của tài khoản</Text>
        {daGui ? (
          <>
            <Alert tone="success" title="Đã ghi nhận yêu cầu">
              {DA_GUI} Liên kết có hiệu lực trong 30 phút — hãy kiểm tra cả hộp thư rác.
            </Alert>
            {/* Trên điện thoại: mở liên kết trong email, hoặc dán liên kết/mã vào màn đặt lại. */}
            <Button title="Tôi đã có liên kết / mã đặt lại" icon="create-outline" variant="secondary"
              onPress={() => router.push('/dat-lai-mat-khau')} />
          </>
        ) : (
          <>
            <Field label="Tên đăng nhập hoặc email *" autoFocus maxLength={150} autoCapitalize="none" autoCorrect={false}
              value={login} onChangeText={setLogin} onSubmitEditing={() => login.trim() && gui()} />
            {error ? <Alert tone="danger">{error}</Alert> : null}
            <Button title={submitting ? 'Đang gửi…' : 'Gửi liên kết đặt lại'} icon="mail-outline" loading={submitting}
              disabled={!login.trim()} onPress={gui} />
          </>
        )}
        <Button title="Nhớ ra mật khẩu? Đăng nhập" variant="ghost" onPress={() => router.replace('/login')} />
      </Panel>
    </Screen>
  );
}
