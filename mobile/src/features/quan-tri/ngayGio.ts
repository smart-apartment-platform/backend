/**
 * Ô ngày/giờ trên mobile là ô chữ (không có thư viện chọn ngày) — thay
 * `<input type="date|datetime-local">` của web.
 */
/** "YYYY-MM-DD HH:mm" → Date (giờ máy); sai định dạng hoặc ngày không có thật thì null. */
export function parseLocalInput(value: string): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})$/.exec(value.trim());
  if (!m) return null;
  const [y, mo, d, h, mi] = m.slice(1).map(Number);
  const date = new Date(y, mo - 1, d, h, mi);
  return date.getFullYear() === y && date.getMonth() === mo - 1 && date.getDate() === d && date.getHours() === h && date.getMinutes() === mi ? date : null;
}

/** Chuỗi "YYYY-MM-DD" có phải ngày có thật không. */
export function isDateText(value: string) { return parseLocalInput(`${value} 00:00`) !== null; }
