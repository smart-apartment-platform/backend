// Chép từ web: frontend/src/pages/resident/dinhDang.ts
/** Định dạng ngày và nhãn trạng thái dùng chung cho các màn cư dân. */
export function dateText(value: string | null) { return value ? new Date(`${value}T00:00:00`).toLocaleDateString('vi-VN') : 'Chưa xác định'; }
export function statusLabel(status: string) { return ({ PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt', USED: 'Đã sử dụng', CANCELLED: 'Đã hủy', REJECTED: 'Từ chối', NEW: 'Mới tạo', PROCESSING: 'Đang xử lý', DONE: 'Đã hoàn tất', CONFIRMED: 'Đã xác nhận' } as Record<string, string>)[status] ?? status; }
