import { useEffect } from 'react';
import { View } from 'react-native';
import { Stack } from 'expo-router';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useAuth } from '../../auth/useAuth';
import { NAV_ITEMS } from '../../auth/nav';
import { vaiTroHieuLuc } from '../../auth/permissions';
import { EmergencyAlertBar } from '../../components/EmergencyAlertBar';
import { openRealtime } from '../../realtime/realtime';
import { colors } from '../../ui';

/** Tiêu đề màn con không có trong menu (màn chi tiết, thêm mới…). */
const TIEU_DE_THEM: Record<string, string> = {
  'ho-gia-dinh/them': 'Thêm thành viên',
  'ho-gia-dinh/[memberId]': 'Thành viên',
};

export default function AppLayout() {
  const { user } = useAuth();
  const insets = useSafeAreaInsets();
  const roles = user?.roles ?? [];
  const hieuLuc = vaiTroHieuLuc(roles);
  // Như Layout của web: bảo vệ và ban quản lý thấy thanh khẩn cấp; chỉ bảo vệ được thao tác.
  const isGuard = hieuLuc.includes('SECURITY');
  const showEmergency = isGuard || hieuLuc.includes('MANAGER');

  // Như Layout của web: bảo vệ, ban quản lý, admin nhận cảnh báo/cửa/khuôn mặt qua WebSocket.
  const nhanRealtime = roles.includes('SECURITY') || roles.includes('MANAGER') || roles.includes('ADMIN');
  useEffect(() => (nhanRealtime ? openRealtime() : undefined), [nhanRealtime]);

  return (
    <View style={{ flex: 1 }}>
      <Stack screenOptions={{ headerTintColor: colors.primary, headerBackButtonDisplayMode: 'minimal' }}>
        <Stack.Screen name="(tabs)" options={{ headerShown: false }} />
        {NAV_ITEMS.map(it => <Stack.Screen key={it.route} name={it.route} options={{ title: it.title }} />)}
        {Object.entries(TIEU_DE_THEM).map(([name, title]) => <Stack.Screen key={name} name={name} options={{ title }} />)}
      </Stack>
      {/* Nổi trên cùng mọi màn — ca SOS đang chờ phải luôn thấy được, kể cả đè lên header. */}
      {showEmergency && (
        <View pointerEvents="box-none" style={{ position: 'absolute', top: insets.top + 4, left: 8, right: 8 }}>
          <EmergencyAlertBar canAct={isGuard} />
        </View>
      )}
    </View>
  );
}
