// Lõi seed: tài khoản theo vai trò + căn hộ tòa S1/S2. Các module khác dựa vào ctx trả về.
import { all, ensure, log, login, ngay, step, SEED_PASSWORD } from './lib.mjs';

export const CAN_HO = [
  { code: 'S1-101', block: 'S1', floor: 1, areaSqm: 72, bedrooms: 2, bathrooms: 2, status: 'OCCUPIED', monthlyFee: 3800000 },
  { code: 'S1-102', block: 'S1', floor: 1, areaSqm: 55, bedrooms: 1, bathrooms: 1, status: 'VACANT', monthlyFee: 2900000 },
  { code: 'S1-202', block: 'S1', floor: 2, areaSqm: 80, bedrooms: 3, bathrooms: 2, status: 'OCCUPIED', monthlyFee: 4200000 },
  { code: 'S2-301', block: 'S2', floor: 3, areaSqm: 68, bedrooms: 2, bathrooms: 1, status: 'OCCUPIED', monthlyFee: 3600000 },
  { code: 'S2-302', block: 'S2', floor: 3, areaSqm: 90, bedrooms: 3, bathrooms: 2, status: 'VACANT', monthlyFee: 4800000 },
];

export const TAI_KHOAN = [
  { username: 'seed.quanly', fullName: 'Trần Thu Quản', roles: ['MANAGER'] },
  { username: 'seed.baove1', fullName: 'Lê Văn Bảo', roles: ['SECURITY'] },
  { username: 'seed.baove2', fullName: 'Phạm Minh Vệ', roles: ['SECURITY'] },
  { username: 'seed.cudan.a', fullName: 'Nguyễn Văn An', roles: ['RESIDENT'], apartmentCode: 'S1-101', block: 'S1', idCard: '079200000101', gender: 'MALE' },
  { username: 'seed.cudan.b', fullName: 'Hoàng Thị Bình', roles: ['RESIDENT'], apartmentCode: 'S1-202', block: 'S1', idCard: '079200000202', gender: 'FEMALE' },
  { username: 'seed.cudan.c', fullName: 'Đỗ Quang Cường', roles: ['RESIDENT'], apartmentCode: 'S2-301', block: 'S2', idCard: '079200000301', gender: 'MALE' },
];

export async function seedCore(admin) {
  const aps = await all(admin, '/residence/apartments');
  for (const a of CAN_HO) {
    await step(`căn ${a.code}`, () => ensure(`căn ${a.code}`, aps, x => x.code === a.code,
      () => admin.post('/residence/apartments', { ...a, note: 'seed' })));
  }

  const users = await all(admin, '/identity/users');
  const ids = {};
  for (const t of TAI_KHOAN) {
    const u = await step(`tài khoản ${t.username}`, () => ensure(`tài khoản ${t.username}`, users, x => x.username === t.username,
      () => admin.post('/identity/users', { ...t, password: SEED_PASSWORD, email: `${t.username}@seed.srp.local` })));
    if (u) ids[t.username] = u.id;
  }

  // Ban quản lý được cấp mọi quyền chi tiết vai trò này nhận được.
  const perms = await step('danh mục quyền', () => admin.get('/identity/permissions'));
  if (perms && ids['seed.quanly']) {
    const codes = perms.filter(p => p.grantableTo.includes('MANAGER')).map(p => p.code);
    await step('cấp quyền seed.quanly', () => admin.put(`/identity/users/${ids['seed.quanly']}/permissions`, { permissions: codes }));
  }

  // Hồ sơ cư dân sinh qua Kafka (UserRegisteredEvent) — chờ cho tới khi residence thấy đủ.
  const can = TAI_KHOAN.filter(t => t.apartmentCode).map(t => t.username);
  let residents = [];
  for (let i = 0; i < 20; i++) {
    residents = await all(admin, '/residence/residents');
    if (can.every(u => residents.some(r => r.userId === ids[u]))) break;
    await new Promise(r => setTimeout(r, 1000));
  }
  const residentIds = Object.fromEntries(can.map(u => [u, residents.find(r => r.userId === ids[u])?.id]));
  log(`core: ${Object.keys(ids).length} tài khoản, cư dân ${JSON.stringify(residentIds)}`);
  return { userIds: ids, residentIds, joinDate: ngay(-120) };
}

export const loginAs = username => login(username);
