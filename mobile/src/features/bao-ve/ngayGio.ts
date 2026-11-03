/** Ô ngày giờ là ô chữ "YYYY-MM-DD HH:mm" (thay `<input type="datetime-local">` của web). */
function pad2(n: number) { return String(n).padStart(2, '0'); }

/** Date → "YYYY-MM-DD HH:mm" theo giờ máy. */
export function toLocalInput(d: Date) { return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())} ${pad2(d.getHours())}:${pad2(d.getMinutes())}`; }

/** "YYYY-MM-DD HH:mm" → Date (giờ máy); sai định dạng hoặc ngày không có thật thì null. */
export function parseLocalInput(value: string): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}):(\d{2})$/.exec(value.trim());
  if (!m) return null;
  const [y, mo, d, h, mi] = m.slice(1).map(Number);
  const date = new Date(y, mo - 1, d, h, mi);
  return date.getFullYear() === y && date.getMonth() === mo - 1 && date.getDate() === d && date.getHours() === h && date.getMinutes() === mi ? date : null;
}
