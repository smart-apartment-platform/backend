import { useState } from 'react';
import { Text } from 'react-native';
import { billingReportsApi } from '../../api/billingReports';
import { Alert, Button, Field, HopThoai, text, toast } from '../../ui';
import { doiLoi } from './billingShared';

/** "YYYY-MM" của tháng hiện tại lùi `lui` tháng. */
function ky(lui = 0): string {
  const d = new Date();
  d.setDate(1);
  d.setMonth(d.getMonth() - lui);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

const KY_HOP_LE = /^\d{4}-(0[1-9]|1[0-2])$/;

/**
 * Xuất báo cáo thu phí Excel theo KỲ hóa đơn (gồm hai đầu). Mặc định 12 kỳ gần nhất, giống
 * mặc định của backend.
 */
export function ReportModal({ onClose }: { onClose: () => void }) {
  const [from, setFrom] = useState(() => ky(11));
  const [to, setTo] = useState(() => ky());
  const [dangTai, setDangTai] = useState(false);
  const [loi, setLoi] = useState('');

  // Web dùng <input type="month">; ở đây gõ tay nên kiểm thêm định dạng.
  const sai = !KY_HOP_LE.test(from) || !KY_HOP_LE.test(to) ? 'Chọn đủ từ kỳ và đến kỳ.' : from > to ? 'Từ kỳ phải trước hoặc bằng đến kỳ.' : '';

  const tai = async () => {
    if (sai) return;
    setDangTai(true); setLoi('');
    try {
      await billingReportsApi.taiDoanhThu(from, to);
      toast('Đã tải báo cáo thu phí.');
      onClose();
    } catch (e) { setLoi(doiLoi(e)); } finally { setDangTai(false); }
  };

  return (
    <HopThoai title="Xuất báo cáo thu phí" onClose={onClose}
      footer={<>
        <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title={dangTai ? 'Đang xuất…' : 'Tải Excel'} icon="document-text-outline" loading={dangTai}
          disabled={!!sai} onPress={() => void tai()} style={{ flex: 1 }} />
      </>}>
      <Text style={text.muted}>
        Báo cáo gồm ba trang: tổng hợp theo kỳ, công nợ theo căn hộ và chi tiết hóa đơn. Hóa đơn đã hủy không tính vào tổng.
      </Text>
      <Field label="Từ kỳ (YYYY-MM) *" value={from} onChangeText={setFrom} placeholder="2026-01" />
      <Field label="Đến kỳ (YYYY-MM) *" value={to} onChangeText={setTo} placeholder="2026-12" />
      {sai ? <Alert tone="warning">{sai}</Alert> : null}
      {loi ? <Alert tone="danger" title="Không xuất được báo cáo">{loi}</Alert> : null}
    </HopThoai>
  );
}
