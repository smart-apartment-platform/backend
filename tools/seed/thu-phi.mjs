// Seed thu phí: hóa đơn 6 kỳ gần nhất cho mọi căn đang có người ở.
//   Kỳ cũ (từ 5 tới 2 tháng trước): gần như đã thu đủ, vài căn còn nợ kéo dài.
//   Kỳ trước: phần lớn đã trả, một số căn quá hạn.  Kỳ này: khoảng một nửa đã trả.
// Hóa đơn sinh qua /invoices/generate (đã chống trùng theo căn + kỳ); thanh toán chỉ thu PHẦN CÒN THIẾU.
import { randomUUID } from 'node:crypto';
import { BASE, all, log, login, step } from './lib.mjs';
import { CAN_CO_NGUOI } from './core.mjs';

// Căn nợ: căn -> các kỳ (offset tháng) chưa trả.
const NO = {
  'A1-1001': [-1, 0], 'A1-303': [-2, -1, 0], 'A1-1104': [-1, 0], 'A1-702': [-1, 0], 'A1-1403': [0],
};
// Kỳ này: các căn có chỉ số chẵn trong danh sách đã trả (mô phỏng người trả sớm, người chờ hạn).
const daTraKyNay = (can, i) => !NO[can]?.includes(0) && (i % 2 === 0 || ['A1-101', 'A1-202', 'A1-1405'].includes(can));

const ky = offsetThang => {
  const d = new Date(); d.setDate(1); d.setMonth(d.getMonth() + offsetThang);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
};

// Client của lib không gửi header tùy ý; ghi nhận thanh toán bắt buộc Idempotency-Key.
async function thuTay(api, invoiceId, amount) {
  await new Promise(r => setTimeout(r, 150));
  const res = await fetch(`${BASE}/billing/invoices/${invoiceId}/payments`, {
    method: 'POST',
    headers: { authorization: `Bearer ${api.token}`, 'content-type': 'application/json', 'idempotency-key': randomUUID() },
    body: JSON.stringify({ amount }),
  });
  if (!res.ok) throw new Error(`thu tay ${invoiceId} -> ${res.status}: ${await res.text()}`);
}

export async function seed() {
  const ql = await login('thang.ngo');
  const OFFSETS = [-5, -4, -3, -2, -1, 0];

  for (const off of OFFSETS) {
    const period = ky(off);
    await step(`sinh hóa đơn ${period}`, async () => {
      const g = await ql.post('/billing/invoices/generate', { period, dueDate: `${period}-25`, apartmentCodes: CAN_CO_NGUOI });
      if (g.created) log(`+ ${g.created} hóa đơn kỳ ${period}`);
    });
  }

  const ds = await step('ds hóa đơn', () => all(ql, '/billing/invoices')) ?? [];
  let n = 0;
  for (const [i, can] of CAN_CO_NGUOI.entries()) {
    for (const off of OFFSETS) {
      const traRoi = off === 0 ? daTraKyNay(can, i) : !NO[can]?.includes(off);
      if (!traRoi) continue;
      const inv = ds.find(x => x.apartmentCode === can && x.period === ky(off));
      if (!inv || inv.status === 'PAID' || inv.status === 'CANCELLED') continue;
      const conThieu = inv.totalAmount - inv.payments.reduce((s, p) => s + p.amount, 0);
      if (conThieu <= 0) continue;
      await step(`thu ${can} ${inv.period}`, () => thuTay(ql, inv.id, conThieu));
      n++;
    }
  }
  log(`+ ghi nhận ${n} khoản thanh toán`);
  log('thu-phi: xong');
}
