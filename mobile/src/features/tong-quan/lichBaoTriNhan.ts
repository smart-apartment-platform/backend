/** Nhãn lịch bảo trì — chép từ web components/lichBaoTriNhan.ts. */
import type { LichBaoTri, LoaiLich } from '../../api/manager';

export const LOAI_LICH: { ma: LoaiLich; nhan: string }[] = [
  { ma: 'BAO_TRI', nhan: 'Bảo trì' },
  { ma: 'CAT_DIEN', nhan: 'Cắt điện' },
  { ma: 'CAT_NUOC', nhan: 'Cắt nước' },
  { ma: 'KHAC', nhan: 'Khác' },
];

export const nhanLoaiLich = (ma: string) => LOAI_LICH.find(l => l.ma === ma)?.nhan ?? ma;

export function phamViText(l: Pick<LichBaoTri, 'phamVi' | 'toa' | 'apartmentCode'>) {
  if (l.phamVi === 'TOA') return `Tòa ${l.toa}`;
  if (l.phamVi === 'CAN_HO') return `Căn hộ ${l.apartmentCode}`;
  return 'Toàn tòa nhà';
}

export const khoangGioText = (l: Pick<LichBaoTri, 'batDau' | 'ketThuc'>) =>
  `${new Date(l.batDau).toLocaleString('vi-VN')} – ${new Date(l.ketThuc).toLocaleString('vi-VN')}`;

export const dangDienRa = (l: Pick<LichBaoTri, 'batDau' | 'ketThuc'>, now = Date.now()) =>
  new Date(l.batDau).getTime() <= now && now <= new Date(l.ketThuc).getTime();
