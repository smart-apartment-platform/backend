import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, space } from '../../ui';

/** Ô tích — thay `<input type="checkbox">` của web. */
export function OChon({ checked, onChange, label, moTa, disabled }: {
  checked: boolean; onChange?: () => void; label: string; moTa?: string; disabled?: boolean;
}) {
  return (
    <Pressable onPress={onChange} disabled={disabled || !onChange} accessibilityRole="checkbox"
      accessibilityState={{ checked, disabled }} style={[s.row, disabled && { opacity: 0.6 }]}>
      <Ionicons name={checked ? 'checkbox' : 'square-outline'} size={22} color={checked ? colors.primary : colors.textMuted} />
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={s.label}>{label}</Text>
        {moTa ? <Text style={s.moTa}>{moTa}</Text> : null}
      </View>
    </Pressable>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'flex-start', gap: space.sm, paddingVertical: 6 },
  label: { fontSize: 15, color: colors.text, fontWeight: '500' },
  moTa: { fontSize: 12, color: colors.textMuted },
});
