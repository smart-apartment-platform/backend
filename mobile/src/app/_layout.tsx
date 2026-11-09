import { enableLegacyHeaderAppearance, Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { AuthProvider } from '../auth/AuthProvider';
import { useAuth } from '../auth/useAuth';
import { LoadingState } from '../ui';

// iOS 26 mặc định header native trong suốt, nội dung trượt dưới header — các màn port từ web
// (ScrollView, FlatList, màn không cuộn) đều giả định nội dung bắt đầu dưới header.
enableLegacyHeaderAppearance();

export default function RootLayout() {
  return (
    <AuthProvider>
      <StatusBar style="dark" />
      <RootNavigator />
    </AuthProvider>
  );
}

/** Chưa đăng nhập chỉ vào được màn đăng nhập; đăng nhập rồi thì vào nhóm (app). */
function RootNavigator() {
  const { user, loading } = useAuth();
  if (loading) return <LoadingState label="Đang khôi phục phiên…" />;
  return (
    <Stack screenOptions={{ headerShown: false }}>
      <Stack.Protected guard={!!user}>
        <Stack.Screen name="(app)" />
      </Stack.Protected>
      <Stack.Protected guard={!user}>
        <Stack.Screen name="login" />
        <Stack.Screen name="dang-ky" options={{ headerShown: true, title: 'Đăng ký tài khoản' }} />
        <Stack.Screen name="quen-mat-khau" options={{ headerShown: true, title: 'Quên mật khẩu' }} />
        <Stack.Screen name="dat-lai-mat-khau" options={{ headerShown: true, title: 'Đặt lại mật khẩu' }} />
      </Stack.Protected>
    </Stack>
  );
}
