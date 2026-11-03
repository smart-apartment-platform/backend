import { useState } from 'react';
import { Image, StyleSheet, Text, View } from 'react-native';
import { useLocalSearchParams } from 'expo-router';
import { API_URL } from '../../api/client';
import { tokens } from '../../api/tokens';
import { Alert, EmptyState, LoadingState, Screen, text } from '../../ui';

/** Đích của link "Xem ảnh" trong file Excel: ảnh qua gateway cần token nên phải mở trong app. */
export default function XemAnhPage() {
  const { u = '' } = useLocalSearchParams<{ u?: string }>();
  // Chỉ mở ảnh đã tải lên hệ thống — không cho trang này thành công cụ tải URL bất kỳ kèm token.
  const hopLe = /^\/api\/v1\/residence\/files\/[A-Za-z0-9-]+\.(jpe?g|png|webp|heic|heif)$/i.test(u);
  const [trangThai, setTrangThai] = useState<'tai' | 'xong' | 'loi'>('tai');
  const token = tokens.access();
  return (
    <Screen>
      <Text style={text.muted}>Ảnh đính kèm mở từ báo cáo Excel</Text>
      {hopLe
        ? <View>
            {trangThai === 'tai' && <LoadingState label="Đang tải ảnh…" />}
            {trangThai === 'loi'
              ? <Alert tone="danger" title="Không tải được ảnh">Ảnh có thể đã bị xóa hoặc bạn không có quyền xem.</Alert>
              : <Image
                  source={{ uri: `${API_URL}${u}`, headers: token ? { Authorization: `Bearer ${token}` } : undefined }}
                  accessibilityLabel="Ảnh tuần tra"
                  resizeMode="contain"
                  style={[s.anh, trangThai === 'tai' && s.an]}
                  onLoad={() => setTrangThai('xong')}
                  onError={() => setTrangThai('loi')}
                />}
          </View>
        : <EmptyState icon="image-outline" title="Đường dẫn ảnh không hợp lệ" description="Hãy mở lại ảnh bằng link “Xem ảnh” trong file Excel." />}
    </Screen>
  );
}

const s = StyleSheet.create({
  anh: { width: '100%', aspectRatio: 3 / 4, borderRadius: 10 },
  an: { position: 'absolute', width: 1, height: 1, opacity: 0 },
});
