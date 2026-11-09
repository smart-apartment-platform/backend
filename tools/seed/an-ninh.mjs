// Seed mảng an ninh: cổng + camera, khu tuần tra "Tòa S", ca trực/phân công cho bảo vệ, sự cố.
// Idempotent: mọi thứ tìm theo tên (hoặc ngày + ca + bảo vệ) trước khi tạo.
import { all, ensure, log, ngay, step } from './lib.mjs';

const GO2RTC = process.env.SEED_GO2RTC ?? 'http://localhost:1984';
/** Luồng giả của go2rtc (ffmpeg testsrc) — giao diện xem được ảnh trực tiếp khi chưa có camera/ai-service. */
const LUONG_GIA = 'ffmpeg:virtual?video=testsrc&size=640x360#video=h264';

const CONG = [
  { ten: 'Cổng chính', camera: { ten: 'Camera cổng chính', rtspUrl: 'rtsp://mediamtx:8554/cong-chinh', direction: 'IN' } },
  { ten: 'Hầm xe', camera: { ten: 'Camera hầm xe', rtspUrl: 'rtsp://mediamtx:8554/ham-xe', direction: 'IN' } },
];

const CAMERA = [
  { name: 'Camera sảnh Tòa S1', location: 'Sảnh tầng 1 Tòa S1', status: 'ONLINE', ipAddress: '192.168.10.21', resolution: '1080P', brand: 'Hikvision' },
  { name: 'Camera hầm xe B1', location: 'Lối xuống hầm B1', status: 'ONLINE', ipAddress: '192.168.10.22', resolution: '2K', brand: 'Dahua' },
];

const KHU = { ten: 'Tòa S', moTa: 'Tuần tra hai tòa S1, S2 và khuôn viên quanh tòa' };
const DIEM = [
  { ten: 'Sảnh Tòa S1', huongDan: 'Kiểm tra cửa kính, đèn sảnh, khách lạ', thuTu: 1 },
  { ten: 'Sảnh Tòa S2', huongDan: 'Kiểm tra cửa kính, đèn sảnh, khách lạ', thuTu: 2 },
  { ten: 'Phòng kỹ thuật điện', huongDan: 'Cửa khóa, không mùi khét, tủ điện đóng', thuTu: 3 },
  { ten: 'Lối thoát hiểm tầng 1', huongDan: 'Cửa thoát hiểm không bị chặn, đèn exit sáng', thuTu: 4 },
];
// Một ca rộng bao trùm giờ làm việc để seed.baove1 thao tác được trong ngày.
const CA = { ten: 'Ca ngày (seed)', gioBatDau: '06:00:00', gioKetThuc: '22:00:00' };

const SU_CO = [
  { title: 'Cửa thoát hiểm tầng 1 Tòa S2 bị chặn bởi xe đạp', incidentType: 'FIRE_SAFETY', severity: 'MEDIUM',
    location: 'Tòa S2 - tầng 1', description: 'Cư dân để xe đạp chắn lối thoát hiểm, đã nhắc nhưng chưa dọn.', status: 'OPEN' },
  { title: 'Người lạ đi theo cư dân vào sảnh Tòa S1', incidentType: 'UNUSUAL_ACCESS', severity: 'HIGH',
    location: 'Sảnh Tòa S1', description: 'Một người không có thẻ đi theo cư dân vào sảnh, bảo vệ đã mời ra và ghi nhận.', status: 'RESOLVED' },
];

/** Ngày theo giờ Việt Nam (access-service tính ca theo Asia/Ho_Chi_Minh, không theo UTC). */
const ngayVN = (offset = 0) => new Date(Date.now() + offset * 86400000)
  .toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' });

async function dangKyLuongGia(cameraId) {
  const url = `${GO2RTC}/api/streams?name=${encodeURIComponent(cameraId)}&src=${encodeURIComponent(LUONG_GIA)}`;
  const res = await fetch(url, { method: 'PUT' });
  if (!res.ok) throw new Error(`go2rtc PUT ${res.status}`);
}

export async function seed(admin, ctx) {
  // --- Cổng + camera RTSP (luồng giả trên go2rtc) ---------------------------------
  const gates = await all(admin, '/access/security/gates');
  for (const c of CONG) {
    await step(`cổng ${c.ten}`, async () => {
      const cam = { ten: c.camera.ten, loai: 'RTSP', rtspUrl: c.camera.rtspUrl, direction: c.camera.direction };
      let g = gates.find(x => x.ten.toLowerCase() === c.ten.toLowerCase());
      if (!g) {
        g = await admin.post('/access/security/gates', { ten: c.ten, doorId: null, camera: cam });
        log(`+ cổng ${c.ten}`);
      } else if (!g.camera) {
        // Cổng có sẵn chưa có camera: gắn camera, giữ nguyên cửa đang gắn.
        g = await admin.put(`/access/security/gates/${g.id}`, { ten: g.ten, doorId: g.door?.id ?? null, camera: cam });
        log(`+ camera ${c.camera.ten}`);
      }
      // Cổng đã có camera khác (vd kiosk) thì để nguyên — không ghi đè cấu hình người dùng.
      if (g.camera?.loai === 'RTSP') await step(`luồng go2rtc ${g.camera.ten}`, () => dangKyLuongGia(g.camera.id));
    });
  }

  // --- Danh mục camera an ninh ----------------------------------------------------
  const cams = await all(admin, '/access/security/cameras');
  for (const c of CAMERA) {
    await step(`camera ${c.name}`, () => ensure(`camera ${c.name}`, cams, x => x.name === c.name,
      () => admin.post('/access/security/cameras', c)));
  }

  // --- Tuần tra: khu, checkpoint, ca, phân công -----------------------------------
  const zones = await admin.get('/access/security/patrol/admin/zones');
  const khu = await step(`khu ${KHU.ten}`, () => ensure(`khu ${KHU.ten}`, zones, x => x.ten === KHU.ten,
    () => admin.post('/access/security/patrol/admin/zones', KHU)));
  if (khu) {
    const diem = await admin.get(`/access/security/patrol/admin/zones/${khu.id}/checkpoints`);
    for (const d of DIEM) {
      await step(`checkpoint ${d.ten}`, () => ensure(`checkpoint ${d.ten}`, diem, x => x.ten === d.ten,
        () => admin.post(`/access/security/patrol/admin/zones/${khu.id}/checkpoints`, d)));
    }
  }
  const shifts = await admin.get('/access/security/patrol/admin/shifts');
  const ca = await step(`ca ${CA.ten}`, () => ensure(`ca ${CA.ten}`, shifts, x => x.ten === CA.ten,
    () => admin.post('/access/security/patrol/admin/shifts', CA)));

  if (khu && ca) {
    const homNay = ngayVN(0), homQua = ngayVN(-1);
    const lich = await admin.get(`/access/security/patrol/admin/assignments?from=${homQua}&to=${homNay}`);
    const phanCong = [
      { ngay: homNay, user: 'seed.baove1', ten: 'Lê Văn Bảo' },   // đang trong ca hôm nay
      { ngay: homQua, user: 'seed.baove2', ten: 'Phạm Minh Vệ' }, // chỉ có ca hôm qua -> hôm nay ngoài ca
    ];
    for (const p of phanCong) {
      const baoVeId = ctx.userIds[p.user];
      if (!baoVeId) continue;
      await step(`phân công ${p.user} ${p.ngay}`, () => ensure(`phân công ${p.user} ${p.ngay}`, lich,
        x => x.ngay === p.ngay && x.caTrucId === ca.id && x.baoVeId === baoVeId,
        () => admin.post('/access/security/patrol/admin/assignments',
          { ngay: p.ngay, caTrucId: ca.id, khuVucId: khu.id, baoVeId, baoVeTen: p.ten })));
    }
  }

  // --- Sự cố (một đang mở, một đã xử lý) -----------------------------------------
  const incidents = await admin.get('/access/security/incidents');
  for (const s of SU_CO) {
    await step(`sự cố ${s.title}`, async () => {
      const { status, ...body } = s;
      const inc = await ensure(`sự cố ${s.title}`, incidents, x => x.title === s.title,
        () => admin.post('/access/security/incidents', body));
      if (inc.status !== status && !incidents.some(x => x.id === inc.id)) {
        await admin.patch(`/access/security/incidents/${inc.id}`, { status });
      }
    });
  }
  log('an-ninh: xong');
}
