import { useState, type ReactNode } from 'react';
import { Text } from 'react-native';
import { Button, Field, HopThoai, text } from '../../ui';

/**
 * Hộp thoại từ chối có ô nhập lý do (bản sao `RejectReasonModal` web).
 * Lý do bắt buộc — bỏ trống thì không gửi.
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
      <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
      <Button title={confirmText} variant="danger" icon="close-circle-outline" disabled={!trimmed} onPress={submit} style={{ flex: 1 }} />
    </>}>
      {message ? <Text style={text.body}>{message}</Text> : null}
      <Field label="Lý do từ chối *" hint={hint} multiline value={reason} onChangeText={setReason} />
    </HopThoai>
  );
}
