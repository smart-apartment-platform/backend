import { Tabs } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { useAuth } from '../../../auth/useAuth';
import { colors, type IconName } from '../../../ui';

export default function TabLayout() {
  const { user } = useAuth();
  const cuDan = !!user?.roles.includes('RESIDENT');

  // Cư dân: Phí riêng một tab, menu gọi là "Dịch vụ". Nhân viên: không có tab Phí, menu là "Chức năng".
  const TAB: { name: string; title: string; icon: IconName; an?: boolean }[] = [
    { name: 'index', title: 'Tổng quan', icon: 'home-outline' },
    { name: 'phi', title: 'Phí', icon: 'receipt-outline', an: !cuDan },
    { name: 'dich-vu', title: cuDan ? 'Dịch vụ' : 'Chức năng', icon: 'grid-outline' },
    { name: 'tro-ly', title: 'Trợ lý', icon: 'chatbubble-ellipses-outline' },
    { name: 'tai-khoan', title: 'Tài khoản', icon: 'person-circle-outline' },
  ];

  return (
    <Tabs screenOptions={{ tabBarActiveTintColor: colors.primary, headerTintColor: colors.text }}>
      {TAB.map(t => (
        <Tabs.Screen
          key={t.name}
          name={t.name}
          options={{
            title: t.title,
            href: t.an ? null : undefined,
            tabBarIcon: ({ color, size }) => <Ionicons name={t.icon} size={size} color={color as string} />,
          }}
        />
      ))}
    </Tabs>
  );
}
