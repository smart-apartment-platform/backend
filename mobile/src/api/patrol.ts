import { apiFetch, ApiError, BASE } from './client';
import { luuFile } from './luuFile';
import { tokens } from './tokens';

const P = '/access/security/patrol/admin';

/** Nguyên văn `PatrolDto.KhuVucResponse` của access-service. */
export interface KhuVuc {
  id: string;
  ten: string;
  moTa: string | null;
  dangDung: boolean;
  /** Số điểm kiểm tra ĐANG DÙNG của khu vực. */
  soDiem: number;
}

export interface DiemKiemTra {
  id: string;
  khuVucId: string;
  ten: string;
  huongDan: string | null;
  thuTu: number;
  dangDung: boolean;
}

export interface CaTruc {
  id: string;
  ten: string;
  /** `HH:mm:ss` */
  gioBatDau: string;
  gioKetThuc: string;
  /** Kết thúc trước giờ bắt đầu — kéo sang ngày hôm sau. */
  quaDem: boolean;
  dangDung: boolean;
}

export interface PhanCong {
  id: string;
  /** `YYYY-MM-DD` — ngày BẮT ĐẦU ca. */
  ngay: string;
  caTrucId: string;
  caTrucTen: string;
  khuVucId: string;
  khuVucTen: string;
  baoVeId: string;
  baoVeTen: string;
}

export interface KhuVucInput { ten: string; moTa: string | null; dangDung?: boolean }
export interface DiemInput { ten: string; huongDan: string | null; thuTu: number; dangDung?: boolean }
export interface CaTrucInput { ten: string; gioBatDau: string; gioKetThuc: string; dangDung?: boolean }
export interface PhanCongInput { ngay: string; caTrucId: string; khuVucId: string; baoVeId: string; baoVeTen: string }

export const patrolAdminApi = {
  zones: () => apiFetch<KhuVuc[]>(`${P}/zones`),
  createZone: (i: KhuVucInput) => apiFetch<KhuVuc>(`${P}/zones`, { method: 'POST', body: i }),
  updateZone: (id: string, i: KhuVucInput) => apiFetch<KhuVuc>(`${P}/zones/${id}`, { method: 'PUT', body: i }),
  disableZone: (id: string) => apiFetch<void>(`${P}/zones/${id}`, { method: 'DELETE' }),

  checkpoints: (zoneId: string) => apiFetch<DiemKiemTra[]>(`${P}/zones/${zoneId}/checkpoints`),
  createCheckpoint: (zoneId: string, i: DiemInput) =>
    apiFetch<DiemKiemTra>(`${P}/zones/${zoneId}/checkpoints`, { method: 'POST', body: i }),
  updateCheckpoint: (id: string, i: DiemInput) =>
    apiFetch<DiemKiemTra>(`${P}/checkpoints/${id}`, { method: 'PUT', body: i }),
  disableCheckpoint: (id: string) => apiFetch<void>(`${P}/checkpoints/${id}`, { method: 'DELETE' }),

  shifts: () => apiFetch<CaTruc[]>(`${P}/shifts`),
  createShift: (i: CaTrucInput) => apiFetch<CaTruc>(`${P}/shifts`, { method: 'POST', body: i }),
  updateShift: (id: string, i: CaTrucInput) => apiFetch<CaTruc>(`${P}/shifts/${id}`, { method: 'PUT', body: i }),
  disableShift: (id: string) => apiFetch<void>(`${P}/shifts/${id}`, { method: 'DELETE' }),

  assignments: (from: string, to: string) =>
    apiFetch<PhanCong[]>(`${P}/assignments?from=${from}&to=${to}`),
  assign: (i: PhanCongInput) => apiFetch<PhanCong>(`${P}/assignments`, { method: 'POST', body: i }),
  unassign: (id: string) => apiFetch<void>(`${P}/assignments/${id}`, { method: 'DELETE' }),
};

export type TrangThaiDiem = 'OK' | 'VAN_DE';

/** Nguyên văn `TuanTraDto.DiemChecklist`. `trangThai` null = chưa kiểm tra trong ca này. */
export interface DiemChecklist {
  diemId: string;
  ten: string;
  huongDan: string | null;
  thuTu: number;
  dangDung: boolean;
  trangThai: TrangThaiDiem | null;
  ghiChu: string | null;
  anhUrl: string | null;
  kiemTraLuc: string | null;
}

/** `phanCong` null = không có ca đang trực hay sắp tới trong 7 ngày. */
export interface CaHienTai {
  phanCong: PhanCong | null;
  dangTrongCa: boolean;
  batDau: string | null;
  ketThuc: string | null;
  tongDiem: number;
  daKiemTra: number;
  diem: DiemChecklist[];
  daBanGiao: boolean;
}

export interface DanhDauInput { trangThai: TrangThaiDiem; ghiChu: string | null; anhUrl: string | null }

export interface DongBaoCao {
  phanCongId: string;
  ngay: string;
  caTruc: string;
  khuVuc: string;
  baoVe: string;
  diem: string;
  trangThai: TrangThaiDiem | 'CHUA_KIEM_TRA';
  ghiChu: string | null;
  anhUrl: string | null;
  kiemTraLuc: string | null;
}

export interface TongHop {
  phanCongId: string;
  ngay: string;
  caTruc: string;
  khuVuc: string;
  baoVe: string;
  tongDiem: number;
  daKiemTra: number;
  ok: number;
  vanDe: number;
  chuaKiemTra: number;
}

export interface BaoCao { from: string; to: string; tongHop: TongHop[]; chiTiet: DongBaoCao[] }

export interface BaoCaoQuery { from: string; to: string; caTrucId?: string; khuVucId?: string }

/** Q5: `chiXem` ở giao diện = batBuoc && !dangTrongCa. */
export interface TrongCa { dangTrongCa: boolean; batBuoc: boolean }

const ME = '/access/security/patrol/me';
const R = '/access/security/patrol/reports';

function chuoiTruyVan(q: BaoCaoQuery): string {
  const p = new URLSearchParams({ from: q.from, to: q.to });
  if (q.caTrucId) p.set('caTrucId', q.caTrucId);
  if (q.khuVucId) p.set('khuVucId', q.khuVucId);
  return p.toString();
}

export const patrolGuardApi = {
  current: () => apiFetch<CaHienTai>(`${ME}/current`),
  trongCa: () => apiFetch<TrongCa>(`${ME}/trong-ca`),
  myAssignments: (from: string, to: string) => apiFetch<PhanCong[]>(`${ME}/assignments?from=${from}&to=${to}`),
  mark: (phanCongId: string, diemId: string, i: DanhDauInput) =>
    apiFetch<DiemChecklist>(`${ME}/assignments/${phanCongId}/checkpoints/${diemId}`, { method: 'PUT', body: i }),
};

export const patrolReportApi = {
  report: (q: BaoCaoQuery) => apiFetch<BaoCao>(`${R}?${chuoiTruyVan(q)}`),
};

/** Tải file Excel kèm token rồi lưu/chia sẻ (link thẳng không mang được Authorization). */
export async function taiBaoCaoExcel(q: BaoCaoQuery): Promise<void> {
  const headers: Record<string, string> = {};
  const token = tokens.access();
  if (token) headers.Authorization = `Bearer ${token}`;
  const res = await fetch(`${BASE}${R}/export.xlsx?${chuoiTruyVan(q)}`, { headers });
  if (!res.ok) {
    const data = await res.json().catch(() => ({}));
    throw new ApiError(res.status, data.detail || 'Không xuất được báo cáo');
  }
  await luuFile(await res.blob(), `bao-cao-tuan-tra_${q.from}_${q.to}.xlsx`);
}

export interface VanDeBanGiao { diem: string; ghiChu: string | null; anhUrl: string | null }
export interface SuCoBanGiao { id: string; tieuDe: string; mucDo: string; viTri: string; trangThai: string }
export interface NoiDungBanGiao { tongDiem: number; daKiemTra: number; vanDe: VanDeBanGiao[]; suCoMo: SuCoBanGiao[] }

/** Nguyên văn `BanGiaoDto.BanGiaoView`. `nhanCaTruc` null = không có ca sau; `nguoiNhan` null = chưa nhận. */
export interface BanGiao {
  id: string;
  phanCongGiaoId: string;
  ngay: string;
  caTruc: string;
  khuVuc: string;
  nguoiGiao: string;
  ghiChu: string | null;
  giaoLuc: string;
  nhanNgay: string | null;
  nhanCaTruc: string | null;
  nguoiNhan: string | null;
  nhanLuc: string | null;
  noiDung: NoiDungBanGiao;
  /** true chi trong choNhan khi ca nhan cua toi dang trong ca. */
  coTheNhan: boolean;
}

export interface BanGiaoCuaToi { daGiao: BanGiao[]; choNhan: BanGiao[] }

export const patrolHandoverApi = {
  mine: () => apiFetch<BanGiaoCuaToi>(`${ME}/handovers`),
  handover: (phanCongId: string, ghiChu: string | null) =>
    apiFetch<BanGiao>(`${ME}/assignments/${phanCongId}/handover`, { method: 'POST', body: { ghiChu } }),
  receive: (id: string) => apiFetch<BanGiao>(`${ME}/handovers/${id}/receive`, { method: 'POST' }),
  report: (from: string, to: string) => apiFetch<BanGiao[]>(`${R}/handovers?from=${from}&to=${to}`),
};
