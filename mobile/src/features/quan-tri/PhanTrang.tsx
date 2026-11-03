import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, space } from '../../ui';

/** Chân danh sách có phân trang: "Hiển thị a–b / tổng" + nút trang trước/sau. */
export function PhanTrang({ page, size, total, donVi, loading, onChange }: {
  page: number; size: number; total: number; donVi: string; loading?: boolean; onChange: (p: number) => void;
}) {
  const pages = Math.max(1, Math.ceil(total / size));
  return (
    <View style={s.row}>
      <Text style={s.muted}>
        {total > 0 ? `Hiển thị ${page * size + 1}–${Math.min(total, (page + 1) * size)} / ${total} ${donVi}` : `0 ${donVi}`}
      </Text>
      {pages > 1 && <View style={s.nav}>
        <Pressable disabled={page === 0 || loading} onPress={() => onChange(page - 1)} hitSlop={8} accessibilityLabel="Trang trước"
          style={{ opacity: page === 0 || loading ? 0.3 : 1 }}>
          <Ionicons name="chevron-back" size={22} color={colors.primary} />
        </Pressable>
        <Text style={s.page}>Trang {page + 1}/{pages}</Text>
        <Pressable disabled={page + 1 >= pages || loading} onPress={() => onChange(page + 1)} hitSlop={8} accessibilityLabel="Trang sau"
          style={{ opacity: page + 1 >= pages || loading ? 0.3 : 1 }}>
          <Ionicons name="chevron-forward" size={22} color={colors.primary} />
        </Pressable>
      </View>}
    </View>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: space.sm, flexWrap: 'wrap' },
  nav: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  muted: { fontSize: 12, color: colors.textMuted },
  page: { fontSize: 14, color: colors.text },
});
