import type { ReactNode } from 'react';
import { Modal, ScrollView, StyleSheet, Text, View } from 'react-native';
import { colors, space } from './theme';

/** Thay `<Modal>` của web: trang trượt lên, tiêu đề + nội dung cuộn được + hàng nút cuối. */
export function HopThoai({ title, onClose, children, footer }: {
  title: string; onClose: () => void; children: ReactNode; footer?: ReactNode;
}) {
  return (
    <Modal visible animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
      <ScrollView style={s.root} contentContainerStyle={s.body} keyboardShouldPersistTaps="handled" automaticallyAdjustKeyboardInsets>
        <Text style={s.title}>{title}</Text>
        {children}
        {footer ? <View style={s.footer}>{footer}</View> : null}
      </ScrollView>
    </Modal>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  body: { padding: space.lg, gap: space.md, paddingBottom: space.xl * 2 },
  title: { fontSize: 18, fontWeight: '700', color: colors.text },
  footer: { flexDirection: 'row', gap: space.sm, marginTop: space.sm },
});
