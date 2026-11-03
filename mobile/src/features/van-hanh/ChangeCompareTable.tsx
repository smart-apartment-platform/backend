import { StyleSheet, Text, View } from 'react-native';
import { changeFieldLabel, formatChangeValue, type ChangeRequest } from '../../api/changeRequests';
import { colors, radius, space, text } from '../../ui';

/** So sánh giá trị hiện tại và giá trị đề nghị — bảng 3 cột của web thành mỗi trường một khối. */
export function ChangeCompareTable({ req }: { req: ChangeRequest }) {
  return (
    <View style={s.wrap}>
      {Object.entries(req.changes).map(([k, v], i) => (
        <View key={k} style={[s.row, i > 0 && s.border]}>
          <Text style={text.strong}>{changeFieldLabel(k)}</Text>
          <View style={s.pair}>
            <Text style={s.label}>Hiện tại</Text>
            <Text style={s.old}>{formatChangeValue(k, req.oldValues[k])}</Text>
          </View>
          <View style={s.pair}>
            <Text style={s.label}>Đề nghị</Text>
            <Text style={s.new}>{formatChangeValue(k, v)}</Text>
          </View>
        </View>
      ))}
    </View>
  );
}

const s = StyleSheet.create({
  wrap: { borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md },
  row: { paddingVertical: space.sm, gap: 2 },
  border: { borderTopWidth: 1, borderTopColor: colors.border },
  pair: { flexDirection: 'row', gap: space.sm },
  label: { width: 64, fontSize: 13, color: colors.textMuted },
  old: { flex: 1, fontSize: 14, color: colors.textMuted, textDecorationLine: 'line-through' },
  new: { flex: 1, fontSize: 14, color: colors.primary, fontWeight: '600' },
});
