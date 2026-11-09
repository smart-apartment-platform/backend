import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import Svg, { Path, Rect } from 'react-native-svg';
import { Ionicons } from '@expo/vector-icons';
import type { PhanBo, PhanBoTheoToa } from '../api/dashboard';
import { EmptyState, Panel, colors, space } from '../ui';

/**
 * Tình trạng căn hộ — cột xếp chồng, mỗi cột một tòa (bản mobile của BieuDoLapDay web).
 * Thứ tự xếp chồng CỐ Ý đặt "Trống" ở giữa: xanh↔hổ phách là cặp yếu nhất với người
 * mù màu đỏ-lục, không được kề nhau. Chạm một đoạn cột thay cho hover để xem số.
 */

const TEN: Record<keyof PhanBo, string> = {
  OCCUPIED: 'Đang ở', VACANT: 'Trống', MAINTENANCE: 'Bảo trì',
};
/** Trống ở GIỮA. Xếp từ đáy cột lên. */
const THU_TU: (keyof PhanBo)[] = ['OCCUPIED', 'VACANT', 'MAINTENANCE'];
/** Màu `--chart-*` (chế độ sáng) của web. */
const MAU: Record<keyof PhanBo, string> = {
  OCCUPIED: '#059669', VACANT: '#2f5d9c', MAINTENANCE: '#d97706',
};

const CAO = 132;   // vùng vẽ
const DAY = 24;    // cột <= 24px
const KHE = 2;     // khe màu nền tách các đoạn
const O = 44;      // bề rộng một ô tòa

export default function BieuDoLapDay({ lapDay, theoToa }: { lapDay: PhanBo; theoToa: PhanBoTheoToa[] }) {
  const [bang, setBang] = useState(false);
  const [chon, setChon] = useState<{ toa: string; k: keyof PhanBo } | null>(null);

  const tong = THU_TU.reduce((s, k) => s + lapDay[k], 0);
  const tiLe = tong ? Math.round((lapDay.OCCUPIED / tong) * 100) : 0;
  const caoNhat = Math.max(1, ...theoToa.map(t => t.tong));

  const nutBang = (
    <Pressable onPress={() => setBang(b => !b)} hitSlop={8}
      accessibilityLabel={bang ? 'Xem biểu đồ' : 'Xem dạng bảng'}>
      <Ionicons name={bang ? 'bar-chart-outline' : 'grid-outline'} size={18} color={colors.textSecondary} />
    </Pressable>
  );

  return (
    <Panel title="Tỷ lệ lấp đầy" actions={tong ? nutBang : undefined}>
      {!tong ? (
        <EmptyState icon="business-outline" title="Chưa có căn hộ nào"
          description="Thêm căn hộ ở trang Căn hộ để xem tỷ lệ lấp đầy." />
      ) : <>
        <View>
          <Text style={s.big}>{tiLe}%</Text>
          <Text style={s.muted}>{lapDay.OCCUPIED}/{tong} căn đang có người ở</Text>
        </View>

        {bang ? (
          /* Bảng: mọi giá trị đọc được không cần phân biệt màu. */
          <View>
            <View style={[s.tr, s.th]}>
              <Text style={[s.td, s.tdDau, s.thText]}>Tòa</Text>
              {THU_TU.map(k => <Text key={k} style={[s.td, s.thText]}>{TEN[k]}</Text>)}
              <Text style={[s.td, s.thText]}>Tổng</Text>
            </View>
            {theoToa.map(t => (
              <View key={t.toa} style={s.tr}>
                <Text style={[s.td, s.tdDau, s.bold]}>{t.toa}</Text>
                {THU_TU.map(k => <Text key={k} style={s.td}>{t[k]}</Text>)}
                <Text style={[s.td, s.bold]}>{t.tong}</Text>
              </View>
            ))}
            <View style={[s.tr, s.tong]}>
              <Text style={[s.td, s.tdDau, s.bold]}>Toàn khu</Text>
              {THU_TU.map(k => <Text key={k} style={[s.td, s.bold]}>{lapDay[k]}</Text>)}
              <Text style={[s.td, s.bold]}>{tong}</Text>
            </View>
          </View>
        ) : <>
          <View style={s.cot}>
            {theoToa.map(t => {
              const cao = (t.tong / caoNhat) * (CAO - 26);
              const ds = THU_TU.filter(k => t[k] > 0);
              let day = cao;   // dựng từ đáy lên
              return (
                <View key={t.toa} style={s.oToa}>
                  <Text style={s.soCot}>{t.tong}</Text>
                  <Svg width={DAY} height={cao}>
                    {ds.map((k, i) => {
                      const h = (t[k] / t.tong) * cao;
                      const y = day - h;
                      day = y;
                      const hk = Math.max(0, h - (i < ds.length - 1 ? KHE : 0));
                      const mo = chon && !(chon.toa === t.toa && chon.k === k) ? 0.45 : 1;
                      const bam = () => setChon(c => (c && c.toa === t.toa && c.k === k ? null : { toa: t.toa, k }));
                      // Đoạn trên cùng bo 4px ở đầu mút, vuông ở chân đế.
                      return i === ds.length - 1 && hk > 4
                        ? <Path key={k} fill={MAU[k]} opacity={mo} onPress={bam}
                            d={`M0 ${y + hk} V${y + 4} Q0 ${y} 4 ${y} H${DAY - 4} Q${DAY} ${y} ${DAY} ${y + 4} V${y + hk} Z`} />
                        : <Rect key={k} x={0} y={y} width={DAY} height={hk} fill={MAU[k]} opacity={mo} onPress={bam} />;
                    })}
                  </Svg>
                  <Text style={s.nhanToa}>{t.toa}</Text>
                </View>
              );
            })}
          </View>

          {chon && (
            <View style={s.tooltip}>
              <View style={[s.swatch, { backgroundColor: MAU[chon.k] }]} />
              <Text style={s.body}>
                {chon.toa} · {TEN[chon.k]}: <Text style={s.bold}>{theoToa.find(t => t.toa === chon.toa)?.[chon.k]}</Text> căn
              </Text>
            </View>
          )}

          <View style={s.legend}>
            {THU_TU.map(k => (
              <View key={k} style={s.legendItem}>
                <View style={[s.swatch, { backgroundColor: MAU[k] }]} />
                <Text style={s.body}>{TEN[k]} <Text style={s.bold}>{lapDay[k]}</Text></Text>
              </View>
            ))}
          </View>
        </>}
      </>}
    </Panel>
  );
}

const s = StyleSheet.create({
  big: { fontSize: 28, fontWeight: '700', color: colors.text },
  muted: { fontSize: 12, color: colors.textMuted },
  body: { fontSize: 13, color: colors.textSecondary },
  bold: { fontWeight: '700', color: colors.text },
  cot: { flexDirection: 'row', alignItems: 'flex-end', justifyContent: 'space-around', minHeight: CAO + 20 },
  oToa: { width: O, alignItems: 'center', gap: 4 },
  soCot: { fontSize: 12, fontWeight: '700', color: colors.text },
  nhanToa: { fontSize: 12, color: colors.textSecondary },
  tooltip: { flexDirection: 'row', alignItems: 'center', gap: space.sm, backgroundColor: colors.bg, borderRadius: 8, padding: space.sm },
  legend: { flexDirection: 'row', flexWrap: 'wrap', gap: space.md },
  legendItem: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  swatch: { width: 10, height: 10, borderRadius: 2 },
  tr: { flexDirection: 'row', paddingVertical: 6, borderBottomWidth: StyleSheet.hairlineWidth, borderColor: colors.border },
  th: { borderBottomWidth: 1 },
  thText: { fontWeight: '600', color: colors.textSecondary, fontSize: 12 },
  tong: { borderBottomWidth: 0, borderTopWidth: 1 },
  td: { flex: 1, textAlign: 'right', fontSize: 13, color: colors.text, fontVariant: ['tabular-nums'] },
  tdDau: { flex: 1.3, textAlign: 'left' },
});
