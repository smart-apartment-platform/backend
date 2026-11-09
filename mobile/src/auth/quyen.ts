import type { Me } from '../api/auth';

/**
 * Quyền chi tiết ADMIN cấp thêm cho nhân viên (spec phân quyền 2026-10-26).
 *
 * Vai trò vẫn là nền: mỗi quyền có sẵn cho `macDinh` (ADMIN luôn đủ vì gateway mở rộng ADMIN).
 * ADMIN chỉ cấp được quyền cho người có vai trò nằm trong `capCho`. Danh mục mã PHẢI khớp
 * enum Permission ở identity-service và PermissionCatalog ở gateway — gateway mới là nơi chặn thật.
 */
export type MaQuyen =
  | 'REQUEST_MANAGE' | 'NOTIFICATION_SEND' | 'PATROL_CONFIG'
  | 'DOOR_CONTROL' | 'CAMERA_MANAGE' | 'INCIDENT_HANDLE' | 'PARCEL_HANDLE';

export interface DinhNghiaQuyen {
  ma: MaQuyen;
  ten: string;
  moTa: string;
  /** Vai trò có sẵn quyền này, không cần cấp. */
  macDinh: string[];
  /** Vai trò được phép nhận quyền này như quyền bổ sung. */
  capCho: string[];
  /** Route giao diện quyền này mở thêm. */
  routes: string[];
}

export const DANH_MUC_QUYEN: DinhNghiaQuyen[] = [
  { ma: 'REQUEST_MANAGE', ten: 'Xử lý yêu cầu dịch vụ', moTa: 'Tiếp nhận, phân công, đổi trạng thái yêu cầu của cư dân.',
    macDinh: ['MANAGER'], capCho: ['SECURITY'], routes: ['/operations/yeu-cau'] },
  { ma: 'NOTIFICATION_SEND', ten: 'Gửi thông báo cư dân', moTa: 'Soạn và gửi thông báo chung, theo căn hộ hoặc cá nhân.',
    macDinh: ['MANAGER'], capCho: ['SECURITY'], routes: ['/operations/thong-bao'] },
  { ma: 'PATROL_CONFIG', ten: 'Cấu hình ca trực & tuần tra', moTa: 'Tạo/sửa ca trực, khu vực, điểm kiểm tra và phân công tuần tra.',
    macDinh: ['ADMIN'], capCho: ['MANAGER', 'SECURITY'], routes: ['/patrol-admin'] },
  { ma: 'DOOR_CONTROL', ten: 'Mở cửa từ xa', moTa: 'Mở cửa các cổng ra vào từ giao diện.',
    macDinh: ['SECURITY'], capCho: ['MANAGER'], routes: ['/security/cua'] },
  { ma: 'CAMERA_MANAGE', ten: 'Quản lý camera & cổng', moTa: 'Thêm/sửa/xóa camera và cấu hình cổng ra vào.',
    macDinh: ['SECURITY'], capCho: ['MANAGER'], routes: ['/cameras', '/security/cua'] },
  { ma: 'INCIDENT_HANDLE', ten: 'Xử lý cảnh báo & sự cố', moTa: 'Chốt cảnh báo AI, tạo và cập nhật sự cố an ninh.',
    macDinh: ['SECURITY'], capCho: ['MANAGER'], routes: ['/security/canh-bao', '/security/su-co'] },
  { ma: 'PARCEL_HANDLE', ten: 'Ghi nhận & giao đơn hàng', moTa: 'Nhận đơn hàng của shipper và giao cho cư dân.',
    macDinh: ['SECURITY'], capCho: ['MANAGER'], routes: ['/security/giao-hang'] },
];

/**
 * Vai trò + quyền bổ sung dưới dạng token `PERM_<MÃ>` — truyền thẳng vào `canSee`/`landingPath`
 * thay cho `user.roles`. Nhãn vai trò hiển thị vẫn đọc `user.roles` gốc.
 */
export function quyenCua(user: Pick<Me, 'roles' | 'permissions'> | null | undefined): string[] {
  if (!user) return [];
  return [...user.roles, ...(user.permissions ?? []).map(p => `PERM_${p}`)];
}

/** Có quyền `ma`: do vai trò mặc định (ADMIN luôn có) hoặc do ADMIN cấp thêm. */
export function coQuyen(user: Pick<Me, 'roles' | 'permissions'> | null | undefined, ma: MaQuyen): boolean {
  if (!user) return false;
  if (user.roles.includes('ADMIN')) return true;
  const dn = DANH_MUC_QUYEN.find(q => q.ma === ma);
  if (dn?.macDinh.some(r => user.roles.includes(r))) return true;
  return (user.permissions ?? []).includes(ma);
}
