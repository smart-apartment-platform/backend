import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import Svg, { Circle } from 'react-native-svg';
import { EmptyState, Panel, colors, space } from '../ui';

/**
 * Thu phí — biểu đồ tròn (donut) hai phần. Tỷ lệ là SỐ TO Ở GIỮA, cả hai giá trị tiền đều
 * in ra bên dưới — vòng tròn để nhìn nhanh, con số mới là thứ để đọc.
 * Màu teal ↔ hổ phách (không dùng xanh lá↔hổ phách vì dễ nhầm với người mù màu đỏ-lục).
 */

type Phan = 'daThu' | 'chuaThu';

const TEN: Record<Phan, string> = { daThu: 'Đã thu', chuaThu: 'Chưa thu' };
const MAU: Record<Phan, string> = { daThu: '#0d9488', chuaThu: '#d97706' };

const R = 52;          // bán kính đường tâm vòng
const DAY = 18;        // độ dày vòng
const KHE = 3;         // khe hở màu nền giữa hai cung, tính theo chu vi
const CHU_VI = 2 * Math.PI * R;

export default function BieuDoThuPhi({ daThu, chuaThu }: { daThu: number; chuaThu: number }) {
  const [chon, setChon] = useState<Phan | null>(null);
  const tong = daThu + chuaThu;
  const pct = (v: number) => (tong ? (v / tong) * 100 : 0);
  const tiLeThu = Math.round(pct(daThu));

  const cung = (phan: Phan, giaTri: number, batDau: number) => {
    const dai = Math.max(0, (giaTri / (tong || 1)) * CHU_VI - KHE);
    return (
      <Circle
        key={phan}
        cx="60" cy="60" r={R} fill="none"
        stroke={MAU[phan]} strokeWidth={DAY}
        strokeDasharray={[dai, CHU_VI - dai]}
        strokeDashoffset={-batDau}
        opacity={chon && chon !== phan ? 0.45 : 1}
        onPress={() => setChon(c => (c === phan ? null : phan))}
      />
    );
  };

  if (!tong) {
    return (
      <Panel title="Thu phí">
        <EmptyState icon="receipt-outline" title="Chưa có hóa đơn nào"
          description="Khi phát hành hóa đơn, tỷ lệ đã thu sẽ hiện ở đây." />
      </Panel>
    );
  }

  return (
    <Panel title="Thu phí">
      <View style={s.row}>
        <View style={s.donut}>
          <Svg width={120} height={120} viewBox="0 0 120 120">
            {cung('daThu', daThu, 0)}
            {cung('chuaThu', chuaThu, (daThu / tong) * CHU_VI)}
          </Svg>
          {/* Con số nằm giữa mới là thứ để đọc — vòng tròn chỉ để nhìn nhanh. */}
          <View style={s.center} pointerEvents="none">
            <Text style={s.big}>{tiLeThu}%</Text>
            <Text style={s.muted}>đã thu</Text>
          </View>
        </View>

        {/* Cả hai giá trị luôn hiển thị — không giấu sau thao tác chạm. */}
        <View style={{ flex: 1, gap: space.sm }}>
          {(['daThu', 'chuaThu'] as Phan[]).map(k => {
            const v = k === 'daThu' ? daThu : chuaThu;
            return (
              <View key={k} style={s.dong}>
                <View style={[s.swatch, { backgroundColor: MAU[k] }]} />
                <Text style={s.secondary}>{TEN[k]}</Text>
                <View style={{ flex: 1 }} />
                <Text style={s.bold}>{v.toLocaleString('vi-VN')}k</Text>
                <Text style={s.pct}>{Math.round(pct(v))}%</Text>
              </View>
            );
          })}
          <View style={s.foot}>
            <Text style={s.secondary}>Tổng phát hành</Text>
            <Text style={s.bold}>{tong.toLocaleString('vi-VN')}k</Text>
          </View>
        </View>
      </View>
    </Panel>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: space.lg },
  donut: { width: 120, height: 120 },
  center: { position: 'absolute', top: 0, left: 0, right: 0, bottom: 0, alignItems: 'center', justifyContent: 'center' },
  big: { fontSize: 24, fontWeight: '700', color: colors.text },
  muted: { fontSize: 11, color: colors.textMuted },
  secondary: { fontSize: 13, color: colors.textSecondary },
  bold: { fontSize: 13, fontWeight: '700', color: colors.text, fontVariant: ['tabular-nums'] },
  pct: { width: 34, textAlign: 'right', fontSize: 12, color: colors.textMuted, fontVariant: ['tabular-nums'] },
  dong: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  swatch: { width: 10, height: 10, borderRadius: 2 },
  foot: { flexDirection: 'row', justifyContent: 'space-between', borderTopWidth: StyleSheet.hairlineWidth, borderColor: colors.border, paddingTop: space.sm },
});
