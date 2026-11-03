/** Thứ Hai của tuần chứa `d` (giờ máy, không giờ). */
export function dauTuan(d: Date): Date {
  const x = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  x.setDate(x.getDate() - ((x.getDay() + 6) % 7));
  return x;
}

export function congNgay(d: Date, n: number): Date {
  const x = new Date(d);
  x.setDate(x.getDate() + n);
  return x;
}

/** `YYYY-MM-DD` theo giờ máy — KHÔNG dùng toISOString (lệch ngày theo UTC). */
export function isoNgay(d: Date): string {
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${d.getFullYear()}-${m}-${day}`;
}

const THU = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];

/** "T2 20/10" */
export function nhanNgay(d: Date): string {
  return `${THU[d.getDay()]} ${d.getDate()}/${d.getMonth() + 1}`;
}

/** Tên ca đã có tiền tố "Ca " thì giữ nguyên, tránh "Ca Ca A". */
export function nhanCa(ten: string): string {
  const t = ten.trim();
  return /^ca\s/i.test(t) ? t : `Ca ${t}`;
}
