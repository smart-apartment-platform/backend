import { useState } from 'react';
import type { ImportResult } from '../../api/excel';
import { ExcelImportModal } from '../../components/ExcelImportModal';
import { Field } from '../../ui';

const kyHienTai = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
};

/**
 * Nhập chỉ số điện nước theo kỳ: file mẫu điền sẵn danh sách căn + chỉ số cũ của kỳ đó, nên
 * mẫu và lệnh nhập cùng gửi `period`. Đổi kỳ là phải kiểm tra lại (ExcelImportModal tự lo).
 */
export function MeterImportModal({ onClose, onDone }: { onClose: () => void; onDone: (r: ImportResult) => void }) {
  const [period, setPeriod] = useState(kyHienTai);
  const hopLe = /^\d{4}-(0[1-9]|1[0-2])$/.test(period);

  return (
    <ExcelImportModal
      title="Nhập chỉ số điện nước"
      importPath="/billing/meter-readings/import"
      templatePath="/billing/meter-readings/import-template.xlsx"
      templateFileName={`mau-chi-so-dien-nuoc_${period}.xlsx`}
      params={{ period }}
      blockedReason={hopLe ? undefined : 'Chọn kỳ (tháng/năm) trước.'}
      description="Cột: Mã căn hộ, Loại (Điện/Nước), Chỉ số cũ, Chỉ số mới. Ghi vào hóa đơn kỳ đã chọn: hóa đơn chưa thanh toán được thêm/thay dòng điện nước, căn chưa có hóa đơn sẽ được tạo mới."
      extra={
        // Thay `<input type="month">` của web: ô chữ dạng YYYY-MM.
        <Field label="Kỳ hóa đơn *" value={period} onChangeText={setPeriod} placeholder="YYYY-MM"
          keyboardType="numbers-and-punctuation" maxLength={7}
          error={hopLe ? undefined : 'Nhập kỳ dạng YYYY-MM, vd 2026-11.'} />
      }
      onClose={onClose}
      onDone={onDone}
    />
  );
}
