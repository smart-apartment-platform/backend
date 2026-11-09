/**
 * Định dạng phân trang dùng chung cho mọi endpoint liệt kê — khớp `Trang<T>` của backend.
 *
 * `total` là **tổng số bản ghi** thỏa điều kiện, không phải số bản ghi của trang hiện tại.
 */
export interface Trang<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
  pages: number;
}

/**
 * Kéo hết mọi trang.
 *
 * Các màn hình hiện tìm kiếm và lọc **ở client**, nên vẫn cần đủ dữ liệu. Backend giới hạn
 * mỗi trang tối đa 200 bản ghi để không ai kéo cả bảng trong một lần, nên ở đây lặp cho tới
 * hết. Đây là bước đệm: khi số bản ghi lớn, phải chuyển tìm kiếm/lọc xuống backend rồi mới
 * bỏ được vòng lặp này.
 */
export async function tatCaTrang<T>(
  nap: (page: number, size: number) => Promise<Trang<T>>,
): Promise<T[]> {
  const SIZE = 200;
  const dau = await nap(0, SIZE);
  if (dau.pages <= 1) return dau.items;

  const conLai = await Promise.all(
    Array.from({ length: dau.pages - 1 }, (_, i) => nap(i + 1, SIZE)),
  );
  return [...dau.items, ...conLai.flatMap(t => t.items)];
}
