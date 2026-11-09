import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import type { Invoice } from '../../api/invoices';
import { Alert, Button, HopThoai, InfoRow, colors, radius, space, text, toneColors } from '../../ui';
import { STATUS_CFG, displayStatus, formatPeriod } from './billingShared';

type Props = {
  inv: Invoice;
  acting: 'momo' | 'manual' | 'cancel' | null;
  actionErr: string;
  canPay: boolean;
  canCancel: boolean;
  onClose: () => void;
  onEdit: () => void;
  onRecordManual: () => void;
  onPayMoMo: () => void;
  onCancel: () => void;
  downloadingPdf: boolean;
  onDownloadPdf: () => void;
};

/** Chi tiết hóa đơn đang chọn: nút thao tác + "tờ hóa đơn" (web: khung bên phải trang hóa đơn). */
export function InvoiceDetail({
  inv, acting, actionErr, canPay, canCancel, onClose, onEdit, onRecordManual, onPayMoMo, onCancel, downloadingPdf, onDownloadPdf,
}: Props) {
  const st = STATUS_CFG[displayStatus(inv)];
  const c = toneColors[st.tone];

  return (
    <HopThoai title="Hóa đơn dịch vụ" onClose={onClose}
      footer={<Button title="Đóng" variant="secondary" onPress={onClose} style={{ flex: 1 }} />}>
      {inv.status === 'PROCESSING' && (
        <Alert tone="info">Đang có một đơn MoMo còn hiệu lực cho hóa đơn này.</Alert>
      )}
      <View style={s.actions}>
        <Button title="Tải PDF" icon="download-outline" variant="secondary" loading={downloadingPdf} onPress={onDownloadPdf} />
        {inv.status === 'UNPAID' && <Button title="Sửa hóa đơn" icon="create-outline" variant="secondary" onPress={onEdit} />}
        {canPay && <>
          <Button title="Ghi nhận đã thu" icon="cash-outline" variant="secondary"
            loading={acting === 'manual'} disabled={acting !== null} onPress={onRecordManual} />
          <Button title="Thanh toán MoMo" icon="phone-portrait-outline"
            loading={acting === 'momo'} disabled={acting !== null} onPress={onPayMoMo} />
        </>}
        {canCancel && <Button title="Hủy hóa đơn" icon="ban-outline" variant="danger"
          loading={acting === 'cancel'} disabled={acting !== null} onPress={onCancel} />}
      </View>

      {actionErr ? <Alert tone="danger">{actionErr}</Alert> : null}

      <View style={s.receipt}>
        <View style={{ alignItems: 'center', gap: 2 }}>
          <Ionicons name="receipt-outline" size={28} color={colors.primary} />
          <Text style={text.h2}>Hóa đơn dịch vụ</Text>
          <Text style={text.muted}>Tháng {formatPeriod(inv.period)}</Text>
        </View>

        <View>
          <InfoRow label="Căn hộ" value={inv.apartment} />
          <InfoRow label="Mã hóa đơn" value={inv.code} />
          <InfoRow label="Hạn thanh toán" value={<Text style={{ color: colors.danger, fontWeight: '500' }}>{inv.dueDate}</Text>} />
        </View>

        <View style={s.lines}>
          <View style={s.line}><Text style={text.muted}>Khoản mục</Text><Text style={text.muted}>Thành tiền</Text></View>
          {inv.items.map((item, idx) => (
            <View key={idx} style={s.line}>
              <View style={{ flex: 1 }}>
                <Text style={text.body}>{item.name}</Text>
                {item.chiSoCu != null && item.chiSoMoi != null && (
                  <Text style={text.muted}>
                    Chỉ số {item.chiSoCu.toLocaleString('vi-VN')} → {item.chiSoMoi.toLocaleString('vi-VN')}{item.donGia != null && ` × ${item.donGia.toLocaleString('vi-VN')} đ`}
                  </Text>
                )}
              </View>
              <Text style={text.strong}>{Number(item.amount).toLocaleString()}k</Text>
            </View>
          ))}
        </View>

        <View style={s.total}>
          <Text style={{ fontWeight: '700', color: colors.text }}>TỔNG CỘNG</Text>
          <Text style={{ fontSize: 20, fontWeight: '700', color: colors.primary }}>{Number(inv.total).toLocaleString()}k</Text>
        </View>

        {inv.note ? <Text style={text.body}><Text style={{ fontWeight: '700' }}>Ghi chú:</Text> {inv.note}</Text> : null}

        <View style={[s.status, { backgroundColor: c.bg }]}>
          <Ionicons name={st.icon} size={20} color={c.fg} />
          <Text style={{ color: c.fg, fontWeight: '700' }}>{st.label}</Text>
          {inv.paidDate ? <Text style={{ color: c.fg }}>({inv.paidDate})</Text> : null}
        </View>
      </View>
    </HopThoai>
  );
}

const s = StyleSheet.create({
  actions: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  receipt: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.lg, gap: space.md },
  lines: { borderTopWidth: 1, borderColor: colors.border },
  line: { flexDirection: 'row', justifyContent: 'space-between', gap: space.md, paddingVertical: 8, borderBottomWidth: 1, borderColor: colors.border },
  total: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
  status: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: space.sm, padding: space.md, borderRadius: radius.md },
});
