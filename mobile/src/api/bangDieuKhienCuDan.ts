import { residentsApi } from './residents';
import { apartmentsApi, type Apartment } from './apartments';
import { phiCuaToiApi } from './phiCuaToi';
import { residentPortalApi, type ResidentNotification, type ResidentRequest } from './residentPortal';

/**
 * Số liệu cho bảng điều khiển của CƯ DÂN.
 *
 * Cùng nguyên tắc với bảng điều khiển quản trị: mỗi khối mang theo `that: boolean`, nên
 * "đây là dữ liệu giả" là thuộc tính của DỮ LIỆU chứ không phải thứ màn hình phải tự nhớ.
 * Nhờ vậy không thể lỡ hiển thị một con số bịa mà quên đánh dấu.
 *
 * Cả bốn khối đều lấy thật từ backend.
 */
export interface Khoi<T> {
  duLieu: T;
  that: boolean;
}

/** Căn hộ của cư dân, gộp từ hồ sơ cư dân và danh mục căn hộ. */
export interface CanHoCuaToi {
  maCanHo: string;
  toa: string;
  tang: number | null;
  dienTich: number | null;
  phongNgu: number | null;
  phongTam: number | null;
  phiThang: number | null;   // nghìn đồng, đúng đơn vị của api/apartments.ts
  nguoiO: string[];
}

export interface DongHoaDon {
  id: string;
  ky: string;              // "2026-09"
  hanTra: string;
  soTien: number;          // VND đầy đủ
  quaHan: boolean;
}

export interface PhiCanThanhToan {
  tongConNo: number;         // VND đầy đủ, đúng đơn vị của api/phiCuaToi.ts
  soHoaDon: number;
  /** Hạn gần nhất trong các hóa đơn còn nợ; null khi không nợ gì. */
  hanGanNhat: string | null;
  /** Có hóa đơn nào đã quá hạn không. */
  coQuaHan: boolean;
  /** Vài hóa đơn còn nợ, hạn gần nhất lên đầu. Rỗng khi đã trả hết. */
  sapDenHan: DongHoaDon[];
  /** Kỳ gần nhất đã thanh toán xong; null khi chưa trả kỳ nào. */
  kyDaTraGanNhat: string | null;
}

/** Nhóm thông báo để tô màu. `type` ở backend là chuỗi tự do — loại lạ rơi về CHUNG. */
export type LoaiThongBao = 'YEU_CAU' | 'TIEN_ICH' | 'PHUONG_TIEN' | 'CHUNG';

export interface ThongBao {
  id: string;
  tieuDe: string;
  noiDung: string;
  loai: LoaiThongBao;
  ngay: string;      // ISO
  daDoc: boolean;
}

/** Chỉ hai trạng thái còn mở; DONE/CANCELLED không thuộc thẻ "đang xử lý". */
export type TrangThaiYeuCau = 'NEW' | 'PROCESSING';

export interface YeuCau {
  id: string;
  tieuDe: string;
  trangThai: TrangThaiYeuCau;
  ngayGui: string;   // ISO
}

export interface SoLieuCuDan {
  canHo: Khoi<CanHoCuaToi | null>;
  phi: Khoi<PhiCanThanhToan>;
  thongBao: Khoi<ThongBao[]>;
  yeuCau: Khoi<YeuCau[]>;
}

/** Thẻ để LIẾC: vài mục mới nhất là đủ, muốn xem hết đã có trang riêng. */
const SO_DONG = 3;

/** Các trạng thái còn phải trả tiền. PROCESSING vẫn tính là còn nợ vì tiền chưa về. */
const CON_NO = new Set(['UNPAID', 'OVERDUE', 'PROCESSING']);

export async function napSoLieuCuDan(): Promise<SoLieuCuDan> {
  // Gọi song song: các nguồn không phụ thuộc nhau. Danh mục căn hộ phải lấy cả trang vì
  // backend chưa có endpoint "một căn theo mã" — xem ghi chú ở ghepCanHo().
  const [hoSo, hoaDon, dsCanHo, tb, yc] = await Promise.all([
    residentsApi.getMe(),
    phiCuaToiApi.danhSach({ size: 200 }),
    apartmentsApi.list(),
    residentPortalApi.notifications(),
    residentPortalApi.requests(),
  ]);

  return {
    canHo: { duLieu: ghepCanHo(hoSo.apartmentCode, hoSo.block, dsCanHo), that: true },
    phi: { duLieu: gomPhi(hoaDon.totalDue, hoaDon.page.items), that: true },
    thongBao: { duLieu: tb.slice(0, SO_DONG).map(doiThongBao), that: true },
    yeuCau: { duLieu: gomYeuCau(yc), that: true },
  };
}

const LOAI_THONG_BAO: Record<string, LoaiThongBao> = {
  SERVICE_REQUEST_STATUS: 'YEU_CAU',
  BOOKING_STATUS: 'TIEN_ICH',
  VEHICLE_DECISION: 'PHUONG_TIEN',
};

/** Backend đã trả thông báo mới nhất lên đầu (order by createdAt desc). */
function doiThongBao(n: ResidentNotification): ThongBao {
  return {
    id: n.id, tieuDe: n.title, noiDung: n.text, loai: LOAI_THONG_BAO[n.type] ?? 'CHUNG',
    ngay: n.createdAt, daDoc: n.read,
  };
}

function gomYeuCau(ds: ResidentRequest[]): YeuCau[] {
  return ds
    .filter((r): r is ResidentRequest & { status: TrangThaiYeuCau } => r.status === 'NEW' || r.status === 'PROCESSING')
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
    .slice(0, SO_DONG)
    .map(r => ({ id: r.id, tieuDe: r.title, trangThai: r.status, ngayGui: r.createdAt }));
}

/**
 * Ghép mã căn hộ trong hồ sơ cư dân với danh mục căn hộ.
 *
 * `residents/me` chỉ trả về MÃ căn, không có diện tích/phòng ngủ/phí tháng. Backend chưa
 * có `GET /apartments/{code}` nên phải lấy danh mục rồi tìm. Không tìm thấy thì trả về
 * phần biết chắc (mã căn, tòa) thay vì null — cư dân vẫn cần thấy mình ở căn nào kể cả
 * khi mã đó đã bị xóa khỏi danh mục.
 */
function ghepCanHo(maCanHo: string, toa: string, ds: Apartment[]): CanHoCuaToi | null {
  if (!maCanHo) return null;
  const a = ds.find(x => x.number === maCanHo);
  return {
    maCanHo,
    toa: a?.block ?? toa,
    tang: a?.floor ?? null,
    dienTich: a?.area ?? null,
    phongNgu: a?.bedrooms ?? null,
    phongTam: a?.bathrooms ?? null,
    phiThang: a?.monthlyFee ?? null,
    nguoiO: a?.residentName ? a.residentName.split(', ') : [],
  };
}

function gomPhi(
  tongConNo: number,
  hoaDon: { id: string; period: string; status: string; dueDate: string; totalAmount: number }[],
): PhiCanThanhToan {
  const conNo = hoaDon.filter(h => CON_NO.has(h.status));
  const hanSapXep = conNo.map(h => h.dueDate).sort();
  const homNay = new Date().toISOString().slice(0, 10);

  // Ba dòng là đủ: thẻ này để LIẾC, muốn xem hết thì đã có nút sang /phi-cua-toi.
  const sapDenHan = [...conNo]
    .sort((a, b) => a.dueDate.localeCompare(b.dueDate))
    .slice(0, 3)
    .map(h => ({
      id: h.id, ky: h.period, hanTra: h.dueDate,
      soTien: h.totalAmount, quaHan: h.dueDate < homNay,
    }));

  // Khi không còn nợ gì, thẻ sẽ trống trơn. Kỳ đã trả gần nhất là thông tin THẬT lấp vào
  // chỗ đó — tốt hơn một khoảng trắng, và tốt hơn một câu chúc mừng rỗng nghĩa.
  const kyDaTra = hoaDon.filter(h => h.status === 'PAID').map(h => h.period).sort();

  return {
    tongConNo,
    soHoaDon: conNo.length,
    hanGanNhat: hanSapXep[0] ?? null,
    coQuaHan: hanSapXep.some(h => h < homNay),
    sapDenHan,
    kyDaTraGanNhat: kyDaTra.at(-1) ?? null,
  };
}
