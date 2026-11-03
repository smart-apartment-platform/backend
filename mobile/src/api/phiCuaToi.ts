import { randomUUID } from 'expo-crypto';
import { apiFetch, apiFetchBlob } from './client';
import { luuFile } from './luuFile';
import type { Trang } from './trang';
export { luuFile };

/** Thay sessionStorage của web: sống trong một lần mở app — đúng nghĩa "phiên". */
const sessionStorage = new Map<string, string>();

/**
 * API cư dân xem/trả khoản phí của CĂN HỘ CỦA CHÍNH MÌNH — khác hẳn `api/invoices.ts`
 * (màn quản trị cả tòa nhà). Backend: `CuDanBillingController` (tiền tố `/toi` cố ý nằm
 * trong đường dẫn, xem javadoc controller đó).
 */

export interface DongKhoanPhi {
  id: string;
  name: string;
  amount: number;
  feeTypeCode: string;
  // Chỉ dòng điện/nước nhập chỉ số mới có; đơn giá là VND đầy đủ, snapshot lúc lập hóa đơn.
  unit: string | null;
  chiSoCu: number | null;
  chiSoMoi: number | null;
  soLuong: number | null;
  donGia: number | null;
}

export type TrangThaiHoaDon = 'UNPAID' | 'PROCESSING' | 'PAID' | 'OVERDUE' | 'CANCELLED';

export interface HoaDon {
  id: string;
  code: string;
  apartmentCode: string;
  period: string;
  status: TrangThaiHoaDon;
  issueDate: string;
  dueDate: string;
  totalAmount: number; // VND đầy đủ — KHÔNG nhân/chia 1000 như invoices.ts của admin
  note: string | null;
  items: DongKhoanPhi[];
}

// Khop MyInvoicesResponse(apartmentCode, totalDue, page) cua billing-service.
export interface HoaDonCuaToi {
  apartmentCode: string;
  totalDue: number;
  page: Trang<HoaDon>;
}

export interface GiaoDich {
  id: string;
  invoiceId: string;
  invoiceCode: string | null;
  amount: number;
  method: 'MANUAL' | 'MOMO';
  status: 'PENDING' | 'SUCCEEDED' | 'FAILED';
  orderId: string | null;
  providerTxnId: string | null;
  paidAt: string | null;
  createdAt: string;
}

export const TEN_LOAI_PHI: Record<string, string> = {
  MANAGEMENT: 'Phí quản lý',
  PARKING: 'Phí gửi xe',
  ELECTRIC: 'Phí điện',
  WATER: 'Phí nước',
  SERVICE: 'Phí dịch vụ',
  OTHER: 'Phí khác',
};

/**
 * HẠN của khóa Idempotency-Key. Tuổi thọ THẬT của cái `payUrl` mà backend cache lại dưới khóa
 * này là `MoMoGateway.HAN_DON_GUI_MOMO` (20 phút) — giá trị `orderExpireTime` ta gửi cho MoMo —
 * KHÔNG PHẢI `PaymentService.HAN_DON` (25 phút, xem javadoc ở `PaymentService.java:26-40`: 25
 * phút cố ý dài hơn để `conHan()` còn trả true một lúc sau khi MoMo đã đóng đơn).
 *
 * Nên `HAN_KHOA_MS` = 20 phút đang BẰNG vòng đời payUrl chứ không nằm an toàn dưới nó, và đó là
 * chỗ cư dân vẫn có thể bị nhốt tạm thời: backend cache `PayResponse` trong
 * `billing.idempotency_key` VĨNH VIỄN (job dọn khóa quá 24 giờ mà spec §5 hứa chưa bao giờ được
 * viết — chỉ có mỗi index `idx_idempotency_created` của nó). Cư dân bấm lại trong khoảng 20–25
 * phút kể từ lần bấm đầu sẽ nhận đúng khóa MỚI ở phía này (đúng) — nhưng `startMoMo` nhịp 0 ở
 * backend đọc `conHan()` (dùng HAN_DON = 25 phút) vẫn thấy true nên trả lại đúng cái `payUrl` đã
 * chết, rồi backend cache nó dưới khóa mới thêm 20 phút nữa. Cửa sổ kẹt cộng dồn khoảng 40 phút
 * kể từ lần bấm đầu tiên — có giới hạn, KHÔNG mất tiền (không có đường nào sinh đơn MoMo thứ
 * hai), nhưng cư dân bấm lại trong cửa sổ đó vẫn thấy lỗi ở MoMo.
 *
 * Rút ngắn `HAN_KHOA_MS` ở đây chỉ THU HẸP chứ không XÓA được khe này, vì gốc vấn đề nằm ở
 * backend chọn nhầm hằng số khi quyết định tái dùng đơn. Cách sửa triệt để thuộc phía backend:
 * hoặc viết job dọn khóa idempotency mà spec §5 đã hứa, hoặc cho quyết định tái dùng đơn ở
 * `startMoMo` nhịp 0 dùng `HAN_DON_GUI_MOMO` thay vì `HAN_DON`. Không đổi ở đây.
 *
 * KHÔNG áp cùng cách này cho `srp.idem.manual.*` của luồng admin (`api/invoices.ts`): khóa đó
 * cache một lần GHI TIỀN đã hoàn tất, không phải một URL có hạn. Để nó hết hạn là mở đường
 * ghi nhận thu tiền lần hai.
 */
const HAN_KHOA_MS = 20 * 60 * 1000;

interface KhoaDaLuu { v: string; ts: number }

/**
 * Idempotency-Key phải ổn định theo HÓA ĐƠN, không sinh mới mỗi lần bấm nút "Thanh toán
 * MoMo". Sinh mới mỗi lần bấm là một khóa lạ với backend — backend coi là một yêu cầu MỚI
 * — và cả lớp phòng thủ Idempotency-Key (spec §5 lớp 3) thành vô nghĩa: bấm nhầm hai lần
 * (hoặc double-click, hoặc F5 rồi bấm lại) sẽ tạo hai đơn MoMo cho cùng một hóa đơn.
 *
 * Ổn định TRONG HẠN (xem `HAN_KHOA_MS`), không phải mãi mãi. `BillingReturnPage` dọn khóa
 * khi MoMo đã trả kết quả về; `ResidentBillingPage` dọn sớm hơn khi biết chắc backend CHƯA
 * commit gì (lỗi khác 409 — xem xử lý ở đó).
 */
function khoaIdempotency(invoiceId: string): string {
  const k = `srp.idem.${invoiceId}`;
  const daLuu = sessionStorage.get(k);
  if (daLuu) {
    try {
      const { v, ts } = JSON.parse(daLuu) as KhoaDaLuu;
      if (typeof v === 'string' && Date.now() - ts < HAN_KHOA_MS) return v;
    } catch {
      // Khóa của phiên trước lưu ở định dạng chuỗi trần: coi như hết hạn, cấp khóa mới.
    }
  }
  const v = randomUUID();
  sessionStorage.set(k, JSON.stringify({ v, ts: Date.now() } satisfies KhoaDaLuu));
  return v;
}

export function xoaKhoaIdempotency(invoiceId: string) {
  sessionStorage.delete(`srp.idem.${invoiceId}`);
}

/**
 * Hóa đơn vừa được đẩy sang MoMo. `/billing/return` chỉ nhận được `orderId` và
 * `PaymentResponse` của `confirm()` không mang `invoiceId`, nên không có cách nào khác để
 * biết PHẢI dọn khóa nào — trước đây trang đó dọn `srp.idem.*` của MỌI hóa đơn, phá cả khóa
 * đang dùng dở của một hóa đơn khác trong cùng tab.
 *
 * Tên KHÔNG mang tiền tố `srp.idem.` để không lọt vào bất kỳ vòng dọn nào theo tiền tố đó.
 */
const KHOA_DANG_TRA = 'srp.hoaDonDangTra';

export function hoaDonVuaTra(): string | null {
  return sessionStorage.get(KHOA_DANG_TRA) ?? null;
}

export function quenHoaDonDangTra() {
  sessionStorage.delete(KHOA_DANG_TRA);
}

export const phiCuaToiApi = {
  danhSach: (params: { period?: string; status?: string; page?: number; size?: number } = {}) => {
    const q = new URLSearchParams();
    if (params.period) q.set('period', params.period);
    if (params.status) q.set('status', params.status);
    if (params.page != null) q.set('page', String(params.page));
    if (params.size != null) q.set('size', String(params.size));
    const qs = q.toString();
    return apiFetch<HoaDonCuaToi>(`/billing/invoices/toi${qs ? `?${qs}` : ''}`);
  },

  chiTiet: (id: string) => apiFetch<HoaDon>(`/billing/invoices/toi/${id}`),

  /** Idempotency-Key bắt buộc ở tầng backend — thiếu là 400. */
  traMoMo: async (id: string) => {
    const res = await apiFetch<{ payUrl: string }>(`/billing/invoices/toi/${id}/pay/momo`, {
      method: 'POST',
      headers: { 'Idempotency-Key': khoaIdempotency(id) },
    });
    return res;
  },

  /** PDF hóa đơn / biên nhận của căn mình (404 nếu hóa đơn thuộc căn khác). */
  taiPdf: async (hd: Pick<HoaDon, 'id' | 'apartmentCode' | 'period'>) => {
    const blob = await apiFetchBlob(`/billing/invoices/toi/${hd.id}/pdf`);
    await luuFile(blob, `hoa-don-${hd.apartmentCode}-${hd.period}.pdf`);
  },

  lichSu: (page = 0, size = 50) =>
    apiFetch<Trang<GiaoDich>>(`/billing/payments/toi?page=${page}&size=${size}`),
};

/** "chỉ số cũ → mới = N kWh × đơn giá" cho dòng điện/nước; null với dòng thường. */
export function moTaChiSo(d: DongKhoanPhi): string | null {
  if (d.soLuong == null || d.donGia == null) return null;
  const so = (v: number | null) => (v == null ? '—' : v.toLocaleString('vi-VN'));
  return `${so(d.chiSoCu)} → ${so(d.chiSoMoi)} = ${so(d.soLuong)}${d.unit ? ' ' + d.unit : ''} × ${d.donGia.toLocaleString('vi-VN')} đ`;
}
