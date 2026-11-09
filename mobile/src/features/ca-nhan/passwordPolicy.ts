/**
 * Chính sách mật khẩu — khớp identity-service (#7): ≥ 8 ký tự, có chữ và có số,
 * không trùng tên đăng nhập. Kiểm ở client chỉ để báo sớm; backend vẫn là nơi quyết định.
 */
export interface QuyTacMatKhau {
  ten: string;
  dat: boolean;
}

export function quyTacMatKhau(matKhau: string, username?: string): QuyTacMatKhau[] {
  const ds: QuyTacMatKhau[] = [
    { ten: 'Ít nhất 8 ký tự', dat: matKhau.length >= 8 },
    { ten: 'Có cả chữ và số', dat: /\p{L}/u.test(matKhau) && /\d/.test(matKhau) },
  ];
  if (username !== undefined) {
    const u = username.trim().toLowerCase();
    ds.push({ ten: 'Không trùng tên đăng nhập', dat: matKhau.length > 0 && (!u || matKhau.toLowerCase() !== u) });
  }
  return ds;
}

/** Câu lỗi đầu tiên nếu mật khẩu chưa đạt, `null` nếu đạt. */
export function loiMatKhau(matKhau: string, username?: string): string | null {
  const truot = quyTacMatKhau(matKhau, username).find(q => !q.dat);
  return truot ? `Mật khẩu chưa đạt yêu cầu: ${truot.ten.toLowerCase()}.` : null;
}
