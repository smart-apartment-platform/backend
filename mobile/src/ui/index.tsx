/**
 * Bộ UI dùng chung cho app mobile — tên và props bám theo bộ UI web (components/ui) để
 * port màn hình gần như 1-1: PageHeader → Screen, Panel, Badge, Alert, EmptyState, Field…
 */
import { useState, type ReactNode } from 'react';
import {
  ActivityIndicator, Alert as RNAlert, Pressable, RefreshControl, ScrollView, StyleSheet, Text,
  TextInput, View, type StyleProp, type TextInputProps, type ViewStyle,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, radius, space, toneColors, type Tone } from './theme';

export { colors, radius, space, toneColors, type Tone };
export type IconName = keyof typeof Ionicons.glyphMap;

/** Khung màn hình cuộn được, có kéo-để-tải-lại khi truyền `onRefresh`. */
export function Screen({ children, onRefresh, refreshing = false, scroll = true }: {
  children: ReactNode; onRefresh?: () => void; refreshing?: boolean; scroll?: boolean;
}) {
  if (!scroll) return <View style={[s.screen, s.screenPad]}>{children}</View>;
  return (
    <ScrollView
      style={s.screen}
      contentContainerStyle={s.screenPad}
      keyboardShouldPersistTaps="handled"
      refreshControl={onRefresh ? <RefreshControl refreshing={refreshing} onRefresh={onRefresh} /> : undefined}
    >
      {children}
    </ScrollView>
  );
}

export function Panel({ title, icon, actions, children, style }: {
  title?: ReactNode; icon?: IconName; actions?: ReactNode; children: ReactNode; style?: StyleProp<ViewStyle>;
}) {
  return (
    <View style={[s.panel, style]}>
      {(title || actions) && (
        <View style={s.panelHead}>
          {icon && <Ionicons name={icon} size={18} color={colors.primary} />}
          {typeof title === 'string' ? <Text style={s.panelTitle}>{title}</Text> : title}
          <View style={{ flex: 1 }} />
          {actions}
        </View>
      )}
      {children}
    </View>
  );
}

export function Badge({ tone = 'primary', children }: { tone?: Tone; children: ReactNode }) {
  const c = toneColors[tone];
  return (
    <View style={[s.badge, { backgroundColor: c.bg }]}>
      <Text style={[s.badgeText, { color: c.fg }]}>{children}</Text>
    </View>
  );
}

const ALERT_TONE: Record<'danger' | 'warning' | 'success' | 'info', Tone> = {
  danger: 'danger', warning: 'warning', success: 'success', info: 'primary',
};

export function Alert({ tone = 'info', title, children, action }: {
  tone?: 'danger' | 'warning' | 'success' | 'info'; title?: ReactNode; children?: ReactNode; action?: ReactNode;
}) {
  const c = toneColors[ALERT_TONE[tone]];
  return (
    <View style={[s.alert, { backgroundColor: c.bg, borderColor: c.fg }]}>
      {title ? <Text style={[s.alertTitle, { color: c.fg }]}>{title}</Text> : null}
      {children ? <Text style={{ color: c.fg }}>{children}</Text> : null}
      {action}
    </View>
  );
}

export function EmptyState({ icon = 'file-tray-outline', title, description, action }: {
  icon?: IconName; title: ReactNode; description?: ReactNode; action?: ReactNode;
}) {
  return (
    <View style={s.empty}>
      <Ionicons name={icon} size={36} color={colors.textMuted} />
      <Text style={s.emptyTitle}>{title}</Text>
      {description ? <Text style={s.muted}>{description}</Text> : null}
      {action}
    </View>
  );
}

export function LoadingState({ label = 'Đang tải dữ liệu…' }: { label?: string }) {
  return (
    <View style={s.empty}>
      <ActivityIndicator color={colors.primary} />
      <Text style={s.muted}>{label}</Text>
    </View>
  );
}

type ButtonVariant = 'primary' | 'secondary' | 'danger' | 'ghost';

export function Button({ title, onPress, variant = 'primary', icon, disabled, loading, style }: {
  title: string; onPress?: () => void; variant?: ButtonVariant; icon?: IconName;
  disabled?: boolean; loading?: boolean; style?: StyleProp<ViewStyle>;
}) {
  const v = BUTTON[variant];
  const off = disabled || loading;
  return (
    <Pressable
      onPress={onPress}
      disabled={off}
      style={({ pressed }) => [s.button, { backgroundColor: v.bg, borderColor: v.border, opacity: off ? 0.5 : pressed ? 0.8 : 1 }, style]}
    >
      {loading ? <ActivityIndicator color={v.fg} size="small" /> : icon ? <Ionicons name={icon} size={18} color={v.fg} /> : null}
      <Text style={[s.buttonText, { color: v.fg }]}>{title}</Text>
    </Pressable>
  );
}

const BUTTON: Record<ButtonVariant, { bg: string; fg: string; border: string }> = {
  primary: { bg: colors.primary, fg: '#fff', border: colors.primary },
  secondary: { bg: colors.surface, fg: colors.text, border: colors.border },
  danger: { bg: colors.danger, fg: '#fff', border: colors.danger },
  ghost: { bg: 'transparent', fg: colors.primary, border: 'transparent' },
};

/** Ô nhập kèm nhãn và lỗi — tương ứng `<Field>` của web. */
export function Field({ label, error, hint, ...input }: TextInputProps & { label: string; error?: string | null; hint?: string }) {
  return (
    <View style={s.field}>
      <Text style={s.label}>{label}</Text>
      <TextInput
        placeholderTextColor={colors.textMuted}
        {...input}
        style={[s.input, input.multiline && { minHeight: 88, textAlignVertical: 'top' }, error ? { borderColor: colors.danger } : null, input.style]}
      />
      {error ? <Text style={s.error}>{error}</Text> : hint ? <Text style={s.hint}>{hint}</Text> : null}
    </View>
  );
}

/** Chọn một trong vài giá trị (thay `<select>` ngắn của web). */
export function Segmented<T extends string>({ value, options, onChange }: {
  value: T; options: { value: T; label: string }[]; onChange: (v: T) => void;
}) {
  return (
    <View style={s.segmented}>
      {options.map(o => (
        <Pressable key={o.value} onPress={() => onChange(o.value)} style={[s.segment, o.value === value && s.segmentOn]}>
          <Text style={[s.segmentText, o.value === value && s.segmentTextOn]}>{o.label}</Text>
        </Pressable>
      ))}
    </View>
  );
}

/** Một dòng trong danh sách: tiêu đề, dòng phụ, phần phải, bấm được. */
export function ListItem({ title, subtitle, right, icon, onPress, chevron }: {
  title: ReactNode; subtitle?: ReactNode; right?: ReactNode; icon?: IconName; onPress?: () => void; chevron?: boolean;
}) {
  return (
    <Pressable onPress={onPress} disabled={!onPress} style={({ pressed }) => [s.item, pressed && onPress ? { backgroundColor: '#f5f7fa' } : null]}>
      {icon && <Ionicons name={icon} size={20} color={colors.primary} />}
      <View style={{ flex: 1, gap: 2 }}>
        {typeof title === 'string' ? <Text style={s.itemTitle}>{title}</Text> : title}
        {typeof subtitle === 'string' ? <Text style={s.muted}>{subtitle}</Text> : subtitle}
      </View>
      {right}
      {chevron && <Ionicons name="chevron-forward" size={18} color={colors.textMuted} />}
    </Pressable>
  );
}

/** Dòng "nhãn: giá trị" trong khối thông tin. */
export function InfoRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <View style={s.infoRow}>
      <Text style={s.muted}>{label}</Text>
      {typeof value === 'string' || typeof value === 'number' ? <Text style={s.infoValue}>{value}</Text> : value}
    </View>
  );
}

/** Thay `useToast` của web: thông báo ngắn bằng hộp thoại hệ thống. */
export function toast(message: string, title = 'Thông báo') {
  RNAlert.alert(title, message);
}

/** Thay `useConfirm` của web: trả về true nếu người dùng bấm xác nhận. */
export function confirm({ title, message, confirmText = 'Đồng ý', danger }: {
  title: string; message?: string; confirmText?: string; danger?: boolean;
}): Promise<boolean> {
  return new Promise(resolve => {
    RNAlert.alert(title, message, [
      { text: 'Hủy', style: 'cancel', onPress: () => resolve(false) },
      { text: confirmText, style: danger ? 'destructive' : 'default', onPress: () => resolve(true) },
    ], { cancelable: true, onDismiss: () => resolve(false) });
  });
}

/** Nạp dữ liệu một lần + kéo để tải lại; gom state loading/lỗi lặp lại ở mọi màn. */
export function useLoader<T>(load: () => Promise<T>) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);

  const run = async (pull: boolean) => {
    if (pull) setRefreshing(true); else setLoading(true);
    try {
      setData(await load());
      setError(null);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Không tải được dữ liệu.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  };

  return { data, setData, error, loading, refreshing, reload: () => run(false), refresh: () => run(true) };
}

export const text = StyleSheet.create({
  h1: { fontSize: 22, fontWeight: '700', color: colors.text },
  h2: { fontSize: 17, fontWeight: '600', color: colors.text },
  body: { fontSize: 15, color: colors.text },
  muted: { fontSize: 13, color: colors.textMuted },
  strong: { fontSize: 15, fontWeight: '600', color: colors.text },
});

const s = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.bg },
  screenPad: { padding: space.lg, gap: space.md, paddingBottom: space.xl * 2 },
  panel: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.lg, gap: space.md },
  panelHead: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  panelTitle: { fontSize: 16, fontWeight: '600', color: colors.text },
  badge: { alignSelf: 'flex-start', paddingHorizontal: 8, paddingVertical: 3, borderRadius: 999 },
  badgeText: { fontSize: 12, fontWeight: '600' },
  alert: { borderWidth: 1, borderRadius: radius.md, padding: space.md, gap: space.xs },
  alertTitle: { fontWeight: '700' },
  empty: { alignItems: 'center', paddingVertical: space.xl, gap: space.sm },
  emptyTitle: { fontSize: 15, fontWeight: '600', color: colors.text, textAlign: 'center' },
  muted: { fontSize: 13, color: colors.textMuted },
  button: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: space.sm, minHeight: 44, paddingHorizontal: space.lg, borderRadius: radius.md, borderWidth: 1 },
  buttonText: { fontSize: 15, fontWeight: '600' },
  field: { gap: 6 },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  input: { minHeight: 44, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, paddingVertical: 10, fontSize: 15, color: colors.text, backgroundColor: colors.surface },
  error: { fontSize: 12, color: colors.danger },
  hint: { fontSize: 12, color: colors.textMuted },
  segmented: { flexDirection: 'row', backgroundColor: '#eef1f5', borderRadius: radius.md, padding: 3, gap: 3 },
  segment: { flex: 1, paddingVertical: 8, alignItems: 'center', borderRadius: radius.sm },
  segmentOn: { backgroundColor: colors.surface },
  segmentText: { fontSize: 13, color: colors.textSecondary, fontWeight: '500' },
  segmentTextOn: { color: colors.primary, fontWeight: '700' },
  item: { flexDirection: 'row', alignItems: 'center', gap: space.md, paddingVertical: space.md },
  itemTitle: { fontSize: 15, fontWeight: '600', color: colors.text },
  infoRow: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', gap: space.md, paddingVertical: 6 },
  infoValue: { fontSize: 15, color: colors.text, fontWeight: '500', flexShrink: 1, textAlign: 'right' },
});

export { HopThoai } from './HopThoai';
export { AnhXacThuc } from './AnhXacThuc';
export { ChonMot } from './ChonMot';
export { usePoll } from './usePoll';
