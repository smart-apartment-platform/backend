import * as WebBrowser from 'expo-web-browser';
import { apiFetch } from '../../api/client';
import { phiCuaToiApi } from '../../api/phiCuaToi';

/**
 * Bản mobile của `BillingReturnPage` (web). Trên web MoMo redirect trình duyệt về
 * `/billing/return?orderId=...`; app thì không có trang đó: `redirectUrl` gửi MoMo là cấu
 * hình CỐ ĐỊNH phía backend (`MOMO_REDIRECT_URL`, mặc định `http://localhost:5173/billing/return`),
 * không truyền theo từng yêu cầu. Nên app mở `payUrl` trong phiên trình duyệt, chờ cư dân
 * đóng nó, rồi tự tìm `orderId` để xác nhận.
 */

// Khớp PaymentResponse của billing-service (bản web khai báo trong api/invoices.ts).
interface PaymentResponse { id: string; amount: number; method: string; status: string; paidAt: string | null }

/** Nếu backend có ngày đặt MOMO_REDIRECT_URL về scheme của app thì phiên sẽ tự đóng ở đây. */
const URL_QUAY_VE = 'smartres://billing/return';

export const xacNhan = (orderId: string) =>
  apiFetch<PaymentResponse>(`/billing/payments/${orderId}/confirm`);

/**
 * Mở `payUrl`, trả về khi trình duyệt đã đóng. `openAuthSessionAsync` (khác `openBrowserAsync`
 * vốn trả về ngay trên Android) chờ tới lúc cư dân quay lại app trên cả hai nền tảng.
 * Trả `orderId` nếu MoMo redirect về được app, ngược lại null.
 */
export async function moTrangMoMo(payUrl: string): Promise<string | null> {
  const kq = await WebBrowser.openAuthSessionAsync(payUrl, URL_QUAY_VE);
  if (kq.type !== 'success') return null;
  const m = /[?&]orderId=([^&#]+)/.exec(kq.url);
  return m ? decodeURIComponent(m[1]) : null;
}

/** Đơn MoMo còn PENDING mới nhất của hóa đơn — chính là đơn vừa mở trên trình duyệt. */
export async function timDonDangCho(invoiceId: string): Promise<string | null> {
  const t = await phiCuaToiApi.lichSu();
  const don = t.items
    .filter(g => g.invoiceId === invoiceId && g.method === 'MOMO' && g.status === 'PENDING' && g.orderId)
    .sort((a, b) => b.createdAt.localeCompare(a.createdAt))[0];
  return don?.orderId ?? null;
}
