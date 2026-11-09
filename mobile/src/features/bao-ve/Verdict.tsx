import type { ReactNode } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, radius, space, type IconName } from '../../ui';

export type VerdictTone = 'allow' | 'deny' | 'pending' | 'neutral';

const ICON: Record<VerdictTone, IconName> = { allow: 'checkmark-circle', deny: 'shield', pending: 'time', neutral: 'shield-checkmark' };
const MAU: Record<VerdictTone, { fg: string; bg: string }> = {
  allow: { fg: colors.success, bg: colors.successLight },
  deny: { fg: colors.danger, bg: colors.dangerLight },
  pending: { fg: colors.warning, bg: colors.warningLight },
  neutral: { fg: colors.primary, bg: colors.primaryLight },
};

/**
 * Khối kết quả lớn cho bảo vệ (quét mặt / QR / xác minh): màu + icon + chữ in hoa đọc được từ xa.
 * `score` là độ tin cậy 0..1; `actions` đặt các nút lớn Cho vào / Từ chối ngay dưới.
 */
export function Verdict({ tone, title, name, meta, score, scoreLabel = 'độ tin cậy', icon, actions, children }: {
  tone: VerdictTone; title: ReactNode; name?: ReactNode; meta?: ReactNode;
  score?: number | null; scoreLabel?: string; icon?: IconName; actions?: ReactNode; children?: ReactNode;
}) {
  const c = MAU[tone];
  return (
    <View style={[s.root, { backgroundColor: c.bg, borderColor: c.fg }]}>
      <View style={s.row}>
        <Ionicons name={icon ?? ICON[tone]} size={36} color={c.fg} />
        <View style={{ flex: 1, gap: 2 }}>
          <Text style={[s.title, { color: c.fg }]}>{title}</Text>
          {name ? <Text style={s.name}>{name}</Text> : null}
          {meta ? <Text style={s.sub}>{meta}</Text> : null}
          {typeof children === 'string' ? <Text style={s.sub}>{children}</Text> : children}
        </View>
        {score != null && <View style={{ alignItems: 'center' }}>
          <Text style={[s.score, { color: c.fg }]}>{(score * 100).toFixed(0)}%</Text>
          <Text style={s.sub}>{scoreLabel}</Text>
        </View>}
      </View>
      {actions ? <View style={s.actions}>{actions}</View> : null}
    </View>
  );
}

const s = StyleSheet.create({
  root: { borderWidth: 2, borderRadius: radius.lg, padding: space.md, gap: space.md },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.md },
  title: { fontSize: 20, fontWeight: '800', letterSpacing: 0.5 },
  name: { fontSize: 16, fontWeight: '600', color: colors.text },
  sub: { fontSize: 13, color: colors.textSecondary },
  score: { fontSize: 20, fontWeight: '700' },
  actions: { flexDirection: 'row', gap: space.sm },
});
