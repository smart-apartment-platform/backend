import type { ReactNode } from 'react';
import { StyleSheet, View } from 'react-native';
import { ApiError } from '../../api/client';
import { colors, radius, space } from '../../ui';

export const loiCua = (e: unknown) => (e instanceof ApiError ? e.detail : 'Không gọi được máy chủ');

/** `HH:mm` hợp lệ — thay `<input type="time">` của web. */
export const laGio = (s: string) => /^([01]\d|2[0-3]):[0-5]\d$/.test(s);
/** `YYYY-MM-DD` — thay `<input type="date">` của web. */
export const laNgay = (s: string) => /^\d{4}-\d{2}-\d{2}$/.test(s);

export const gio = (iso: string | null) =>
  iso ? new Date(iso).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' }) : '';

/** Thẻ một dòng dữ liệu (thay `<tr>` của bảng web); `tat` = mờ đi như `.tt-off`. */
export function The({ children, tat }: { children: ReactNode; tat?: boolean }) {
  return <View style={[s.the, tat && { opacity: 0.55 }]}>{children}</View>;
}

/** Hàng ngang xuống dòng được (nút thao tác, bộ lọc). */
export function Hang({ children }: { children: ReactNode }) {
  return <View style={s.hang}>{children}</View>;
}

const s = StyleSheet.create({
  the: { borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.md, gap: space.xs, backgroundColor: colors.surface },
  hang: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: space.sm },
});
