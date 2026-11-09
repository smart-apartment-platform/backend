import { apartmentsApi } from './apartments';
import { residentsApi } from './residents';
import { invoicesApi } from './invoices';
import { managerApi } from './manager';
import { accessApi } from './access';
import { alertsApi } from './alerts';

/**
 * Số liệu cho bảng điều khiển.
 *
 * Mỗi chỉ số mang theo `that: boolean` — nguồn gốc của con số là một thuộc tính của
 * DỮ LIỆU, không phải thứ giao diện phải tự nhớ. Nhờ vậy không thể lỡ hiển thị một
 * số giả mà quên đánh dấu.
 */
export interface ChiSo {
  giaTri: number;
  that: boolean;
}

/** Ba tình trạng căn hộ, đúng CHECK constraint của `residence.apartment`. */
export type TinhTrang = 'OCCUPIED' | 'VACANT' | 'MAINTENANCE';

export interface PhanBo {
  OCCUPIED: number;
  VACANT: number;
  MAINTENANCE: number;
}

export interface PhanBoTheoToa extends PhanBo {
  toa: string;
  tong: number;
}

/** Một căn còn nợ, đã gộp mọi hóa đơn chưa thu của căn đó. */
export interface CanNo {
  canHo: string;
  soTien: number;   // nghìn đồng
  soHoaDon: number;
}

export interface SoLieuBangDieuKhien {
  /** Xếp hạng giảm dần theo số tiền còn nợ. Rỗng nghĩa là không ai nợ. */
  topNo: CanNo[];
  /** Toàn khu, dùng cho thanh tỷ lệ lấp đầy. */
  lapDay: PhanBo;
  /** Từng tòa, sắp theo mã tòa. */
  theoToa: PhanBoTheoToa[];
  tongCanHo: ChiSo;
  tongCuDan: ChiSo;
  daThu: ChiSo;              // nghìn đồng
  chuaThu: ChiSo;            // nghìn đồng
  yeuCauDangXuLy: ChiSo;
  khachTrongChungCu: ChiSo;
  luotVaoHomNay: ChiSo;
  luotRaHomNay: ChiSo;
  /** Sự cố an ninh OPEN|INVESTIGATING. null = không tải được (không làm hỏng cả bảng điều khiển). */
  suCoDangMo: ChiSo | null;
  /** Cảnh báo AI tại cổng còn MOI. null = không tải được. */
  canhBaoChuaXuLy: ChiSo | null;
}

const todayISO = () => new Date().toISOString().slice(0, 10);

/**
 * "Chưa thu" gồm cả PROCESSING và OVERDUE, và suy ra quá hạn từ `dueDate` — giống hệt
 * cách `BillingManagementPage` tính. Hai màn hình mà đếm khác nhau thì một trong hai sai,
 * và không ai biết là cái nào.
 */
const conNo = (status: string, dueDate: string) =>
  status === 'UNPAID' || status === 'PROCESSING' || status === 'OVERDUE'
  || (status === 'UNPAID' && dueDate < todayISO());

/** Số an ninh là phần phụ: lỗi (403/404 khi backend chưa mở quyền) chỉ làm ô đó hiện "—". */
const hoacNull = <T,>(p: Promise<T>): Promise<T | null> => p.catch(() => null);

export async function napSoLieu(): Promise<SoLieuBangDieuKhien> {
  const [canHo, cuDan, hoaDon, quanLy, homNay, suCo, canhBao] = await Promise.all([
    apartmentsApi.list(),
    residentsApi.list(),
    invoicesApi.list(),
    managerApi.overview(),
    accessApi.today(),
    hoacNull(accessApi.incidents()),
    hoacNull(alertsApi.demMoi()),
  ]);

  const daThu = hoaDon.filter(i => i.status === 'PAID').reduce((s, i) => s + i.total, 0);
  const chuaThu = hoaDon.filter(i => conNo(i.status, i.dueDate)).reduce((s, i) => s + i.total, 0);

  const dem = (ds: { status: string }[]): PhanBo => ({
    OCCUPIED: ds.filter(a => a.status === 'OCCUPIED').length,
    VACANT: ds.filter(a => a.status === 'VACANT').length,
    MAINTENANCE: ds.filter(a => a.status === 'MAINTENANCE').length,
  });

  const theoToa = [...new Set(canHo.map(a => a.block))].sort().map(toa => {
    const ds = canHo.filter(a => a.block === toa);
    return { toa, tong: ds.length, ...dem(ds) };
  });

  const goNo = new Map<string, CanNo>();
  for (const i of hoaDon.filter(x => conNo(x.status, x.dueDate))) {
    const cu = goNo.get(i.apartment) ?? { canHo: i.apartment, soTien: 0, soHoaDon: 0 };
    goNo.set(i.apartment, { ...cu, soTien: cu.soTien + i.total, soHoaDon: cu.soHoaDon + 1 });
  }
  const topNo = [...goNo.values()].sort((a, b) => b.soTien - a.soTien);

  return {
    topNo,
    lapDay: dem(canHo),
    theoToa,
    tongCanHo: { giaTri: canHo.length, that: true },
    tongCuDan: { giaTri: cuDan.length, that: true },
    daThu: { giaTri: daThu, that: true },
    chuaThu: { giaTri: chuaThu, that: true },
    yeuCauDangXuLy: { giaTri: quanLy.openRequests, that: true },
    khachTrongChungCu: { giaTri: homNay.visitorsInside, that: true },
    luotVaoHomNay: { giaTri: homNay.entriesToday, that: true },
    luotRaHomNay: { giaTri: homNay.exitsToday, that: true },
    suCoDangMo: suCo && {
      giaTri: suCo.filter(i => i.status === 'OPEN' || i.status === 'INVESTIGATING').length, that: true,
    },
    canhBaoChuaXuLy: canhBao && { giaTri: canhBao.soLuong, that: true },
  };
}
