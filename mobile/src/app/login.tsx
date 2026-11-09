import { useState } from 'react';
import { router } from 'expo-router';
import { KeyboardAvoidingView, Platform, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Ionicons } from '@expo/vector-icons';
import { ApiError } from '../api/client';
import { LoginError } from '../api/auth';
import { useAuth } from '../auth/useAuth';
import { Alert, Button, Field, colors, space, text } from '../ui';

const gioPhut = (iso: string) =>
  new Date(iso).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });

/** Backend trả câu không dấu ("sai tai khoan hoac mat khau") — giao diện tự ghi câu tiếng Việt. */
const SAI_DANG_NHAP = 'Sai tên đăng nhập hoặc mật khẩu.';

/** Câu báo lỗi đăng nhập, gồm hai trường hợp khóa (423) và sắp khóa (401 + remainingAttempts). */
function moTaLoi(err: unknown): string {
  if (err instanceof LoginError && err.status === 423) {
    return `Tài khoản tạm khóa do đăng nhập sai nhiều lần. ${err.lockedUntil ? `Thử lại sau ${gioPhut(err.lockedUntil)}.` : 'Thử lại sau ít phút.'}`;
  }
  if (err instanceof LoginError && err.status === 401 && err.remainingAttempts !== undefined) {
    return `${SAI_DANG_NHAP} ${err.remainingAttempts > 0
      ? `Còn ${err.remainingAttempts} lần thử trước khi tài khoản bị tạm khóa.`
      : 'Tài khoản đã bị tạm khóa.'}`;
  }
  if (err instanceof ApiError) {
    if (err.status === 401) return SAI_DANG_NHAP;
    return err.status === 429 ? 'Bạn thử quá nhiều lần. Đợi một lát rồi đăng nhập lại.' : err.detail;
  }
  return 'Không kết nối được máy chủ. Kiểm tra api-gateway và EXPO_PUBLIC_API_URL.';
}

export default function LoginScreen() {
  const { login } = useAuth();
  const [form, setForm] = useState({ username: '', password: '' });
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const submit = async () => {
    setError('');
    setSubmitting(true);
    try {
      // Guard ở _layout tự chuyển vào (app) khi user có giá trị.
      await login(form.username.trim(), form.password);
    } catch (err) {
      setError(moTaLoi(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <SafeAreaView style={s.page}>
      <KeyboardAvoidingView behavior={Platform.OS === 'ios' ? 'padding' : undefined} style={s.center}>
        <View style={s.card}>
          <View style={s.brand}>
            <View style={s.logo}><Ionicons name="shield-checkmark" size={26} color="#fff" /></View>
            <View>
              <Text style={text.h1}>SmartRes</Text>
              <Text style={text.muted}>Hệ thống quản lý chung cư</Text>
            </View>
          </View>
          {error ? <Alert tone="danger">{error}</Alert> : null}
          <Field
            label="Tên đăng nhập"
            placeholder="Tên đăng nhập"
            autoCapitalize="none"
            autoCorrect={false}
            value={form.username}
            onChangeText={username => setForm(f => ({ ...f, username }))}
          />
          <Field
            label="Mật khẩu"
            placeholder="Nhập mật khẩu"
            secureTextEntry
            value={form.password}
            onChangeText={password => setForm(f => ({ ...f, password }))}
            onSubmitEditing={submit}
          />
          <Button
            title="Đăng nhập"
            icon="log-in-outline"
            loading={submitting}
            disabled={!form.username || !form.password}
            onPress={submit}
          />
          <View style={s.links}>
            <Button title="Quên mật khẩu?" variant="ghost" onPress={() => router.push('/quen-mat-khau')} />
            <Button title="Đăng ký bằng mã mời" variant="ghost" onPress={() => router.push('/dang-ky')} />
          </View>
        </View>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const s = StyleSheet.create({
  page: { flex: 1, backgroundColor: colors.bg },
  center: { flex: 1, justifyContent: 'center', padding: space.lg },
  card: { backgroundColor: colors.surface, borderRadius: 16, padding: space.xl, gap: space.lg, borderWidth: 1, borderColor: colors.border },
  brand: { flexDirection: 'row', alignItems: 'center', gap: space.md },
  links: { flexDirection: 'row', justifyContent: 'space-between', flexWrap: 'wrap' },
  logo: { width: 48, height: 48, borderRadius: 12, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
});
