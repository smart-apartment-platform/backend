import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import type { CanNo } from '../api/dashboard';
import { EmptyState, Panel, colors, space } from '../ui';

/**
 * Xếp hạng căn hộ còn nợ — lollipop: đường mảnh kết thúc bằng một chấm.
 * MỘT sắc: căn đứng đầu (hoặc căn đang chạm) dùng sắc đậm, còn lại lùi về sắc nhạt.
 */
const MAU_DAM = '#be123c';
const MAU_NHAT = 'rgba(190, 18, 60, 0.22)';

export default function BieuDoNo({ ds, gioiHan = 6 }: { ds: CanNo[]; gioiHan?: number }) {
  const [chon, setChon] = useState<string | null>(null);
  const top = ds.slice(0, gioiHan);
  const lonNhat = Math.max(1, ...top.map(c => c.soTien));

  if (!ds.length) {
    return (
      <Panel title="Căn hộ còn nợ">
        {/* Trạng thái rỗng nói rõ điều gì đang đúng, không để màn trắng. */}
        <EmptyState icon="checkmark-circle-outline" title="Không căn nào còn nợ"
          description="Mọi hóa đơn đã thu đủ." />
      </Panel>
    );
  }

  return (
    <Panel title="Căn hộ còn nợ nhiều nhất">
      <Text style={s.muted}>
        {ds.length} căn còn nợ{ds.length > gioiHan ? ` — đang hiện ${gioiHan} căn đầu` : ''}
      </Text>

      <View style={{ gap: space.sm }}>
        {top.map((c, i) => {
          const pct = (c.soTien / lonNhat) * 100;
          const dauBang = i === 0;
          const mau = dauBang || chon === c.canHo ? MAU_DAM : MAU_NHAT;
          return (
            <Pressable key={c.canHo} style={s.hang} onPress={() => setChon(x => (x === c.canHo ? null : c.canHo))}
              accessibilityLabel={`${c.canHo}: ${c.soTien.toLocaleString('vi-VN')} nghìn đồng, ${c.soHoaDon} hóa đơn`}>
              <Text style={s.canHo}>{c.canHo}</Text>
              {/* Lollipop: đường 2px + chấm r=5. */}
              <View style={s.track}>
                <View style={[s.line, { width: `${pct}%`, backgroundColor: mau }]} />
                <View style={[s.dot, { backgroundColor: mau }]} />
              </View>
              <Text style={[s.tien, dauBang && { fontWeight: '700' }]}>
                {c.soTien.toLocaleString('vi-VN')}k
                <Text style={s.soHd}> · {c.soHoaDon} hđ</Text>
              </Text>
            </Pressable>
          );
        })}
      </View>

      <View style={s.foot}>
        <Text style={s.secondary}>Tổng nợ {ds.length} căn</Text>
        <Text style={s.bold}>{ds.reduce((s2, c) => s2 + c.soTien, 0).toLocaleString('vi-VN')}k</Text>
      </View>
    </Panel>
  );
}

const s = StyleSheet.create({
  muted: { fontSize: 12, color: colors.textMuted },
  secondary: { fontSize: 13, color: colors.textSecondary },
  bold: { fontSize: 14, fontWeight: '700', color: colors.text, fontVariant: ['tabular-nums'] },
  hang: { flexDirection: 'row', alignItems: 'center', gap: space.sm, minHeight: 28 },
  canHo: { width: 64, fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  track: { flex: 1, flexDirection: 'row', alignItems: 'center' },
  line: { height: 2, flexShrink: 1 },
  dot: { width: 10, height: 10, borderRadius: 5, marginLeft: -1, borderWidth: 2, borderColor: colors.surface },
  tien: { fontSize: 13, fontWeight: '600', color: colors.text, fontVariant: ['tabular-nums'] },
  soHd: { fontSize: 12, fontWeight: '500', color: colors.textMuted },
  foot: { flexDirection: 'row', justifyContent: 'space-between', borderTopWidth: StyleSheet.hairlineWidth, borderColor: colors.border, paddingTop: space.sm },
});
