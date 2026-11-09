// Seed thu phí: hóa đơn kỳ trước + kỳ này cho 3 căn có người ở.
//   S1-101 (cư dân A): đã trả kỳ trước, kỳ này chưa trả
//   S1-202 (cư dân B): trả hết
//   S2-301 (cư dân C): nợ cả hai kỳ, kỳ trước quá hạn (hạn ngày 25 tháng trước)
// Hóa đơn sinh qua /invoices/generate (đã chống trùng theo căn + kỳ); thanh toán chỉ thu PHẦN CÒN THIẾU.
import { randomUUID } from 'node:crypto';
import { BASE, all, log, login, step } from './lib.mjs';

const CAN = ['S1-101', 'S1-202', 'S2-301'];
const DA_TRA = { 'S1-101': ['truoc'], 'S1-202': ['truoc', 'nay'], 'S2-301': [] };

const ky = offsetThang => {
  const d = new Date(); d.setDate(1); d.setMonth(d.getMonth() + offsetThang);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
};

// Client của lib không gửi header tùy ý; ghi nhận thanh toán bắt buộc Idempotency-Key.
async function thuTay(api, invoiceId, amount) {
  await new Promise(r => setTimeout(r, 200));
  const res = await fetch(`${BASE}/billing/invoices/${invoiceId}/payments`, {
    method: 'POST',
    headers: { authorization: `Bearer ${api.token}`, 'content-type': 'application/json', 'idempotency-key': randomUUID() },
    body: JSON.stringify({ amount }),
  });
  if (!res.ok) throw new Error(`thu tay ${invoiceId} -> ${res.status}: ${await res.text()}`);
}

export async function seed() {
  const ql = await login('seed.quanly');
  const KY = { truoc: ky(-1), nay: ky(0) };

  for (const [nhan, period] of Object.entries(KY)) {
    await step(`sinh hóa đơn ${period}`, async () => {
      const g = await ql.post('/billing/invoices/generate', { period, dueDate: `${period}-25`, apartmentCodes: CAN });
      if (g.created) log(`+ ${g.created} hóa đơn kỳ ${period} (${nhan})`);
    });
  }

  const ds = await step('ds hóa đơn', () => all(ql, '/billing/invoices')) ?? [];
  for (const can of CAN) {
    for (const nhan of DA_TRA[can]) {
      const inv = ds.find(i => i.apartmentCode === can && i.period === KY[nhan]);
      if (!inv || inv.status === 'PAID' || inv.status === 'CANCELLED') continue;
      const conThieu = inv.totalAmount - inv.payments.reduce((s, p) => s + p.amount, 0);
      if (conThieu <= 0) continue;
      await step(`thu tay ${can} ${inv.period}`, async () => {
        await thuTay(ql, inv.id, conThieu);
        log(`+ thu tay ${can} kỳ ${inv.period}: ${conThieu.toLocaleString('vi-VN')}đ`);
      });
    }
  }
  log('thu-phi: xong');
}
