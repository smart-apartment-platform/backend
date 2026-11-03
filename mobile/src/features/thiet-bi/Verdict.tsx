import type { ReactNode } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, radius, space, toneColors, type IconName, type Tone } from '../../ui';

export type VerdictTone = 'allow' | 'deny' | 'pending' | 'neutral';

const ICON: Record<VerdictTone, IconName> = { allow: 'checkmark-circle', deny: 'shield-outline', pending: 'time-outline', neutral: 'shield-checkmark-outline' };
const MAU: Record<VerdictTone, Tone> = { allow: 'success', deny: 'danger', pending: 'warning', neutral: 'neutral' };

/**
 * Khối kết quả lớn cho bảo vệ (quét mặt / QR / xác minh): màu + icon + chữ in hoa đọc được từ xa.
 * `score` là độ tin cậy 0..1; `actions` đặt các nút lớn Cho vào / Từ chối ngay dưới.
 */
export function Verdict({ tone, title, name, meta, score, scoreLabel = 'độ tin cậy', icon, actions, compact, children }: {
  tone: VerdictTone; title: ReactNode; name?: ReactNode; meta?: ReactNode;
  score?: number | null; scoreLabel?: string; icon?: IconName | ReactNode; actions?: ReactNode; compact?: boolean; children?: ReactNode;
}) {
  const c = toneColors[MAU[tone]];
  const bieuTuong = icon === undefined || typeof icon === 'string'
    ? <Ionicons name={(icon as IconName | undefined) ?? ICON[tone]} size={compact ? 28 : 40} color={c.fg} />
    : icon;
  return (
    <View style={[s.root, { backgroundColor: c.bg, borderColor: c.fg }]}>
      <View style={s.row}>
        {bieuTuong}
        <View style={s.body}>
          {typeof title === 'string' ? <Text style={[compact ? s.titleSm : s.title, { color: c.fg }]}>{title}</Text> : title}
          {name ? typeof name === 'string' ? <Text style={s.name}>{name}</Text> : name : null}
          {meta ? <Text style={s.sub}>{meta}</Text> : null}
          {children}
        </View>
        {score != null && <View style={s.score}>
          <Text style={[s.scoreNum, { color: c.fg }]}>{(score * 100).toFixed(0)}%</Text>
          <Text style={s.sub}>{scoreLabel}</Text>
        </View>}
      </View>
      {actions ? <View style={s.actions}>{actions}</View> : null}
    </View>
  );
}

export const verdictStyles = StyleSheet.create({
  meta: { fontSize: 12, color: colors.textSecondary },
});

const s = StyleSheet.create({
  root: { borderWidth: 1, borderRadius: radius.md, padding: space.md, gap: space.md },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.md },
  body: { flex: 1, gap: 2 },
  title: { fontSize: 22, fontWeight: '800', letterSpacing: 0.5 },
  titleSm: { fontSize: 15, fontWeight: '800', letterSpacing: 0.5 },
  name: { fontSize: 16, fontWeight: '600', color: colors.text },
  sub: { fontSize: 12, color: colors.textSecondary },
  score: { alignItems: 'center' },
  scoreNum: { fontSize: 20, fontWeight: '800' },
  actions: { flexDirection: 'row', gap: space.sm },
});
