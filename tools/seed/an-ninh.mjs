// Seed mảng an ninh: cổng + camera, khu tuần tra Tòa A1 + Hầm xe B1, 3 ca trực + lịch 2 tuần cho bảo vệ, sự cố.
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
  { name: 'Camera sảnh chính tòa A1', location: 'Sảnh chính tầng 1 tòa A1', status: 'ONLINE', ipAddress: '192.168.10.21', resolution: '1080P', brand: 'Hikvision' },
  { name: 'Camera hầm xe B1', location: 'Lối xuống hầm B1', status: 'ONLINE', ipAddress: '192.168.10.22', resolution: '2K', brand: 'Dahua' },
];

const KHU = [
  { ten: 'Tòa A1', moTa: 'Tuần tra tòa A1 và khuôn viên quanh tòa', diem: [
    { ten: 'Sảnh chính tòa A1', huongDan: 'Kiểm tra cửa kính, đèn sảnh, khách lạ', thuTu: 1 },
    { ten: 'Sảnh phụ tòa A1', huongDan: 'Kiểm tra cửa kính, đèn sảnh, khách lạ', thuTu: 2 },
    { ten: 'Phòng kỹ thuật điện', huongDan: 'Cửa khóa, không mùi khét, tủ điện đóng', thuTu: 3 },
    { ten: 'Lối thoát hiểm tầng 1', huongDan: 'Cửa thoát hiểm không bị chặn, đèn exit sáng', thuTu: 4 },
  ] },
  { ten: 'Hầm xe B1', moTa: 'Tuần tra hầm gửi xe, phòng bơm và lối lên sảnh', diem: [
    { ten: 'Lối xuống hầm', huongDan: 'Barie hoạt động, không xe đỗ chắn lối', thuTu: 1 },
    { ten: 'Phòng bơm', huongDan: 'Không rò nước, máy bơm không kêu lạ', thuTu: 2 },
    { ten: 'Khu sạc xe điện', huongDan: 'Không mùi khét, dây sạc gọn, bình chữa cháy đủ', thuTu: 3 },
  ] },
];
// Ba ca 8 tiếng nối nhau phủ 24h (ca đêm qua nửa đêm).
const CA = [
  { ten: 'Ca sáng', gioBatDau: '06:00:00', gioKetThuc: '14:00:00' },
  { ten: 'Ca chiều', gioBatDau: '14:00:00', gioKetThuc: '22:00:00' },
  { ten: 'Ca đêm', gioBatDau: '22:00:00', gioKetThuc: '06:00:00' },
];
// Lịch xoay vòng theo ngày (chẵn/lẻ): mỗi bảo vệ trực sáng + chiều (06–22) mỗi ngày nên luôn
// thao tác được trong giờ demo; đổi khu giữa ca để có bàn giao giữa hai người, ca đêm luân phiên.
const LICH = [
  [ // ngày chẵn
    { ca: 'Ca sáng', khu: 'Tòa A1', user: 'hung.le' },
    { ca: 'Ca sáng', khu: 'Hầm xe B1', user: 'toan.pham' },
    { ca: 'Ca chiều', khu: 'Tòa A1', user: 'phuoc.nguyen' },
    { ca: 'Ca chiều', khu: 'Hầm xe B1', user: 'nam.vo' },
    { ca: 'Ca đêm', khu: 'Tòa A1', user: 'toan.pham' },
  ],
  [ // ngày lẻ
    { ca: 'Ca sáng', khu: 'Tòa A1', user: 'phuoc.nguyen' },
    { ca: 'Ca sáng', khu: 'Hầm xe B1', user: 'nam.vo' },
    { ca: 'Ca chiều', khu: 'Tòa A1', user: 'hung.le' },
    { ca: 'Ca chiều', khu: 'Hầm xe B1', user: 'toan.pham' },
    { ca: 'Ca đêm', khu: 'Tòa A1', user: 'nam.vo' },
  ],
];
/** Lịch từ hôm qua (ca đêm đang chạy) tới hết 13 ngày tới. */
const TU_NGAY = -1, DEN_NGAY = 13;

const SU_CO = [
  { title: 'Cửa thoát hiểm tầng 1 (cầu thang B) bị chặn bởi xe đạp', incidentType: 'FIRE_SAFETY', severity: 'MEDIUM',
    location: 'Tòa A1 - tầng 1', description: 'Cư dân để xe đạp chắn lối thoát hiểm, đã nhắc nhưng chưa dọn.', status: 'OPEN' },
  { title: 'Người lạ đi theo cư dân vào sảnh chính tòa A1', incidentType: 'UNUSUAL_ACCESS', severity: 'HIGH',
    location: 'Sảnh chính tòa A1', description: 'Một người không có thẻ đi theo cư dân vào sảnh, bảo vệ đã mời ra và ghi nhận.', status: 'RESOLVED' },
  { title: 'Đèn chiếu sáng lối xuống hầm B1 bị hỏng', incidentType: 'OTHER', severity: 'LOW',
    location: 'Lối xuống hầm B1', description: 'Hai bóng đèn LED ở dốc xuống hầm không sáng, xe vào buổi tối khó quan sát.', status: 'INVESTIGATING' },
  { title: 'Va quẹt xe máy trong hầm xe', incidentType: 'PROPERTY_DAMAGE', severity: 'MEDIUM',
    location: 'Hầm xe B1 - khu B', description: 'Hai xe máy va quẹt khi lùi ra, đã trích camera và mời hai bên làm việc với ban quản lý.', status: 'RESOLVED' },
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
  const khuTheoTen = {};
  for (const k of KHU) {
    const { diem: dsDiem, ...body } = k;
    const khu = await step(`khu ${k.ten}`, () => ensure(`khu ${k.ten}`, zones, x => x.ten === k.ten,
      () => admin.post('/access/security/patrol/admin/zones', body)));
    if (!khu) continue;
    khuTheoTen[k.ten] = khu;
    const diem = await admin.get(`/access/security/patrol/admin/zones/${khu.id}/checkpoints`);
    for (const d of dsDiem) {
      await step(`checkpoint ${d.ten}`, () => ensure(`checkpoint ${d.ten}`, diem, x => x.ten === d.ten,
        () => admin.post(`/access/security/patrol/admin/zones/${khu.id}/checkpoints`, d)));
    }
  }
  const shifts = await admin.get('/access/security/patrol/admin/shifts');
  const caTheoTen = {};
  for (const c of CA) {
    const ca = await step(`ca ${c.ten}`, () => ensure(`ca ${c.ten}`, shifts, x => x.ten === c.ten,
      () => admin.post('/access/security/patrol/admin/shifts', c)));
    if (ca) caTheoTen[c.ten] = ca;
  }

  // Ten lay tu identity: tai khoan da ton tai truoc seed co the mang ten khac TAI_KHOAN trong core.mjs.
  const staff = await admin.get('/identity/staff');
  const tenTheoId = Object.fromEntries(staff.map(x => [x.id, x.fullName]));
  const lich = await admin.get(`/access/security/patrol/admin/assignments?from=${ngayVN(TU_NGAY)}&to=${ngayVN(DEN_NGAY)}`);
  let soMoi = 0;
  for (let off = TU_NGAY; off <= DEN_NGAY; off++) {
    const ngayPc = ngayVN(off);
    const soNgay = Math.round(Date.parse(ngayPc) / 86400000);
    for (const p of LICH[soNgay % 2]) {
      const ca = caTheoTen[p.ca], khu = khuTheoTen[p.khu], baoVeId = ctx.userIds[p.user];
      if (!ca || !khu || !baoVeId) continue;
      const ten = tenTheoId[baoVeId];
      if (!ten) continue;
      const cu = lich.find(x => x.ngay === ngayPc && x.caTrucId === ca.id && x.baoVeId === baoVeId);
      if (cu && cu.baoVeTen === ten) continue;
      // Luot cu ghi sai ten (seed truoc ghi cung): xoa roi tao lai; luot da co ket qua tuan tra thi giu nguyen.
      if (cu && !(await step(`xóa lượt sai tên ${p.user} ${ngayPc}`, () => admin.del(`/access/security/patrol/admin/assignments/${cu.id}`).then(() => true)))) continue;
      const ok = await step(`phân công ${p.user} ${ngayPc} ${p.ca}`, () => admin.post('/access/security/patrol/admin/assignments',
        { ngay: ngayPc, caTrucId: ca.id, khuVucId: khu.id, baoVeId, baoVeTen: ten }));
      if (ok) soMoi++;
    }
  }
  log(`+ ${soMoi} lượt phân công tạo/sửa tên (${ngayVN(TU_NGAY)} → ${ngayVN(DEN_NGAY)})`);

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
