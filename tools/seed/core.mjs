// Lõi seed: tài khoản theo vai trò + căn hộ tòa A1. Các module khác dựa vào ctx trả về.
// Dữ liệu mô phỏng một chung cư đang vận hành thật: tên người, căn hộ, email không mang dấu "seed".
import { all, ensure, log, login, ngay, step, SEED_PASSWORD } from './lib.mjs';

// Tòa A1: 14 tầng x 6 căn. Diện tích/số phòng theo vị trí căn trên mặt bằng tầng.
const MAT_BANG = {
  1: { areaSqm: 72, bedrooms: 2, bathrooms: 2 },
  2: { areaSqm: 55, bedrooms: 1, bathrooms: 1 },
  3: { areaSqm: 68, bedrooms: 2, bathrooms: 2 },
  4: { areaSqm: 80, bedrooms: 3, bathrooms: 2 },
  5: { areaSqm: 90, bedrooms: 3, bathrooms: 2 },
  6: { areaSqm: 48, bedrooms: 1, bathrooms: 1 },
};
// Căn đã có người ở nhưng chủ hộ chưa dùng ứng dụng (vẫn được lập hóa đơn).
const CO_NGUOI_O_THEM = ['A1-103', 'A1-104', 'A1-201', 'A1-204', 'A1-301', 'A1-303', 'A1-402', 'A1-405', 'A1-501',
  'A1-504', 'A1-601', 'A1-605', 'A1-702', 'A1-801', 'A1-803', 'A1-901', 'A1-905', 'A1-1004', 'A1-1102', 'A1-1104',
  'A1-1201', 'A1-1205', 'A1-1304', 'A1-1401', 'A1-1403'];

const CHU_HO_KHAC = [
  ['Nguyễn Thị Hồng', 'FEMALE'], ['Trần Văn Lực', 'MALE'], ['Lê Thị Bích Ngọc', 'FEMALE'], ['Phạm Văn Tài', 'MALE'],
  ['Hoàng Minh Trí', 'MALE'], ['Võ Thị Mỹ Dung', 'FEMALE'], ['Đặng Văn Hòa', 'MALE'], ['Bùi Quang Huy', 'MALE'],
  ['Đỗ Thị Thanh Tâm', 'FEMALE'], ['Ngô Văn Sang', 'MALE'], ['Dương Thị Kim Oanh', 'FEMALE'], ['Lý Minh Nhật', 'MALE'],
  ['Phan Thị Diễm', 'FEMALE'], ['Trịnh Công Danh', 'MALE'], ['Hồ Thị Thu Thảo', 'FEMALE'], ['Nguyễn Hoàng Nam', 'MALE'],
  ['Châu Thị Ngọc Hân', 'FEMALE'], ['Tô Văn Kiên', 'MALE'], ['La Thị Phương', 'FEMALE'], ['Kiều Minh Tuấn', 'MALE'],
  ['Thái Thị Lệ Quyên', 'FEMALE'], ['Quách Văn Đạt', 'MALE'], ['Lưu Thị Hải Yến', 'FEMALE'], ['Đinh Hoàng Sơn', 'MALE'],
  ['Mạc Thị Thùy Linh', 'FEMALE'],
];

export const TAI_KHOAN = [
  { username: 'huong.tran', fullName: 'Trần Thị Thanh Hương', roles: ['MANAGER'], email: 'huong.tran@bql-sunrise.vn' },
  { username: 'thang.ngo', fullName: 'Ngô Đức Thắng', roles: ['MANAGER'], email: 'thang.ngo@bql-sunrise.vn' },
  { username: 'hung.le', fullName: 'Lê Văn Hùng', roles: ['SECURITY'], email: 'hung.le@bql-sunrise.vn' },
  { username: 'toan.pham', fullName: 'Phạm Quốc Toàn', roles: ['SECURITY'], email: 'toan.pham@bql-sunrise.vn' },
  { username: 'phuoc.nguyen', fullName: 'Nguyễn Hữu Phước', roles: ['SECURITY'], email: 'phuoc.nguyen@bql-sunrise.vn' },
  { username: 'nam.vo', fullName: 'Võ Thành Nam', roles: ['SECURITY'], email: 'nam.vo@bql-sunrise.vn' },
  { username: 'hai.nguyen', fullName: 'Nguyễn Văn Hải', roles: ['RESIDENT'], apartmentCode: 'A1-101', block: 'A1', idCard: '079085012345', gender: 'MALE', email: 'nguyenvanhai85@gmail.com' },
  { username: 'ngoc.hoang', fullName: 'Hoàng Bảo Ngọc', roles: ['RESIDENT'], apartmentCode: 'A1-202', block: 'A1', idCard: '079190004521', gender: 'FEMALE', email: 'baongoc.hoang@gmail.com' },
  { username: 'khanh.do', fullName: 'Đỗ Minh Khánh', roles: ['RESIDENT'], apartmentCode: 'A1-1001', block: 'A1', idCard: '036082007788', gender: 'MALE', email: 'dominhkhanh82@gmail.com' },
  { username: 'lananh.pham', fullName: 'Phạm Thị Lan Anh', roles: ['RESIDENT'], apartmentCode: 'A1-305', block: 'A1', idCard: '079188003367', gender: 'FEMALE', email: 'lananh.pham88@gmail.com' },
  { username: 'long.vu', fullName: 'Vũ Hoàng Long', roles: ['RESIDENT'], apartmentCode: 'A1-404', block: 'A1', idCard: '001087009912', gender: 'MALE', email: 'vuhoanglong.hn@gmail.com' },
  { username: 'trang.bui', fullName: 'Bùi Thị Thu Trang', roles: ['RESIDENT'], apartmentCode: 'A1-502', block: 'A1', idCard: '079193006654', gender: 'FEMALE', email: 'thutrang.bui93@gmail.com' },
  { username: 'viet.dang', fullName: 'Đặng Quốc Việt', roles: ['RESIDENT'], apartmentCode: 'A1-606', block: 'A1', idCard: '052080001290', gender: 'MALE', email: 'dangquocviet80@gmail.com' },
  { username: 'tam.ly', fullName: 'Lý Thanh Tâm', roles: ['RESIDENT'], apartmentCode: 'A1-703', block: 'A1', idCard: '079091008843', gender: 'FEMALE', email: 'lythanhtam91@gmail.com' },
  { username: 'duc.truong', fullName: 'Trương Minh Đức', roles: ['RESIDENT'], apartmentCode: 'A1-904', block: 'A1', idCard: '079086005576', gender: 'MALE', email: 'truongminhduc86@gmail.com' },
  { username: 'yen.huynh', fullName: 'Huỳnh Thị Kim Yến', roles: ['RESIDENT'], apartmentCode: 'A1-1105', block: 'A1', idCard: '083192002218', gender: 'FEMALE', email: 'kimyen.huynh@gmail.com' },
  { username: 'phuc.mai', fullName: 'Mai Xuân Phúc', roles: ['RESIDENT'], apartmentCode: 'A1-1203', block: 'A1', idCard: '040084006631', gender: 'MALE', email: 'maixuanphuc84@gmail.com' },
  { username: 'bao.lam', fullName: 'Lâm Gia Bảo', roles: ['RESIDENT'], apartmentCode: 'A1-1302', block: 'A1', idCard: '079095004417', gender: 'MALE', email: 'lamgiabao95@gmail.com' },
  { username: 'nhung.cao', fullName: 'Cao Thị Hồng Nhung', roles: ['RESIDENT'], apartmentCode: 'A1-1405', block: 'A1', idCard: '038189007724', gender: 'FEMALE', email: 'hongnhung.cao@gmail.com' },
];

export const CU_DAN = TAI_KHOAN.filter(t => t.apartmentCode);
const coNguoiO = new Set([...CU_DAN.map(t => t.apartmentCode), ...CO_NGUOI_O_THEM]);

export const CAN_HO = ['A1'].flatMap(block => [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14].flatMap(floor => [1, 2, 3, 4, 5, 6].map(unit => {
  const code = `${block}-${floor}${String(unit).padStart(2, '0')}`;
  const mb = MAT_BANG[unit];
  return { code, block, floor, ...mb, status: coNguoiO.has(code) ? 'OCCUPIED' : 'VACANT',
    monthlyFee: Math.round(mb.areaSqm * 16500 / 1000) * 1000 };
})));
export const CAN_CO_NGUOI = CAN_HO.filter(a => a.status === 'OCCUPIED').map(a => a.code);

export async function seedCore(admin) {
  await step('hồ sơ quản trị viên', () => admin.patch('/identity/auth/me', { fullName: 'Phan Thanh Tùng', email: 'admin@bql-sunrise.vn' }));

  const aps = await all(admin, '/residence/apartments');
  for (const a of CAN_HO) {
    await step(`căn ${a.code}`, () => ensure(`căn ${a.code}`, aps, x => x.code === a.code,
      () => admin.post('/residence/apartments', a)));
  }

  const users = await all(admin, '/identity/users');
  const ids = {};
  for (const t of TAI_KHOAN) {
    const u = await step(`tài khoản ${t.username}`, () => ensure(`tài khoản ${t.username}`, users, x => x.username === t.username,
      () => admin.post('/identity/users', { ...t, password: SEED_PASSWORD })));
    if (u) ids[t.username] = u.id;
  }

  // Ban quản lý được cấp mọi quyền chi tiết vai trò này nhận được.
  const perms = await step('danh mục quyền', () => admin.get('/identity/permissions'));
  if (perms) {
    const codes = perms.filter(p => p.grantableTo.includes('MANAGER')).map(p => p.code);
    for (const t of TAI_KHOAN.filter(x => x.roles.includes('MANAGER'))) {
      if (ids[t.username]) await step(`cấp quyền ${t.username}`, () => admin.put(`/identity/users/${ids[t.username]}/permissions`, { permissions: codes }));
    }
  }

  // Chủ hộ các căn có người ở nhưng chưa dùng ứng dụng: ban quản lý nhập hồ sơ trực tiếp.
  const daCo = await all(admin, '/residence/residents');
  for (const [i, code] of CO_NGUOI_O_THEM.entries()) {
    const [fullName, gender] = CHU_HO_KHAC[i];
    await step(`cư dân ${code}`, () => ensure(`cư dân ${fullName}`, daCo, x => x.apartmentCode === code && x.fullName === fullName,
      () => admin.post('/residence/residents', {
        fullName, gender, block: code.slice(0, 2), apartmentCode: code, status: 'ACTIVE',
        phone: `09${String(10000000 + i * 3791357 % 89999999).slice(0, 8)}`,
        idCard: `0791${String(80 + (i % 15)).padStart(2, '0')}${String(100000 + i * 7919).slice(-6)}`,
        joinDate: ngay(-400 + i * 11),
      })));
  }

  // Hồ sơ cư dân sinh qua Kafka (UserRegisteredEvent) — chờ cho tới khi residence thấy đủ.
  const can = CU_DAN.map(t => t.username);
  let residents = [];
  for (let i = 0; i < 30; i++) {
    residents = await all(admin, '/residence/residents');
    if (can.every(u => residents.some(r => r.userId === ids[u]))) break;
    await new Promise(r => setTimeout(r, 1000));
  }
  const residentIds = Object.fromEntries(can.map(u => [u, residents.find(r => r.userId === ids[u])?.id]));
  log(`core: ${Object.keys(ids).length} tài khoản, ${Object.values(residentIds).filter(Boolean).length} hồ sơ cư dân`);
  return { userIds: ids, residentIds, joinDate: ngay(-420) };
}

export const loginAs = username => login(username);
