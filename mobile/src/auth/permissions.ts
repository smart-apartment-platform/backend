import { DANH_MUC_QUYEN } from './quyen';

/**
 * Vai trò nào thấy màn hình nào. `roles` truyền vào canSee/landingPath là `quyenCua(user)`:
 * vai trò gốc + token PERM_<MÃ> của quyền bổ sung.
 *
 * Bảng này là luật hiển thị/chặn route ở frontend; gateway vẫn là lớp phân quyền bắt buộc.
 * Ẩn menu chỉ để giao diện gọn; chặn thật vẫn nằm ở gateway — người dùng gõ thẳng URL
 * thì trang mở ra nhưng mọi lời gọi API sẽ nhận 403.
 */
export const ROUTE_ROLES: Record<string, string[]> = {
  '/admin': ['ADMIN'],
  '/dashboard': ['ADMIN', 'MANAGER'],
  '/tong-quan': ['RESIDENT'],
  '/accounts': ['ADMIN'],
  '/audit': ['ADMIN'],
  '/agent-knowledge': ['ADMIN'],
  '/agent-history': ['ADMIN'],
  '/agent-dashboard': ['ADMIN'],
  '/residents': ['ADMIN', 'MANAGER'],
  '/apartments': ['ADMIN', 'MANAGER'],
  '/households': ['ADMIN', 'MANAGER'],
  '/vehicles': ['MANAGER'],
  '/billing': ['ADMIN', 'MANAGER'],
  // Trang MoMo trả về: LoginPage cũng dùng canSee, nên phải vào được với mọi vai trò đã đăng nhập.
  '/billing/return': [],
  '/phi-cua-toi': ['RESIDENT'],
  // '/resident' chỉ còn chuyển hướng về /tong-quan; giữ khóa để URL cũ vẫn qua RequireRole đúng vai.
  '/resident': ['RESIDENT'],
  '/resident/apartment': ['RESIDENT'],
  '/resident/ho-gia-dinh': ['RESIDENT'],
  '/resident/phuong-tien': ['RESIDENT'],
  '/resident/visitors': ['RESIDENT'],
  '/resident/parcels': ['RESIDENT'],
  '/resident/requests': ['RESIDENT'],
  '/resident/notifications': ['RESIDENT'],
  '/resident/facilities': ['RESIDENT'],
  '/resident/assistant': ['RESIDENT'],
  // Camera là nghiệp vụ của bảo vệ; quản lý phương tiện thuộc ban quản lý.
  '/cameras': ['SECURITY'],
  '/security': ['SECURITY'],
  // Ban quản lý XEM (không thao tác) cảnh báo AI, sự cố và lịch sử ra vào — gateway mở GET
  // các API này cho MANAGER; nút ghi ẩn qua chế độ chiXem (useTrongCa).
  '/security/canh-bao': ['SECURITY', 'MANAGER'],
  '/security/su-co': ['SECURITY', 'MANAGER'],
  '/security/lich-su': ['SECURITY', 'MANAGER'],
  '/leases': ['ADMIN', 'MANAGER'],
  // /operations là tổng quan; các khu tách ra /operations/<muc> cùng quyền.
  '/operations': ['MANAGER'],
  '/operations/yeu-cau': ['MANAGER'],
  '/operations/khach': ['MANAGER'],
  '/operations/dat-cho': ['MANAGER'],
  '/operations/lich-bao-tri': ['MANAGER'],
  '/operations/thong-bao': ['MANAGER'],
  '/operations/doi-thong-tin': ['MANAGER'],
  // Chỉ xem; bảo vệ làm việc với đơn ở tab /security/giao-hang.
  '/parcels': ['ADMIN', 'MANAGER'],
  // Lịch sử ca khẩn cấp: bảo vệ và ban quản lý cùng xem (gateway cho GET). Tiếp nhận/đóng ca nằm ở banner.
  '/emergencies': ['ADMIN', 'MANAGER', 'SECURITY'],
  // Admin cấu hình tuần tra; ban quản lý xem lịch trực (gateway chỉ cho MANAGER GET).
  '/patrol-admin': ['ADMIN', 'MANAGER'],
  '/patrol-reports': ['ADMIN', 'MANAGER'],
  // Đích của link ảnh trong file Excel báo cáo tuần tra.
  '/xem-anh': ['ADMIN', 'MANAGER', 'SECURITY'],
  '/facilities': ['ADMIN', 'MANAGER'],
  // Chỉ SECURITY (và ADMIN qua vaiTroHieuLuc): gateway đặt /api/v1/access/** là
  // hasRole("SECURITY"), cư dân và MANAGER đều bị 403. Cho họ thấy menu chỉ tổ dẫn vào màn hình chết.
  '/quet-mat': ['SECURITY'],
  '/profile': [], // rỗng = mọi vai trò đã đăng nhập
};

/**
 * Khớp theo TIỀN TỐ ĐOẠN: '/security/khach' kế thừa quyền của '/security'. Chọn khóa khớp
 * dài nhất để '/resident/visitors' theo khóa riêng của nó. So `k + '/'` chứ không so chuỗi
 * thô: '/residents' KHÔNG được khớp khóa '/resident'.
 *
 * Trước đây so khớp chính xác, nên mọi route con chưa khai báo rơi vào nhánh
 * "không có khóa = ai cũng xem được".
 */
/**
 * ADMIN toàn quyền: coi như có thêm MANAGER và SECURITY — khớp với `VaiTro.moRong` ở gateway,
 * nơi token ADMIN cũng được mở rộng y hệt cho luật phân quyền và header X-Roles.
 * KHÔNG thêm RESIDENT: trang cư dân là dữ liệu "căn hộ của tôi", tài khoản ADMIN không có căn hộ.
 * Dùng cho quyết định quyền (canSee, huy hiệu, khẩn cấp); nhãn vai trò hiển thị vẫn lấy roles gốc.
 */
// Quyền bổ sung mở thêm route: ghép token PERM_<MÃ> vào danh sách vai trò của route (xem quyen.ts).
// Route chưa có khóa riêng (vd /security/cua thừa hưởng /security) thì tạo khóa, chép vai trò của route cha.
for (const q of DANH_MUC_QUYEN) {
  for (const r of q.routes) {
    if (!ROUTE_ROLES[r]) {
      const cha = Object.keys(ROUTE_ROLES).filter(k => r.startsWith(k + '/')).sort((a, b) => b.length - a.length)[0];
      ROUTE_ROLES[r] = cha ? [...ROUTE_ROLES[cha]] : [];
    }
    if (!ROUTE_ROLES[r].includes(`PERM_${q.ma}`)) ROUTE_ROLES[r].push(`PERM_${q.ma}`);
  }
}

export function vaiTroHieuLuc(roles: string[]): string[] {
  return roles.includes('ADMIN') ? [...new Set([...roles, 'MANAGER', 'SECURITY'])] : roles;
}

export function canSee(path: string, roles: string[]): boolean {
  const key = Object.keys(ROUTE_ROLES)
    .filter(k => path === k || path.startsWith(k + '/'))
    .sort((a, b) => b.length - a.length)[0];
  const allowed = key ? ROUTE_ROLES[key] : undefined;
  if (!allowed || allowed.length === 0) return true;
  const hieuLuc = vaiTroHieuLuc(roles);
  return allowed.some(r => hieuLuc.includes(r));
}

/**
 * Trang đầu tiên vai trò này vào được — dùng khi điều hướng sau đăng nhập.
 *
 * `/tong-quan` và `/phi-cua-toi` đứng TRƯỚC `/billing`: ADMIN/MANAGER đã dừng lại ở
 * `/dashboard` từ đầu danh sách, nên chỉ RESIDENT thật sự chạm tới hai mục này — và
 * RESIDENT vào thẳng bảng tổng quan thay vì rơi giữa màn hóa đơn.
 */
export function landingPath(roles: string[]): string {
  const order = ['/admin', '/dashboard', '/accounts', '/operations', '/security', '/tong-quan', '/phi-cua-toi', '/residents', '/billing', '/cameras'];
  return order.find(p => canSee(p, roles)) ?? '/profile';
}
