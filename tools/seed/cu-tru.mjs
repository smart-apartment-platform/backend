// Seed mảng cư trú: hộ gia đình, phương tiện, hợp đồng thuê, khách, bưu kiện, đề nghị đổi thông tin.
// Dấu nhận biết: ghi chú chứa "[seed cu-tru]"; xe nhận theo biển số cố định. Chạy lại không nhân đôi.
import { all, ensure, log, login, luc, ngay, step } from './lib.mjs';

const DAU = '[seed cu-tru]';
const coDau = s => typeof s === 'string' && s.includes(DAU);
const ngayVN = iso => new Date(iso).toLocaleDateString('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' });

// Chủ hộ là chính cư dân seed (liên kết residentId); thành viên khác do ban quản lý nhập tay.
const HO = [
  { apartment: 'S1-101', chuHo: 'seed.cudan.a', tenChuHo: 'Nguyễn Văn An', dobChuHo: '1985-04-12', thanhVien: [
    { name: 'Trần Thị Mai', relation: 'SPOUSE', dob: '1987-09-20', phone: '0903111222', job: 'Giáo viên' },
    { name: 'Nguyễn Văn Bình', relation: 'PARENT', dob: '1958-02-03', job: 'Hưu trí' },
  ] },
  { apartment: 'S1-202', chuHo: 'seed.cudan.b', tenChuHo: 'Hoàng Thị Bình', dobChuHo: '1990-11-05', thanhVien: [
    { name: 'Lý Gia Huy', relation: 'CHILD', dob: '2016-06-01', job: 'Học sinh' },
  ] },
  { apartment: 'S2-301', chuHo: 'seed.cudan.c', tenChuHo: 'Đỗ Quang Cường', dobChuHo: '1982-01-25', thanhVien: [
    { name: 'Phan Thị Lan', relation: 'SPOUSE', dob: '1984-07-14', phone: '0904333444', job: 'Kế toán' },
    { name: 'Đỗ Quang Minh', relation: 'CHILD', dob: '2010-03-30', job: 'Học sinh' },
  ] },
];

// Thành viên chủ hộ tự thêm qua cổng cư dân -> có hồ sơ cư dân, dùng được cho luồng "mời thành viên".
const THEM_QUA_CONG = { chuHo: 'seed.cudan.a', fullName: 'Nguyễn Minh Khôi', relation: 'CHILD', dob: '2012-08-15', gender: 'MALE' };

const XE = [
  { owner: 'seed.cudan.a', vehicleType: 'CAR', brand: 'Toyota Vios', color: 'Bạc', licensePlate: '51K-123.45', status: 'APPROVED' },
  { owner: 'seed.cudan.b', vehicleType: 'MOTORBIKE', brand: 'Honda Air Blade', color: 'Đen', licensePlate: '59X3-456.78', status: 'APPROVED' },
  { owner: 'seed.cudan.c', vehicleType: 'MOTORBIKE', brand: 'Yamaha Exciter', color: 'Xanh', licensePlate: '29B1-246.80', status: 'REJECTED',
    reason: 'Biển số trên giấy đăng ký xe không khớp ảnh chụp' },
  { owner: 'seed.cudan.c', vehicleType: 'CAR', brand: 'Mazda CX-5', color: 'Đỏ', licensePlate: '30H-135.79', status: 'PENDING' },
];

export async function seed(admin, ctx) {
  const cuDan = {};
  for (const u of ['seed.cudan.a', 'seed.cudan.b', 'seed.cudan.c']) cuDan[u] = await step(`đăng nhập ${u}`, () => login(u));
  const rid = ctx.residentIds ?? {};

  // --- Hộ gia đình -------------------------------------------------------------------------------
  const hos = await all(admin, '/residence/households');
  for (const h of HO) {
    if (!rid[h.chuHo]) { log(`! bỏ qua hộ ${h.apartment}: thiếu hồ sơ ${h.chuHo}`); continue; }
    await step(`hộ ${h.apartment}`, () => ensure(`hộ ${h.apartment}`, hos, x => x.apartment === h.apartment && x.status !== 'MOVED_OUT',
      () => admin.post('/residence/households', {
        apartment: h.apartment, moveInDate: ctx.joinDate, status: 'APPROVED',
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
        log(`  ${x.licensePlate} -> ${x.status}`);
      }
    });
  }

  // --- Hợp đồng thuê đang hiệu lực --------------------------------------------------------------
  await step('hợp đồng thuê S1-202', async () => {
    const hds = await admin.get('/residence/leases?apartmentCode=S1-202');
    await ensure('hợp đồng thuê S1-202', hds, l => coDau(l.note) || l.status === 'ACTIVE',
      () => admin.post('/residence/leases', {
        apartmentCode: 'S1-202', tenantResidentId: rid['seed.cudan.b'], tenantName: 'Hoàng Thị Bình',
        tenantPhone: '0905123456', startDate: ngay(-60), endDate: ngay(305),
        monthlyRent: 12000000, deposit: 24000000,
        note: `Thuê 12 tháng, thanh toán ngày 5 hằng tháng ${DAU}`,
      }));
  });

  // --- Khách: hôm nay chờ duyệt, hôm qua đã duyệt (đã đến), một lượt đã hủy ----------------------
  await step('khách', async () => {
    const khach = await all(admin, '/residence/visitors');
    const cuaSeed = (ten, ngayHieuLuc) => v => v.fullName === ten && coDau(v.note)
      && (!ngayHieuLuc || ngayVN(v.validFrom) === ngayHieuLuc);

    if (cuDan['seed.cudan.a']) {
      await ensure('khách hôm nay (chờ duyệt)', khach, cuaSeed('Phạm Thị Hoa', ngay(0)),
        () => cuDan['seed.cudan.a'].post('/residence/visitors', {
          fullName: 'Phạm Thị Hoa', phone: '0912678345', validFrom: luc(0, 9), validTo: luc(0, 21),
          note: `Em gái đến chơi ${DAU}`,
        }));
    }
    if (cuDan['seed.cudan.b']) {
      const v = await ensure('khách hôm qua (đã duyệt)', khach, cuaSeed('Lê Quốc Tuấn', ngay(-1)),
        () => cuDan['seed.cudan.b'].post('/residence/visitors', {
          fullName: 'Lê Quốc Tuấn', phone: '0987001122', plateNumber: '51F-777.21',
          validFrom: luc(-1, 8), validTo: luc(-1, 20), note: `Thợ sửa điều hòa ${DAU}`,
        }));
      if (v.status === 'CHO_DUYET') await admin.patch(`/residence/visitors/${v.id}/decision`, { decision: 'DUYET' });
    }
    if (cuDan['seed.cudan.c']) {
      const v = await ensure('khách đã hủy', khach, cuaSeed('Vũ Đức Long'),
        () => cuDan['seed.cudan.c'].post('/residence/visitors', {
          fullName: 'Vũ Đức Long', phone: '0977556677', validFrom: luc(1, 14), validTo: luc(1, 17),
          note: `Bạn cũ, đổi lịch ${DAU}`,
        }));
      if (v.status === 'CHO_DUYET' || v.status === 'HIEU_LUC') await cuDan['seed.cudan.c'].patch(`/residence/visitors/${v.id}/huy`);
    }
  });

  // --- Bưu kiện: chờ nhận / đã giao / đã hủy (ADMIN mang vai trò SECURITY) -----------------------
  await step('bưu kiện', async () => {
    const dons = await all(admin, '/residence/parcels');
    const don = async (nhan, residentId, quantity, note) => ensure(nhan, dons,
      p => p.residentId === residentId && p.note === note,
      () => admin.post('/residence/parcels', { residentId, quantity, note }));

    if (rid['seed.cudan.a']) await don('bưu kiện chờ nhận', rid['seed.cudan.a'], 1, `Lazada – hộp mỹ phẩm ${DAU}`);
    if (rid['seed.cudan.b'] && cuDan['seed.cudan.b']) {
      const p = await don('bưu kiện đã giao', rid['seed.cudan.b'], 2, `Tiki – 2 thùng sách ${DAU}`);
      if (p.status === 'WAITING') await cuDan['seed.cudan.b'].post(`/residence/parcels/${p.id}/request-pickup`);
      if (p.status !== 'PICKED_UP' && p.status !== 'CANCELLED') await admin.post(`/residence/parcels/${p.id}/hand-over`);
    }
    if (rid['seed.cudan.c']) {
      const p = await don('bưu kiện đã hủy', rid['seed.cudan.c'], 1, `Giao nhầm địa chỉ, trả lại shipper ${DAU}`);
      if (p.status === 'WAITING') await admin.post(`/residence/parcels/${p.id}/cancel`);
    }
  });

  // --- Đề nghị đổi thông tin chờ duyệt (CD-C) ----------------------------------------------------
  if (cuDan['seed.cudan.c']) {
    await step('đề nghị đổi thông tin', async () => {
      const mine = await cuDan['seed.cudan.c'].get('/residence/resident/change-requests');
      await ensure('đề nghị đổi SĐT (chờ duyệt)', mine, r => r.status === 'PENDING' || coDau(r.reason),
        () => cuDan['seed.cudan.c'].post('/residence/resident/change-requests', {
          changes: { phone: '0938123456', hometown: 'Nam Định' },
          reason: `Đổi số điện thoại mới và bổ sung quê quán ${DAU}`,
        }));
    });
  }
  log('cu-tru: xong');
}
