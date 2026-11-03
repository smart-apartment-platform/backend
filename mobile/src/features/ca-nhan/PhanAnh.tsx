import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { VideoView, useVideoPlayer } from 'expo-video';
import { API_URL } from '../../api/client';
import { tokens } from '../../api/tokens';
import type { RequestAttachment, RequestHistoryEntry } from '../../api/residentPortal';
import { colors, radius, space, text } from '../../ui';

const TRANG_THAI: Record<string, string> = { NEW: 'Mới tạo', PROCESSING: 'Đang xử lý', DONE: 'Đã hoàn tất', CANCELLED: 'Đã hủy' };
const VAI_TRO: Record<string, string> = { RESIDENT: 'Cư dân', MANAGER: 'Ban quản lý', ADMIN: 'Quản trị' };

/** URL tương đối của máy chủ ghép với API_URL; chỉ gửi kèm token cho URL của hệ thống (như AuthenticatedImage web). */
export function nguonAnh(url: string) {
  const day = url.startsWith('/') ? `${API_URL}${url}` : url;
  const token = tokens.access();
  return day.startsWith(API_URL) && token ? { uri: day, headers: { Authorization: `Bearer ${token}` } } : { uri: day };
}

/** Video đính kèm phát bằng expo-video; nguồn mang header Authorization như ảnh. */
function VideoDinhKem({ url, label }: { url: string; label: string }) {
  const player = useVideoPlayer(nguonAnh(url));
  return <VideoView player={player} style={s.video} contentFit="contain" nativeControls accessibilityLabel={label} />;
}

/** Danh sách ảnh/video đính kèm. Ảnh và video đều tải kèm header token (như AuthenticatedImage/Video web). */
export function DinhKemPhanAnh({ items }: { items: RequestAttachment[] }) {
  if (!items.length) return null;
  return (
    <View style={s.dinhKem}>
      {items.map((a, i) => a.kind === 'IMAGE'
        ? <Image key={a.url} source={nguonAnh(a.url)} style={s.anh} accessibilityLabel={`Ảnh đính kèm ${i + 1}`} />
        : <VideoDinhKem key={a.url} url={a.url} label={`Video đính kèm ${i + 1}`} />)}
    </View>
  );
}

export function DongThoiGianPhanAnh({ history }: { history: RequestHistoryEntry[] }) {
  if (!history.length) return null;
  return (
    <View style={s.timeline}>
      {history.map((h, i) => (
        <View key={i} style={s.moc}>
          <View style={s.cham} />
          <View style={{ flex: 1 }}>
            <Text style={text.body}>
              <Text style={{ fontWeight: '700' }}>{TRANG_THAI[h.status] ?? h.status}</Text>
              <Text style={text.muted}> · {new Date(h.createdAt).toLocaleString('vi-VN')}{h.actorRole ? ` · ${VAI_TRO[h.actorRole] ?? h.actorRole}` : ''}</Text>
            </Text>
            {h.note ? <Text style={{ color: colors.textSecondary }}>{h.note}</Text> : null}
          </View>
        </View>
      ))}
    </View>
  );
}

export function SaoDanhGia({ value, onChange }: { value: number; onChange?: (v: number) => void }) {
  return (
    <View style={s.sao} accessibilityLabel="Đánh giá" accessibilityRole={onChange ? 'radiogroup' : undefined}>
      {[1, 2, 3, 4, 5].map(n => {
        const sao = <Ionicons name={n <= value ? 'star' : 'star-outline'} size={onChange ? 28 : 18} color={n <= value ? '#e0a100' : colors.textMuted} />;
        return onChange
          ? <Pressable key={n} accessibilityLabel={`${n} sao`} accessibilityRole="radio" accessibilityState={{ checked: n === value }} onPress={() => onChange(n)} hitSlop={4}>{sao}</Pressable>
          : <View key={n}>{sao}</View>;
      })}
    </View>
  );
}

const s = StyleSheet.create({
  dinhKem: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  video: { width: '100%', aspectRatio: 16 / 9, borderRadius: radius.sm, backgroundColor: '#000' },
  anh: { width: 96, height: 96, borderRadius: radius.sm, backgroundColor: '#eef1f5' },
  timeline: { gap: space.sm },
  moc: { flexDirection: 'row', gap: space.sm },
  cham: { width: 8, height: 8, borderRadius: 4, backgroundColor: colors.primary, marginTop: 7 },
  sao: { flexDirection: 'row', gap: 4 },
});
