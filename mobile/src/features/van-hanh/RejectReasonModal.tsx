import { useState, type ReactNode } from 'react';
import { Text } from 'react-native';
import { Button, Field, HopThoai, colors } from '../../ui';

/**
 * Hộp thoại từ chối có ô nhập lý do. Lý do bắt buộc (bỏ trống thì không gửi).
 */
export function RejectReasonModal({ title, message, hint, confirmText = 'Từ chối', onClose, onConfirm }: {
  title: string;
  message?: ReactNode;
  hint?: string;
  confirmText?: string;
  onClose: () => void;
  onConfirm: (reason: string) => void;
}) {
  const [reason, setReason] = useState('');
  const trimmed = reason.trim();
  const submit = () => {
    if (!trimmed) return;
    onConfirm(trimmed);
    onClose();
  };
  return (
    <HopThoai title={title} onClose={onClose} footer={<>
      <Button variant="secondary" title="Hủy" onPress={onClose} style={{ flex: 1 }} />
      <Button variant="danger" icon="close-circle-outline" title={confirmText} disabled={!trimmed} onPress={submit} style={{ flex: 1 }} />
    </>}>
      {message ? typeof message === 'string' ? <Text style={{ color: colors.textSecondary }}>{message}</Text> : message : null}
      <Field label="Lý do từ chối *" hint={hint} multiline value={reason} onChangeText={setReason} autoFocus />
    </HopThoai>
  );
}
