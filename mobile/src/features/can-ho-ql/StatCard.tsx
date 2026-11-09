import type { ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, radius, space, toneColors, type IconName, type Tone } from '../../ui';

/** Ô số liệu — bản mobile của `StatCard` web; `onPress` thay cho `to` (link). */
export function StatCard({ icon, label, value, hint, tone = 'primary', onPress }: {
  icon?: IconName; label: ReactNode; value: ReactNode; hint?: ReactNode;
  tone?: Exclude<Tone, 'neutral'>; onPress?: () => void;
}) {
  const c = toneColors[tone];
  return (
    <Pressable onPress={onPress} disabled={!onPress}
      style={({ pressed }) => [s.card, pressed && onPress ? { opacity: 0.8 } : null]}>
      <View style={s.head}>
        {typeof label === 'string' ? <Text style={s.label}>{label}</Text> : <View style={{ flex: 1 }}>{label}</View>}
        {icon && <View style={[s.icon, { backgroundColor: c.bg }]}><Ionicons name={icon} size={18} color={c.fg} /></View>}
      </View>
      <Text style={s.value}>{value}</Text>
      {hint ? <Text style={s.hint}>{hint}</Text> : null}
    </Pressable>
  );
}

/** Lưới 2 cột cho các ô số liệu. */
export function StatGrid({ children }: { children: ReactNode }) {
  return <View style={s.grid}>{children}</View>;
}

const s = StyleSheet.create({
  card: { flexGrow: 1, flexBasis: '45%', backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 4 },
  head: { flexDirection: 'row', alignItems: 'flex-start', gap: space.sm },
  label: { flex: 1, fontSize: 13, color: colors.textSecondary },
  icon: { width: 32, height: 32, borderRadius: 8, alignItems: 'center', justifyContent: 'center' },
  value: { fontSize: 22, fontWeight: '700', color: colors.text, fontVariant: ['tabular-nums'] },
  hint: { fontSize: 12, color: colors.textMuted },
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
});
