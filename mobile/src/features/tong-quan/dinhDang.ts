/** Định dạng tiền/ngày và nhãn trạng thái — chép từ web (ResidentDashboardPage, resident/dinhDang.ts). */
export const tien = (vnd: number) => `${vnd.toLocaleString('vi-VN')} đ`;

export const ngay = (iso: string) =>
  new Date(iso).toLocaleDateString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric' });

export function dateTimeText(value: string) { return new Date(value).toLocaleString('vi-VN'); }

export function dateText(value: string | null) { return value ? new Date(`${value}T00:00:00`).toLocaleDateString('vi-VN') : 'Chưa xác định'; }
export function statusLabel(status: string) { return ({ PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt', USED: 'Đã sử dụng', CANCELLED: 'Đã hủy', REJECTED: 'Từ chối', NEW: 'Mới tạo', PROCESSING: 'Đang xử lý', DONE: 'Đã hoàn tất', CONFIRMED: 'Đã xác nhận' } as Record<string, string>)[status] ?? status; }
