import { Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors } from '../../ui';
import { quyTacMatKhau } from './passwordPolicy';

/**
 * Gợi ý chính sách mật khẩu. Truyền `username` để kiểm thêm quy tắc
 * "không trùng tên đăng nhập" (bỏ qua khi không biết tên đăng nhập).
 */
export function PasswordPolicyHint({ password, username }: { password: string; username?: string }) {
  return (
    <View accessibilityLabel="Yêu cầu mật khẩu" style={{ gap: 2 }}>
      {quyTacMatKhau(password, username).map(q => (
        <View key={q.ten} style={{ flexDirection: 'row', alignItems: 'center', gap: 6 }}>
          <Ionicons name={q.dat ? 'checkmark-circle' : 'ellipse-outline'} size={14} color={q.dat ? colors.success : colors.textMuted} />
          <Text style={{ fontSize: 12, color: q.dat ? colors.success : colors.textMuted }}>{q.ten}</Text>
        </View>
      ))}
    </View>
  );
}
