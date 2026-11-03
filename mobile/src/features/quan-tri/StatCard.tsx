import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, radius, space, toneColors, type IconName, type Tone } from '../../ui';

/** Thẻ số liệu — thay `<StatCard>` của web; có `onPress` thì bấm được (thay `to`). */
export function StatCard({ label, value, hint, icon, tone = 'primary', onPress }: {
  label: string; value: ReactNode; hint?: string; icon?: IconName; tone?: Tone; onPress?: () => void;
}) {
  const c = toneColors[tone];
  return (
    <Pressable onPress={onPress} disabled={!onPress} style={({ pressed }) => [s.card, pressed && onPress ? { opacity: 0.8 } : null]}>
      <View style={s.head}>
        <Text style={s.label}>{label}</Text>
        {icon && <View style={[s.icon, { backgroundColor: c.bg }]}><Ionicons name={icon} size={16} color={c.fg} /></View>}
      </View>
      {typeof value === 'string' || typeof value === 'number' ? <Text style={s.value}>{value}</Text> : value}
      {hint ? <Text style={s.hint}>{hint}</Text> : null}
    </Pressable>
  );
}

/** Lưới 2 cột cho các thẻ số liệu. */
export function StatGrid({ children }: { children: ReactNode }) {
  return <View style={s.grid}>{children}</View>;
}

const s = StyleSheet.create({
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  card: { flexGrow: 1, flexBasis: '45%', backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 4 },
  head: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: space.sm },
  label: { flex: 1, fontSize: 13, color: colors.textSecondary, fontWeight: '600' },
  icon: { width: 28, height: 28, borderRadius: 14, alignItems: 'center', justifyContent: 'center' },
  value: { fontSize: 20, fontWeight: '700', color: colors.text },
  hint: { fontSize: 12, color: colors.textMuted },
});
