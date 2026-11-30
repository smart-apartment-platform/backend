// Seed mảng cư trú: hộ gia đình, phương tiện, hợp đồng thuê, khách, bưu kiện, đề nghị đổi thông tin.
// Idempotent: hộ theo căn, xe theo biển số, khách theo tên + ngày, bưu kiện theo ghi chú.
import { all, ensure, log, login, luc, ngay, step } from './lib.mjs';

const ngayVN = iso => new Date(iso).toLocaleDateString('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' });

// Chủ hộ là chính cư dân có tài khoản (liên kết residentId); thành viên khác do ban quản lý nhập.
const HO = [
  { apartment: 'A1-101', chuHo: 'hai.nguyen', tenChuHo: 'Nguyễn Văn Hải', dobChuHo: '1985-04-12', thanhVien: [
    { name: 'Trần Thị Mai', relation: 'SPOUSE', dob: '1987-09-20', phone: '0903418726', job: 'Giáo viên' },
    { name: 'Nguyễn Văn Bình', relation: 'PARENT', dob: '1956-02-03', job: 'Hưu trí' },
  ] },
  { apartment: 'A1-202', chuHo: 'ngoc.hoang', tenChuHo: 'Hoàng Bảo Ngọc', dobChuHo: '1990-11-05', thanhVien: [
    { name: 'Lý Gia Huy', relation: 'CHILD', dob: '2016-06-01', job: 'Học sinh' },
  ] },
  { apartment: 'A1-1001', chuHo: 'khanh.do', tenChuHo: 'Đỗ Minh Khánh', dobChuHo: '1982-01-25', thanhVien: [
    { name: 'Phan Thị Ngọc Lan', relation: 'SPOUSE', dob: '1984-07-14', phone: '0904672318', job: 'Kế toán' },
    { name: 'Đỗ Minh Quân', relation: 'CHILD', dob: '2010-03-30', job: 'Học sinh' },
  ] },
  { apartment: 'A1-305', chuHo: 'lananh.pham', tenChuHo: 'Phạm Thị Lan Anh', dobChuHo: '1988-08-19', thanhVien: [
    { name: 'Lê Hoàng Phúc', relation: 'SPOUSE', dob: '1986-12-02', phone: '0918253647', job: 'Kỹ sư xây dựng' },
    { name: 'Lê Phạm Bảo Châu', relation: 'CHILD', dob: '2018-05-21', job: 'Học sinh' },
  ] },
  { apartment: 'A1-404', chuHo: 'long.vu', tenChuHo: 'Vũ Hoàng Long', dobChuHo: '1987-03-09', thanhVien: [
    { name: 'Nguyễn Thị Hà', relation: 'SPOUSE', dob: '1989-10-15', phone: '0936145870', job: 'Nhân viên ngân hàng' },
    { name: 'Vũ Minh Anh', relation: 'CHILD', dob: '2015-09-08', job: 'Học sinh' },
    { name: 'Vũ Minh Khang', relation: 'CHILD', dob: '2019-01-27', job: 'Mầm non' },
  ] },
  { apartment: 'A1-502', chuHo: 'trang.bui', tenChuHo: 'Bùi Thị Thu Trang', dobChuHo: '1993-06-30', thanhVien: [] },
  { apartment: 'A1-606', chuHo: 'viet.dang', tenChuHo: 'Đặng Quốc Việt', dobChuHo: '1980-11-11', thanhVien: [
    { name: 'Trịnh Thu Hằng', relation: 'SPOUSE', dob: '1982-04-04', phone: '0909781245', job: 'Dược sĩ' },
    { name: 'Đặng Quốc Bảo', relation: 'CHILD', dob: '2008-07-17', job: 'Học sinh' },
  ] },
  { apartment: 'A1-703', chuHo: 'tam.ly', tenChuHo: 'Lý Thanh Tâm', dobChuHo: '1991-02-14', thanhVien: [
    { name: 'Lý Văn Thành', relation: 'PARENT', dob: '1960-08-22', job: 'Hưu trí' },
  ] },
  { apartment: 'A1-904', chuHo: 'duc.truong', tenChuHo: 'Trương Minh Đức', dobChuHo: '1986-05-03', thanhVien: [
    { name: 'Võ Thị Thanh Thủy', relation: 'SPOUSE', dob: '1988-01-19', phone: '0977345612', job: 'Nhân viên văn phòng' },
  ] },
  { apartment: 'A1-1105', chuHo: 'yen.huynh', tenChuHo: 'Huỳnh Thị Kim Yến', dobChuHo: '1992-12-08', thanhVien: [
    { name: 'Châu Minh Tuấn', relation: 'SPOUSE', dob: '1990-03-25', phone: '0938516274', job: 'Lập trình viên' },
    { name: 'Châu Kim Ngân', relation: 'CHILD', dob: '2021-10-10', job: 'Mầm non' },
  ] },
  { apartment: 'A1-1203', chuHo: 'phuc.mai', tenChuHo: 'Mai Xuân Phúc', dobChuHo: '1984-09-16', thanhVien: [
    { name: 'Đinh Thị Thảo', relation: 'SPOUSE', dob: '1986-06-06', phone: '0912684035', job: 'Kinh doanh tự do' },
  ] },
  { apartment: 'A1-1302', chuHo: 'bao.lam', tenChuHo: 'Lâm Gia Bảo', dobChuHo: '1995-04-28', thanhVien: [] },
  { apartment: 'A1-1405', chuHo: 'nhung.cao', tenChuHo: 'Cao Thị Hồng Nhung', dobChuHo: '1989-07-07', thanhVien: [
    { name: 'Tạ Quang Vinh', relation: 'SPOUSE', dob: '1987-11-30', phone: '0989230457', job: 'Bác sĩ' },
    { name: 'Tạ Hồng Phúc', relation: 'CHILD', dob: '2014-02-12', job: 'Học sinh' },
  ] },
];

// Thành viên chủ hộ tự thêm qua cổng cư dân -> có hồ sơ cư dân, dùng được cho luồng "mời thành viên".
const THEM_QUA_CONG = { chuHo: 'hai.nguyen', fullName: 'Nguyễn Minh Khôi', relation: 'CHILD', dob: '2012-08-15', gender: 'MALE' };

const XE = [
  { owner: 'hai.nguyen', vehicleType: 'CAR', brand: 'Toyota Vios', color: 'Bạc', licensePlate: '51K-123.45', status: 'APPROVED' },
  { owner: 'hai.nguyen', vehicleType: 'MOTORBIKE', brand: 'Honda Vision', color: 'Trắng', licensePlate: '59C2-318.27', status: 'APPROVED' },
  { owner: 'ngoc.hoang', vehicleType: 'MOTORBIKE', brand: 'Honda Air Blade', color: 'Đen', licensePlate: '59X3-456.78', status: 'APPROVED' },
  { owner: 'khanh.do', vehicleType: 'MOTORBIKE', brand: 'Yamaha Exciter', color: 'Xanh', licensePlate: '29B1-246.80', status: 'REJECTED',
    reason: 'Biển số trên giấy đăng ký xe không khớp ảnh chụp' },
  { owner: 'khanh.do', vehicleType: 'CAR', brand: 'Mazda CX-5', color: 'Đỏ', licensePlate: '51H-135.79', status: 'PENDING' },
  { owner: 'lananh.pham', vehicleType: 'CAR', brand: 'Kia Seltos', color: 'Trắng', licensePlate: '51K-882.16', status: 'APPROVED' },
  { owner: 'long.vu', vehicleType: 'CAR', brand: 'Hyundai Accent', color: 'Xám', licensePlate: '30K-457.92', status: 'APPROVED' },
  { owner: 'long.vu', vehicleType: 'MOTORBIKE', brand: 'Honda Lead', color: 'Đỏ', licensePlate: '59D1-702.33', status: 'APPROVED' },
  { owner: 'trang.bui', vehicleType: 'MOTORBIKE', brand: 'Yamaha Janus', color: 'Hồng', licensePlate: '59G1-264.08', status: 'APPROVED' },
  { owner: 'viet.dang', vehicleType: 'CAR', brand: 'Ford Everest', color: 'Đen', licensePlate: '51G-619.40', status: 'APPROVED' },
  { owner: 'tam.ly', vehicleType: 'BICYCLE', brand: 'Giant Escape', color: 'Xanh dương', licensePlate: 'XD-S1703', status: 'APPROVED' },
  { owner: 'duc.truong', vehicleType: 'MOTORBIKE', brand: 'Honda SH Mode', color: 'Xanh rêu', licensePlate: '59H2-581.64', status: 'APPROVED' },
  { owner: 'yen.huynh', vehicleType: 'CAR', brand: 'VinFast VF 5', color: 'Vàng', licensePlate: '51L-204.77', status: 'PENDING' },
  { owner: 'phuc.mai', vehicleType: 'MOTORBIKE', brand: 'Suzuki Raider', color: 'Đen', licensePlate: '59F1-937.15', status: 'APPROVED' },
  { owner: 'bao.lam', vehicleType: 'MOTORBIKE', brand: 'VinFast Evo200', color: 'Trắng', licensePlate: '59V3-118.52', status: 'PENDING' },
  { owner: 'nhung.cao', vehicleType: 'CAR', brand: 'Honda CR-V', color: 'Trắng ngọc trai', licensePlate: '51K-346.08', status: 'APPROVED' },
];

// Khách: offset ngày, giờ, chủ nhà, trạng thái đích (CHO_DUYET | HIEU_LUC | DA_HUY).
const KHACH = [
  { host: 'hai.nguyen', fullName: 'Phạm Thị Hoa', phone: '0912678345', off: 0, tu: 9, den: 21, note: 'Em gái đến chơi cuối tuần', dich: 'CHO_DUYET' },
  { host: 'lananh.pham', fullName: 'Nguyễn Thị Thu Hà', phone: '0905217736', off: 0, tu: 14, den: 18, note: 'Gia sư tiếng Anh cho bé', dich: 'CHO_DUYET' },
  { host: 'viet.dang', fullName: 'Công ty Điện lạnh Minh Phát', phone: '02838994521', off: 0, tu: 8, den: 12, plate: '51D-246.13', note: 'Vệ sinh máy lạnh định kỳ', dich: 'HIEU_LUC' },
  { host: 'ngoc.hoang', fullName: 'Lê Quốc Tuấn', phone: '0987001122', off: -1, tu: 8, den: 20, plate: '51F-777.21', note: 'Thợ sửa điều hòa', dich: 'HIEU_LUC' },
  { host: 'yen.huynh', fullName: 'Huỳnh Văn Lộc', phone: '0939554128', off: -2, tu: 10, den: 20, note: 'Bố mẹ từ Cần Thơ lên thăm', dich: 'HIEU_LUC' },
  { host: 'phuc.mai', fullName: 'Đinh Công Sơn', phone: '0916382704', off: 1, tu: 18, den: 22, note: 'Bạn đến ăn tối', dich: 'HIEU_LUC' },
  { host: 'khanh.do', fullName: 'Vũ Đức Long', phone: '0977556677', off: 1, tu: 14, den: 17, note: 'Bạn cũ, đổi lịch', dich: 'DA_HUY' },
  { host: 'nhung.cao', fullName: 'Trần Mỹ Linh', phone: '0908415263', off: 2, tu: 9, den: 11, note: 'Giao bánh sinh nhật và trang trí', dich: 'CHO_DUYET' },
];

// Bưu kiện: chủ, số kiện, ghi chú, trạng thái đích (WAITING | PICKED_UP | CANCELLED).
const BUU_KIEN = [
  { owner: 'hai.nguyen', quantity: 1, note: 'Lazada – hộp mỹ phẩm', dich: 'WAITING' },
  { owner: 'long.vu', quantity: 3, note: 'Shopee – bỉm và sữa cho bé', dich: 'WAITING' },
  { owner: 'trang.bui', quantity: 1, note: 'Giao Hàng Nhanh – tài liệu công ty', dich: 'WAITING' },
  { owner: 'ngoc.hoang', quantity: 2, note: 'Tiki – 2 thùng sách', dich: 'PICKED_UP' },
  { owner: 'duc.truong', quantity: 1, note: 'Thế Giới Di Động – tai nghe', dich: 'PICKED_UP' },
  { owner: 'nhung.cao', quantity: 1, note: 'Bách Hóa Xanh – đơn rau củ', dich: 'PICKED_UP' },
  { owner: 'khanh.do', quantity: 1, note: 'Giao nhầm địa chỉ, trả lại shipper', dich: 'CANCELLED' },
];

export async function seed(admin, ctx) {
  const rid = ctx.residentIds ?? {};
  const owners = new Set([...HO.map(h => h.chuHo), ...XE.map(x => x.owner), ...KHACH.map(k => k.host), ...BUU_KIEN.map(b => b.owner)]);
  const cuDan = {};
  for (const u of owners) cuDan[u] = await step(`đăng nhập ${u}`, () => login(u));

  // --- Hộ gia đình -------------------------------------------------------------------------------
  const hos = await all(admin, '/residence/households');
  for (const h of HO) {
    if (!rid[h.chuHo]) { log(`! bỏ qua hộ ${h.apartment}: thiếu hồ sơ ${h.chuHo}`); continue; }
    await step(`hộ ${h.apartment}`, () => ensure(`hộ ${h.apartment}`, hos, x => x.apartment === h.apartment && x.status !== 'MOVED_OUT',
      () => admin.post('/residence/households', {
        apartment: h.apartment, moveInDate: ngay(-420 + HO.indexOf(h) * 23), status: 'APPROVED',
        members: [
          { name: h.tenChuHo, isHead: true, relation: null, dob: h.dobChuHo, residentId: rid[h.chuHo] },
          ...h.thanhVien.map(m => ({ ...m, isHead: false })),
        ],
      })));
  }
  const chuHo = cuDan[THEM_QUA_CONG.chuHo];
  if (chuHo) {
    await step('thành viên qua cổng cư dân', async () => {
      const so = await chuHo.get('/residence/resident/household');
      if (!so.laChuHo) return;
      await ensure(`thành viên ${THEM_QUA_CONG.fullName}`, so.members, m => m.fullName === THEM_QUA_CONG.fullName,
        () => chuHo.post('/residence/resident/household/members', THEM_QUA_CONG));
    });
  }

  // --- Phương tiện: cư dân tự đăng ký, ban quản lý duyệt / từ chối ------------------------------
  const xes = await step('danh sách xe', () => admin.get('/residence/resident/admin/vehicles')) ?? [];
  for (const x of XE) {
    const api = cuDan[x.owner];
    if (!api) continue;
    await step(`xe ${x.licensePlate}`, async () => {
      const xe = await ensure(`xe ${x.licensePlate}`, xes, v => v.licensePlate === x.licensePlate,
        () => api.post('/residence/resident/vehicles',
          { vehicleType: x.vehicleType, brand: x.brand, color: x.color, licensePlate: x.licensePlate }));
      if (x.status !== 'PENDING' && xe.status === 'PENDING') {
        await admin.patch(`/residence/resident/admin/vehicles/${xe.id}/status`, { status: x.status, reason: x.reason });
      }
    });
  }

  // --- Hợp đồng thuê đang hiệu lực (căn A1-202 cho thuê) ----------------------------------------
  await step('hợp đồng thuê A1-202', async () => {
    const hds = await admin.get('/residence/leases?apartmentCode=A1-202');
    await ensure('hợp đồng thuê A1-202', hds, l => l.status === 'ACTIVE',
      () => admin.post('/residence/leases', {
        apartmentCode: 'A1-202', tenantResidentId: rid['ngoc.hoang'], tenantName: 'Hoàng Bảo Ngọc',
        tenantPhone: '0905123456', startDate: ngay(-60), endDate: ngay(305),
        monthlyRent: 12000000, deposit: 24000000, note: 'Thuê 12 tháng, thanh toán ngày 5 hằng tháng',
      }));
  });

  // --- Khách ---------------------------------------------------------------------------------------
  await step('khách', async () => {
    const khach = await all(admin, '/residence/visitors');
    for (const k of KHACH) {
      const api = cuDan[k.host];
      if (!api) continue;
      await step(`khách ${k.fullName}`, async () => {
        const v = await ensure(`khách ${k.fullName}`, khach, x => x.fullName === k.fullName && ngayVN(x.validFrom) === ngay(k.off),
          () => api.post('/residence/visitors', {
            fullName: k.fullName, phone: k.phone, plateNumber: k.plate, validFrom: luc(k.off, k.tu), validTo: luc(k.off, k.den), note: k.note,
          }));
        if (k.dich === 'HIEU_LUC' && v.status === 'CHO_DUYET') await admin.patch(`/residence/visitors/${v.id}/decision`, { decision: 'DUYET' });
        if (k.dich === 'DA_HUY' && (v.status === 'CHO_DUYET' || v.status === 'HIEU_LUC')) await api.patch(`/residence/visitors/${v.id}/huy`);
      });
    }
  });

  // --- Bưu kiện ----------------------------------------------------------------------------------
  await step('bưu kiện', async () => {
    const dons = await all(admin, '/residence/parcels');
    for (const b of BUU_KIEN) {
      const residentId = rid[b.owner];
      if (!residentId) continue;
      await step(`bưu kiện ${b.note}`, async () => {
        const p = await ensure(`bưu kiện ${b.note}`, dons, x => x.residentId === residentId && x.note === b.note,
          () => admin.post('/residence/parcels', { residentId, quantity: b.quantity, note: b.note }));
        if (b.dich === 'PICKED_UP') {
          if (p.status === 'WAITING' && cuDan[b.owner]) await cuDan[b.owner].post(`/residence/parcels/${p.id}/request-pickup`);
          if (p.status !== 'PICKED_UP' && p.status !== 'CANCELLED') await admin.post(`/residence/parcels/${p.id}/hand-over`);
        }
        if (b.dich === 'CANCELLED' && p.status === 'WAITING') await admin.post(`/residence/parcels/${p.id}/cancel`);
      });
    }
  });

  // --- Đề nghị đổi thông tin chờ duyệt -----------------------------------------------------------
  if (cuDan['khanh.do']) {
    await step('đề nghị đổi thông tin', async () => {
      const mine = await cuDan['khanh.do'].get('/residence/resident/change-requests');
      await ensure('đề nghị đổi SĐT (chờ duyệt)', mine, r => r.status === 'PENDING',
        () => cuDan['khanh.do'].post('/residence/resident/change-requests', {
          changes: { phone: '0938123456', hometown: 'Nam Định' },
          reason: 'Đổi số điện thoại mới và bổ sung quê quán',
        }));
    });
  }
  log('cu-tru: xong');
}
