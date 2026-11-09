/** Mã loại phản ánh (backend validate); dữ liệu cũ là chuỗi tự do nên mã lạ hiển thị nguyên văn. */
export const LOAI_PHAN_ANH: { ma: string; nhan: string }[] = [
  { ma: 'DIEN', nhan: 'Điện' },
  { ma: 'NUOC', nhan: 'Nước' },
  { ma: 'THIET_BI', nhan: 'Thiết bị' },
  { ma: 'THANG_MAY', nhan: 'Thang máy' },
  { ma: 'TIENG_ON', nhan: 'Tiếng ồn' },
  { ma: 'VE_SINH', nhan: 'Vệ sinh' },
  { ma: 'AN_NINH', nhan: 'An ninh' },
  { ma: 'KHAC', nhan: 'Khác' },
];

export function nhanLoai(ma: string) {
  return LOAI_PHAN_ANH.find(l => l.ma === ma)?.nhan ?? ma;
}
