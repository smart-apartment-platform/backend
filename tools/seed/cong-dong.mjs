// Seed cộng đồng: tiện ích + đặt chỗ, phản ánh ở nhiều trạng thái, thông báo chung, lịch bảo trì.
// Idempotent: tìm theo tên/tiêu đề trước khi tạo; bản ghi đã có thì chỉ đẩy tiếp tới trạng thái đích.
import { ensure, log, login, luc, ngay, step } from './lib.mjs';

const R = '/residence/resident';

const TIEN_ICH = [
  { name: 'Phòng gym', description: 'Phòng tập thể hình với máy chạy bộ, tạ và xe đạp tập.', location: 'Tầng 2 tòa A1',
    openTime: '06:00', closeTime: '22:00', bookingRequired: true, imageUrl: 'https://images.unsplash.com/photo-1534438327276-14e5300c3a48' },
  { name: 'Hồ bơi', description: 'Hồ bơi ngoài trời có cứu hộ trực, khu vực riêng cho trẻ em.', location: 'Tầng 5 khối đế',
    openTime: '06:00', closeTime: '21:00', bookingRequired: true, imageUrl: 'https://images.unsplash.com/photo-1576013551627-0cc20b96c2a7' },
  { name: 'Phòng sinh hoạt chung', description: 'Phòng 40 chỗ cho họp tổ dân phố, sinh nhật, lớp năng khiếu.', location: 'Tầng 1 tòa A1',
    openTime: '08:00', closeTime: '22:00', bookingRequired: true, imageUrl: 'https://images.unsplash.com/photo-1517457373958-b7bdd4587205' },
];

// Đặt chỗ: mỗi cư dân một lịch sắp tới; chưa có lịch còn hiệu lực (ngày >= hôm nay, chưa hủy) mới tạo.
const DAT_CHO = [
  { user: 'hai.nguyen', facility: 'Hồ bơi', offset: 1, startTime: '07:00', endTime: '08:00', duyet: true },
  { user: 'ngoc.hoang', facility: 'Phòng sinh hoạt chung', offset: 4, startTime: '18:00', endTime: '21:00', duyet: false },
  { user: 'khanh.do', facility: 'Phòng gym', offset: 2, startTime: '06:00', endTime: '07:00', duyet: false },
  { user: 'long.vu', facility: 'Hồ bơi', offset: 2, startTime: '17:00', endTime: '18:00', duyet: true },
  { user: 'yen.huynh', facility: 'Phòng sinh hoạt chung', offset: 6, startTime: '09:00', endTime: '11:00', duyet: true },
  { user: 'bao.lam', facility: 'Phòng gym', offset: 1, startTime: '19:00', endTime: '20:30', duyet: true },
  { user: 'trang.bui', facility: 'Phòng gym', offset: 3, startTime: '06:00', endTime: '07:00', duyet: false },
];

// Trạng thái đích: NEW | PROCESSING | DONE | CANCELLED (cư dân tự hủy).
const PHAN_ANH = [
  { user: 'khanh.do', title: 'Rò nước nhà tắm', category: 'NUOC', detail: 'Ống nước dưới lavabo nhà tắm rò rỉ, nước đọng ra sàn.',
    dich: 'DONE', ghiChu: 'Đã thay gioăng, hết rò', rating: 5, comment: 'Thợ đến nhanh, xử lý gọn' },
  { user: 'hai.nguyen', title: 'Bóng đèn hành lang tầng 1 bị cháy', category: 'DIEN', detail: 'Đèn trước cửa căn A1-101 tắt hẳn từ tối qua, hành lang rất tối.',
    dich: 'NEW' },
  { user: 'ngoc.hoang', title: 'Điều hòa phòng ngủ chảy nước', category: 'THIET_BI', detail: 'Dàn lạnh nhỏ nước xuống giường, nghi tắc ống thoát nước ngưng.',
    dich: 'PROCESSING', ghiChu: 'Đã hẹn thợ điện lạnh chiều mai', phanCong: { priority: 'HIGH', hanNgay: 2 } },
  { user: 'hai.nguyen', title: 'Thang máy số 2 kêu to khi lên xuống', category: 'THANG_MAY', detail: 'Thang số 2 tòa A1 rung và có tiếng rít khi qua tầng 3–4.',
    dich: 'DONE', ghiChu: 'Đơn vị bảo trì đã tra dầu ray và cân chỉnh cabin', rating: 4, comment: 'Đã êm hơn, mong kiểm tra định kỳ' },
  { user: 'viet.dang', title: 'Nước máy có màu vàng đục', category: 'NUOC', detail: 'Sáng nay vòi nước bếp căn A1-606 ra nước vàng, để một lúc mới trong.',
    dich: 'PROCESSING', ghiChu: 'Kỹ thuật đang xúc rửa bồn nước mái tòa A1', phanCong: { priority: 'NORMAL', hanNgay: 1 } },
  { user: 'yen.huynh', title: 'Xe máy để sai chỗ ở hầm B1', category: 'KHAC', detail: 'Có xe máy đậu chắn lối đi bộ cạnh thang máy hầm B1 nhiều ngày.',
    dich: 'NEW' },
  { user: 'nhung.cao', title: 'Cửa từ sảnh phụ đóng chậm', category: 'THIET_BI', detail: 'Cửa từ sảnh phụ tòa A1 đóng rất chậm, đôi khi không tự khóa lại.',
    dich: 'DONE', ghiChu: 'Đã thay bản lề thủy lực cửa sảnh', rating: 5, comment: 'Xử lý trong ngày, cảm ơn ban quản lý' },
  { user: 'phuc.mai', title: 'Hành lang tầng 5 tòa A1 chưa được lau', category: 'VE_SINH', detail: 'Hai ngày nay hành lang tầng 5 không thấy nhân viên vệ sinh lau dọn.',
    dich: 'DONE', ghiChu: 'Đã nhắc đơn vị vệ sinh bổ sung lịch lau tầng 5', rating: 3, comment: 'Đã sạch hơn nhưng nên duy trì đều' },
  { user: 'khanh.do', title: 'Tiếng ồn khoan đục sau 22h', category: 'TIENG_ON', detail: 'Căn tầng trên khoan tường sau 22h nhiều ngày liền.',
    dich: 'CANCELLED' },
];

const THONG_BAO_THEM = [
  { title: 'Lịch họp cư dân quý IV', content: 'Ban quản lý tổ chức họp cư dân lúc 19h30 thứ Bảy tuần sau tại phòng sinh hoạt chung tòa A1. Nội dung: báo cáo thu chi quý III và kế hoạch bảo trì cuối năm.' },
  { title: 'Kiểm tra hệ thống phòng cháy chữa cháy', content: 'Đơn vị PCCC kiểm tra chuông báo cháy và vòi chữa cháy từ 9h–11h thứ Năm. Chuông có thể kêu thử trong vài phút, cư dân không cần di chuyển.' },
];

const THONG_BAO = [
  { title: 'Phun thuốc diệt muỗi toàn khu', content: 'Sáng Chủ nhật tuần này từ 7h–10h, đơn vị vệ sinh phun thuốc phòng sốt xuất huyết tại hành lang, sân vườn. Cư dân vui lòng đóng cửa sổ và trông trẻ nhỏ.' },
  { title: 'Quy định giờ sử dụng hồ bơi', content: 'Hồ bơi mở cửa 6h–21h, trẻ dưới 12 tuổi phải có người lớn đi kèm. Vui lòng đặt lịch trước trên ứng dụng vào khung giờ cao điểm 17h–19h.' },
  { title: 'Hạn đóng phí dịch vụ hằng tháng', content: 'Phí quản lý, phí dịch vụ được thanh toán trước ngày 25 hằng tháng qua MoMo trên ứng dụng hoặc tại văn phòng ban quản lý. Quá hạn hệ thống sẽ gửi nhắc nợ.' },
];

const LICH = [
  { loai: 'BAO_TRI', tieuDe: 'Bảo trì thang máy số 2 tòa A1', noiDung: 'Thang máy số 2 tạm dừng để bảo dưỡng định kỳ, vui lòng dùng thang số 1.',
    offset: 5, tu: 8, den: 12, phamVi: 'TOA', toa: 'A1' },
  { loai: 'CAT_DIEN', tieuDe: 'Cắt điện bảo dưỡng trạm biến áp', noiDung: 'Điện lực cắt điện toàn khu để bảo dưỡng trạm biến áp, thang máy và bơm nước ngừng hoạt động.',
    offset: 8, tu: 13, den: 16, phamVi: 'TOAN_TOA' },
];

export async function seed(_admin, ctx) {
  const ql = await login('huong.tran');
  const cd = {};
  for (const u of new Set([...DAT_CHO.map(x => x.user), ...PHAN_ANH.map(x => x.user)])) cd[u] = await login(u);

  // --- Tiện ích ---
  const facs = await step('ds tiện ích', () => ql.get(`${R}/admin/facilities`)) ?? [];
  const tienIch = {};
  for (const t of TIEN_ICH) {
    const f = await step(`tiện ích ${t.name}`, () => ensure(`tiện ích ${t.name}`, facs, x => x.name === t.name,
      () => ql.post(`${R}/admin/facilities`, t)));
    if (!f) continue;
    if (f.active === false) await step(`bật ${t.name}`, () => ql.post(`${R}/admin/facilities/${f.id}/activate`));
    tienIch[t.name] = f.id;
  }

  // --- Đặt chỗ ---
  for (const b of DAT_CHO) {
    const fid = tienIch[b.facility];
    if (!fid) continue;
    await step(`đặt chỗ ${b.user} ${b.facility}`, async () => {
      const mine = await cd[b.user].get(`${R}/bookings`);
      let bk = mine.find(x => x.facilityId === fid && x.status !== 'CANCELLED' && x.date >= ngay(0));
      if (!bk) {
        bk = await cd[b.user].post(`${R}/facilities/${fid}/book`, { date: ngay(b.offset), startTime: b.startTime, endTime: b.endTime });
        log(`+ đặt chỗ ${b.user} ${b.facility} ${bk.date}`);
      }
      if (b.duyet && bk.status === 'PENDING') await ql.patch(`${R}/admin/bookings/${bk.id}`, { status: 'CONFIRMED' });
    });
  }

  // --- Phản ánh ---
  const quanLyId = ctx.userIds['thang.ngo'];
  for (const p of PHAN_ANH) {
    await step(`phản ánh "${p.title}"`, async () => {
      const api = cd[p.user];
      const mine = await api.get(`${R}/requests`);
      // Bản đã hủy chỉ khớp khi đích là CANCELLED — không thì một lần hủy nhầm sẽ chặn seed mãi.
      let r = mine.find(x => x.title === p.title && (p.dich === 'CANCELLED' || x.status !== 'CANCELLED'));
      if (!r) {
        r = await api.post(`${R}/requests`, { title: p.title, category: p.category, detail: p.detail });
        log(`+ phản ánh "${p.title}"`);
      }
      if (p.dich === 'CANCELLED') {
        if (r.status === 'NEW') await api.del(`${R}/requests/${r.id}`);
        return;
      }
      if (p.phanCong && r.status !== 'DONE' && r.status !== 'CANCELLED') {
        const adm = (await ql.get(`${R}/admin/requests`)).find(x => x.id === r.id);
        if (!adm?.assigneeId) {
          await ql.patch(`${R}/admin/requests/${r.id}/assignment`, {
            assigneeId: quanLyId, assigneeName: 'Ngô Đức Thắng', priority: p.phanCong.priority, dueAt: luc(p.phanCong.hanNgay, 17, 0) });
        }
      }
      let st = r.status;
      if (p.dich !== 'NEW' && st === 'NEW') { await ql.patch(`${R}/admin/requests/${r.id}`, { status: 'PROCESSING', note: p.dich === 'PROCESSING' ? p.ghiChu : 'Đã tiếp nhận' }); st = 'PROCESSING'; }
      if (p.dich === 'DONE' && st === 'PROCESSING') { await ql.patch(`${R}/admin/requests/${r.id}`, { status: 'DONE', note: p.ghiChu }); st = 'DONE'; }
      if (p.rating && st === 'DONE' && r.rating == null) await api.post(`${R}/requests/${r.id}/rating`, { rating: p.rating, comment: p.comment });
    });
  }

  // --- Thông báo chung --- (đối chiếu qua góc nhìn cư dân: danh sách quản trị chỉ trả 100 bản mới nhất)
  const daCo = await step('ds thông báo', () => cd['hai.nguyen'].get(`${R}/notifications`)) ?? [];
  for (const t of [...THONG_BAO, ...THONG_BAO_THEM]) {
    await step(`thông báo "${t.title}"`, () => ensure(`thông báo "${t.title}"`, daCo, x => x.title === t.title,
      () => ql.post(`${R}/admin/notifications`, { audience: 'GENERAL', title: t.title, content: t.content, type: 'GENERAL' })));
  }

  // --- Lịch bảo trì --- (chỉ tính lịch chưa hủy và chưa kết thúc)
  const lich = await step('ds lịch bảo trì', () => ql.get(`${R}/admin/schedules`)) ?? [];
  const now = new Date().toISOString();
  for (const l of LICH) {
    await step(`lịch "${l.tieuDe}"`, () => ensure(`lịch "${l.tieuDe}"`, lich,
      x => x.tieuDe === l.tieuDe && !x.huyLuc && x.ketThuc >= now,
      () => ql.post(`${R}/admin/schedules`, { loai: l.loai, tieuDe: l.tieuDe, noiDung: l.noiDung,
        batDau: luc(l.offset, l.tu), ketThuc: luc(l.offset, l.den), phamVi: l.phamVi, toa: l.toa })));
  }
  log('cong-dong: xong');
}
