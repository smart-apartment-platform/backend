/** Bảng màu lấy từ biến CSS của web (frontend/src/index.css) để hai bản nhìn cùng một hệ. */
export const colors = {
  bg: '#f2f4f7',
  surface: '#ffffff',
  border: '#d9dee6',
  text: '#1c2430',
  textSecondary: '#4a5566',
  textMuted: '#6b7685',
  primary: '#1f4e8c',
  primaryLight: '#e8eef8',
  danger: '#b42318',
  dangerLight: '#fdecea',
  success: '#1e7a45',
  successLight: '#e7f4ec',
  warning: '#9a5b06',
  warningLight: '#fdf3e1',
};

export const space = { xs: 4, sm: 8, md: 12, lg: 16, xl: 24 };
export const radius = { sm: 6, md: 10, lg: 14 };

/** Cùng tên tone với bộ UI web (components/ui/primitives.tsx). */
export type Tone = 'primary' | 'success' | 'warning' | 'danger' | 'neutral';

export const toneColors: Record<Tone, { fg: string; bg: string }> = {
  neutral: { fg: colors.textSecondary, bg: '#eef1f5' },
  primary: { fg: colors.primary, bg: colors.primaryLight },
  success: { fg: colors.success, bg: colors.successLight },
  warning: { fg: colors.warning, bg: colors.warningLight },
  danger: { fg: colors.danger, bg: colors.dangerLight },
};
