import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import type { RequestAttachment, RequestHistoryEntry } from '../../api/residentPortal';
import { AnhXacThuc, Button, colors, radius, space, text } from '../../ui';
import { AuthenticatedVideo } from './AuthenticatedVideo';

const TRANG_THAI: Record<string, string> = { NEW: 'Mới tạo', PROCESSING: 'Đang xử lý', DONE: 'Đã hoàn tất', CANCELLED: 'Đã hủy' };
const VAI_TRO: Record<string, string> = { RESIDENT: 'Cư dân', MANAGER: 'Ban quản lý', ADMIN: 'Quản trị' };

/** Danh sách ảnh/video đính kèm; video chỉ tải khi bấm để khỏi kéo tới 50 MB mỗi lần mở trang. */
export function DinhKemPhanAnh({ items }: { items: RequestAttachment[] }) {
  const [dangPhat, setDangPhat] = useState<string | null>(null);
  if (!items.length) return null;
  return (
    <View style={s.dinhKem}>
      {items.map((a, i) => a.kind === 'IMAGE'
        ? <AnhXacThuc key={a.url} src={a.url} style={s.anh} />
        : dangPhat === a.url
          ? <AuthenticatedVideo key={a.url} src={a.url} style={s.video} />
          : <Button key={a.url} variant="secondary" icon="play-circle-outline" title={`Phát video ${i + 1}`} onPress={() => setDangPhat(a.url)} />)}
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
        const sao = <Ionicons name={n <= value ? 'star' : 'star-outline'} size={onChange ? 28 : 16} color={n <= value ? '#e0a100' : colors.textMuted} />;
        return onChange
          ? <Pressable key={n} accessibilityLabel={`${n} sao`} accessibilityRole="radio" accessibilityState={{ checked: n === value }} onPress={() => onChange(n)} hitSlop={4}>{sao}</Pressable>
          : <View key={n}>{sao}</View>;
      })}
    </View>
  );
}

const s = StyleSheet.create({
  dinhKem: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  anh: { width: 96, height: 96, borderRadius: radius.sm, backgroundColor: '#eef1f5' },
  video: { width: '100%', aspectRatio: 16 / 9, backgroundColor: '#000', borderRadius: radius.sm, overflow: 'hidden' },
  timeline: { gap: space.sm },
  moc: { flexDirection: 'row', gap: space.sm },
  cham: { width: 8, height: 8, borderRadius: 4, backgroundColor: colors.primary, marginTop: 7 },
  sao: { flexDirection: 'row', gap: 2 },
});
