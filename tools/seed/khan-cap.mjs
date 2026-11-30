// Seed SOS: các ca khẩn cấp đã xử lý xong / cư dân tự hủy (không để ca đang mở làm bật còi trên màn hình bảo vệ).
import { log, login, step } from './lib.mjs';

const CA = [
  { user: 'tam.ly', type: 'MEDICAL', note: 'Bố tôi bị chóng mặt, tụt huyết áp, cần người hỗ trợ đưa xuống sảnh', dich: 'RESOLVED',
    ketQua: 'Bảo vệ hỗ trợ đưa xuống sảnh, gia đình đã gọi taxi đưa đi bệnh viện' },
  { user: 'yen.huynh', type: 'GAS_LEAK', note: 'Ngửi thấy mùi gas ở hành lang tầng 4', dich: 'RESOLVED',
    ketQua: 'Kiểm tra phát hiện bình gas căn A1-1104 hở van, đã khóa van và mở cửa thông gió' },
  { user: 'phuc.mai', type: 'OTHER', note: 'Bấm nhầm', dich: 'CANCELLED' },
];

export async function seed() {
  const bv = await login('hung.le');
  for (const c of CA) {
    await step(`SOS ${c.user}`, async () => {
      const api = await login(c.user);
      if (await api.get('/residence/resident/emergencies/active').catch(() => null)) return;
      const e = await api.post('/residence/resident/emergencies', { type: c.type, note: c.note });
      if (c.dich === 'CANCELLED') { await api.post(`/residence/resident/emergencies/${e.id}/cancel`); }
      else {
        await bv.post(`/residence/emergencies/${e.id}/acknowledge`);
        await bv.post(`/residence/emergencies/${e.id}/resolve`, { note: c.ketQua });
      }
      log(`+ SOS ${c.type} ${c.user} -> ${c.dich}`);
    });
  }
}
