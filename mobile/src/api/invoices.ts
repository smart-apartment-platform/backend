import { randomUUID } from 'expo-crypto';
import { apiFetch, apiFetchBlob, ApiError } from './client';
import { tatCaTrang, type Trang } from './trang';
// Danh mục loại phí dùng CHUNG với màn cư dân: backend chỉ có một bảng `fee_type`
// (V4__fee_type.sql), nên một bản sao thứ hai ở đây sẽ trôi khỏi bản gốc lúc nào không hay.
import { TEN_LOAI_PHI, luuFile } from './phiCuaToi';

interface InvoiceItemResponse {
  id: string; name: string; amount: number; feeTypeCode: string;
  unit: string | null; chiSoCu: number | null; chiSoMoi: number | null; soLuong: number | null; donGia: number | null;
}
interface PaymentResponse { id: string; amount: number; method: string; status: string; paidAt: string | null }
interface InvoiceResponse {
  id: string; code: string; apartmentCode: string; period: string; status: string;
  issueDate: string; dueDate: string; totalAmount: number; note: string | null;
  items: InvoiceItemResponse[]; payments: PaymentResponse[];
}

/**
 * Dạng hóa đơn màn hình đang dùng.
 *
 * Khác backend ở vài chỗ, gói gọn việc quy đổi trong file này:
 * - `apartmentCode`/`apartment`, `totalAmount`/`total`.
 * - Tiền: backend lưu VND đầy đủ, giao diện hiển thị theo nghìn đồng (nhãn "k") —
 *   chia ở đây, khớp cách `api/apartments.ts` đang làm.
 * - Không có `residentName`: đó là dữ liệu của residence-service, billing không biết.
 * - `paidDate` không phải cột trên hóa đơn — suy ra từ payment SUCCEEDED gần nhất
 *   trong `payments` (backend đã lọc sẵn SUCCEEDED, xem `InvoiceService.toResponse`).
 */
export interface Invoice {
  id: string; code: string; apartment: string; period: string; status: string;
  dueDate: string; total: number;                    // nghìn đồng
  note?: string;
  items: { name: string; amount: number; feeTypeCode: string;      // nghìn đồng
           chiSoCu?: number; chiSoMoi?: number; donGia?: number }[]; // donGia: VND đầy đủ
  paidDate?: string;
}

/**
 * Dòng khoản phí khi tạo/sửa. `feeTypeCode` là BẮT BUỘC ở backend (`ItemRequest` đánh
 * `@NotBlank`, `CreateInvoiceRequest` cascade bằng `@Valid`), và nó phải là một mã còn
 * `active` trong `billing.fee_type` — thiếu hoặc sai là 400 cho cả lần tạo lẫn lần sửa dòng
 * mục. Tên khoản suy ra từ chính loại phí (`TEN_LOAI_PHI`) nên hai thứ không thể lệch nhau.
 */
export type InvoiceItemInput = {
  feeTypeCode: string;
  amount: number;      // nghìn đồng
  // Dòng điện/nước: có đủ hai chỉ số thì backend tự tính tiền (bỏ qua `amount`).
  chiSoCu?: number;
  chiSoMoi?: number;
  donGia?: number;     // VND đầy đủ / đơn vị; bỏ trống = đơn giá của loại phí
};

export const LOAI_PHI_CHI_SO = ['ELECTRIC', 'WATER'];

export const coChiSo = (i: InvoiceItemInput) =>
  LOAI_PHI_CHI_SO.includes(i.feeTypeCode) && (i.chiSoCu != null || i.chiSoMoi != null);

/** Tiền (VND đầy đủ) của dòng chỉ số, tính giống backend — chỉ để hiển thị; null khi chưa đủ dữ liệu. */
export function tienTheoChiSo(i: InvoiceItemInput, donGiaMacDinh = 0): number | null {
  const gia = i.donGia ?? donGiaMacDinh;
  if (i.chiSoCu == null || i.chiSoMoi == null || i.chiSoMoi < i.chiSoCu || gia <= 0) return null;
  return Math.round((i.chiSoMoi - i.chiSoCu) * gia);
}

/** Đổi một dòng của giao diện thành `ItemRequest` của backend. */
function toItemRequest(i: InvoiceItemInput) {
  const base = { name: TEN_LOAI_PHI[i.feeTypeCode] ?? i.feeTypeCode, feeTypeCode: i.feeTypeCode };
  if (coChiSo(i)) {
    return { ...base, amount: 0, chiSoCu: i.chiSoCu, chiSoMoi: i.chiSoMoi, donGia: i.donGia || undefined };
  }
  return { ...base, amount: i.amount * 1000 };
}

/** unitPrice: VND đầy đủ. `active` có thể thiếu ở backend cũ — coi như đang dùng. */
export interface FeeType { code: string; name: string; unit: string; unitPrice: number; active?: boolean }

function toInvoice(r: InvoiceResponse): Invoice {
  const ganNhat = r.payments
    .filter((p): p is PaymentResponse & { paidAt: string } => p.status === 'SUCCEEDED' && p.paidAt !== null)
    .sort((a, b) => (a.paidAt < b.paidAt ? 1 : -1))[0];
  return {
    id: r.id, code: r.code, apartment: r.apartmentCode, period: r.period, status: r.status,
    dueDate: r.dueDate, total: Math.round(r.totalAmount / 1000),
    note: r.note ?? undefined,
    items: r.items.map(i => ({
      name: i.name, amount: Math.round(i.amount / 1000), feeTypeCode: i.feeTypeCode,
      chiSoCu: i.chiSoCu ?? undefined, chiSoMoi: i.chiSoMoi ?? undefined, donGia: i.donGia ?? undefined,
    })),
    paidDate: ganNhat?.paidAt,
  };
}

/** Thay sessionStorage của web: sống trong một lần mở app — đúng nghĩa "phiên". */
const sessionStorage = new Map<string, string>();

/**
 * Idempotency-Key ổn định theo HÓA ĐƠN cho "ghi nhận đã thu" — sinh mới mỗi lần bấm sẽ
 * xóa sạch tác dụng chống double-click của khóa này (xem cùng lý do trong `phiCuaToi.ts`).
 */
function idemKeyGhiNhanThuTien(invoiceId: string): string {
  const k = `srp.idem.manual.${invoiceId}`;
  let v = sessionStorage.get(k);
  if (!v) {
    v = randomUUID();
    sessionStorage.set(k, v);
  }
  return v;
}

export interface GenerateResult {
  created: number;
  skipped: number;
  alreadyInvoiced: number;
  noFee: number;
  notFound: number;
}

/** Một lần chạy tạo hóa đơn tự động (bảng `billing.auto_generate_run`). */
export interface AutoGenerateRun {
  period: string;               // YYYY-MM
  startedAt: string;
  finishedAt: string | null;
  createdCount: number | null;
  skippedCount: number | null;
  error: string | null;
  trigger: 'AUTO' | 'MANUAL' | string;
}

export const invoicesApi = {
  list: async (): Promise<Invoice[]> =>
    tatCaTrang<InvoiceResponse>((page, size) =>
      apiFetch<Trang<InvoiceResponse>>(`/billing/invoices?page=${page}&size=${size}`),
    ).then(ds => ds.map(toInvoice)),

  create: async (apartment: string, period: string, dueDate: string,
                 items: InvoiceItemInput[], note?: string): Promise<Invoice> =>
    toInvoice(await apiFetch<InvoiceResponse>('/billing/invoices', {
      method: 'POST',
      body: {
        apartmentCode: apartment, period, dueDate,
        items: items.map(toItemRequest),
        note: note?.trim() || undefined,
      },
    })),

  /** PATCH — chỉ sửa được dueDate/items/note, và chỉ khi hóa đơn còn UNPAID (backend
   *  chặn 409 nếu không). Đổi trạng thái dùng riêng `cancel`. */
  update: async (id: string, input: { dueDate?: string; note?: string; items?: InvoiceItemInput[] }): Promise<Invoice> =>
    toInvoice(await apiFetch<InvoiceResponse>(`/billing/invoices/${id}`, {
      method: 'PATCH',
      body: {
        ...(input.dueDate !== undefined && { dueDate: input.dueDate }),
        ...(input.note !== undefined && { note: input.note.trim() || undefined }),
        ...(input.items !== undefined && { items: input.items.map(toItemRequest) }),
      },
    })),

  /** Không có endpoint xóa hóa đơn — hủy (PATCH status=CANCELLED) là hành động thay
   *  thế duy nhất backend hỗ trợ. */
  cancel: async (id: string): Promise<Invoice> =>
    toInvoice(await apiFetch<InvoiceResponse>(`/billing/invoices/${id}`, {
      method: 'PATCH',
      body: { status: 'CANCELLED' },
    })),

  /**
   * Tạo hàng loạt. Gửi THẲNG danh sách mã căn chứ không gửi bộ lọc tòa/tầng: bản đọc
   * cục bộ `apartment_read` ở billing không có cột `floor`, còn ở đây ta đã có danh mục
   * căn hộ đầy đủ từ residence. Nhờ vậy khung xem trước và thứ thực sự được tạo luôn là
   * cùng một danh sách, không thể lệch nhau.
   */
  generate: (period: string, dueDate: string, apartmentCodes: string[]): Promise<GenerateResult> =>
    apiFetch('/billing/invoices/generate', {
      method: 'POST',
      body: { period, dueDate, apartmentCodes },
    }),

  /**
   * `PaymentController#record` nay bắt buộc `Idempotency-Key` (thiếu là 400) và trả 201
   * thay vì 200 — không có gì trong `apiFetch` so khớp mã trạng thái nên chỉ cần thêm
   * header. Khóa giữ theo hóa đơn ở sessionStorage, tiền tố khác với luồng MoMo của cư dân
   * (`srp.idem.<id>`) dù cùng invoiceId, để hai thao tác ghi tiền khác nhau không tranh
   * nhau một khóa.
   */
  recordManual: async (invoiceId: string, amount: number): Promise<PaymentResponse> => {
    const key = idemKeyGhiNhanThuTien(invoiceId);
    try {
      const res = await apiFetch<PaymentResponse>(`/billing/invoices/${invoiceId}/payments`, {
        method: 'POST',
        body: { amount: amount * 1000 },
        headers: { 'Idempotency-Key': key },
      });
      sessionStorage.delete(`srp.idem.manual.${invoiceId}`);
      return res;
    } catch (e) {
      // 409 = yêu cầu trước CÙNG khóa này chưa xong (double-click) — giữ khóa để lần bấm
      // lại hội tụ về đúng một lần ghi nhận, không phát sinh khóa mới rồi ghi trùng tiền.
      if (!(e instanceof ApiError) || e.status !== 409) {
        sessionStorage.delete(`srp.idem.manual.${invoiceId}`);
      }
      throw e;
    }
  },

  payMoMo: (invoiceId: string): Promise<{ payUrl: string }> =>
    apiFetch(`/billing/invoices/${invoiceId}/pay/momo`, { method: 'POST' }),

  /** Chỉ loại phí đang dùng — cho form hóa đơn. Danh mục đầy đủ để sửa đơn giá ở `api/feeTypes.ts`. */
  feeTypes: async (): Promise<FeeType[]> =>
    (await apiFetch<FeeType[]>('/billing/fee-types')).filter(f => f.active !== false),

  /** PDF hóa đơn (đường dành cho ADMIN/MANAGER của `InvoicePdfController`). */
  taiPdf: async (inv: Pick<Invoice, 'id' | 'apartment' | 'period'>) => {
    await luuFile(await apiFetchBlob(`/billing/invoices/${inv.id}/pdf`), `hoa-don-${inv.apartment}-${inv.period}.pdf`);
  },

  /** 12 lần chạy tạo hóa đơn tự động gần nhất. */
  autoRuns: (): Promise<AutoGenerateRun[]> => apiFetch('/billing/invoices/auto-runs'),

  /** Chạy ngay cho kỳ hiện tại (trigger MANUAL). Kỳ đã chạy ⇒ ApiError 409. */
  runAutoNow: (): Promise<AutoGenerateRun> =>
    apiFetch('/billing/invoices/auto-runs/run-now', { method: 'POST' }),

  confirm: (orderId: string): Promise<PaymentResponse> =>
    apiFetch(`/billing/payments/${orderId}/confirm`),
};
