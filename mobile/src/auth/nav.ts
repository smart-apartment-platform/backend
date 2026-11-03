import type { Href } from 'expo-router';
import type { IconName } from '../ui';
import { canSee } from './permissions';

/**
 * Menu mobile — bản sao NAV của web (components/Layout.tsx). `path` là route web để xét quyền
 * bằng `canSee` (cùng bảng ROUTE_ROLES với web); `href` là route mobile tương ứng. Màn nhân viên
 * dùng nguyên đường dẫn web; màn cư dân có tên route riêng (đặt từ đợt đầu).
 * `title` cũng là tiêu đề header của màn — (app)/_layout đọc bảng này.
 */
export interface NavItem { path: string; href: Href; title: string; icon: IconName; route: string }
export interface NavGroup { title: string; items: NavItem[] }

const i = (path: string, route: string, title: string, icon: IconName): NavItem =>
  ({ path, route, href: `/${route.replace(/\/?index$/, '')}` as Href, title, icon });

export const NAV: NavGroup[] = [
  { title: 'Tổng quan', items: [
    i('/admin', 'admin', 'Tổng quan hệ thống', 'pulse-outline'),
    i('/dashboard', 'dashboard', 'Bảng điều khiển', 'speedometer-outline'),
  ] },
  { title: 'Căn hộ', items: [
    i('/resident/apartment', 'can-ho', 'Căn hộ của tôi', 'business-outline'),
    i('/resident/ho-gia-dinh', 'ho-gia-dinh/index', 'Hộ gia đình', 'people-outline'),
    i('/resident/phuong-tien', 'phuong-tien', 'Phương tiện', 'car-outline'),
  ] },
  { title: 'Khách & đơn hàng', items: [
    i('/resident/visitors', 'khach', 'Khách thăm', 'qr-code-outline'),
    i('/resident/parcels', 'hang-gui', 'Hàng gửi', 'cube-outline'),
  ] },
  { title: 'Dịch vụ', items: [
    i('/resident/requests', 'phan-anh', 'Yêu cầu & phản ánh', 'construct-outline'),
    i('/resident/facilities', 'tien-ich', 'Tiện ích', 'calendar-outline'),
    i('/resident/notifications', 'thong-bao', 'Thông báo', 'notifications-outline'),
  ] },
  { title: 'Cư dân & căn hộ', items: [
    i('/residents', 'residents/index', 'Quản lý cư dân', 'home-outline'),
    i('/apartments', 'apartments/index', 'Quản lý căn hộ', 'business-outline'),
    i('/households', 'households/index', 'Hộ gia đình', 'people-outline'),
    i('/leases', 'leases/index', 'Hợp đồng thuê', 'document-text-outline'),
    i('/vehicles', 'vehicles/index', 'Phương tiện', 'car-outline'),
  ] },
  { title: 'Kiểm soát ra vào', items: [
    i('/security', 'security/index', 'Tổng quan an ninh', 'grid-outline'),
    i('/security/canh-bao', 'security/canh-bao', 'Cảnh báo', 'alert-circle-outline'),
    i('/security/cua', 'security/cua', 'Cổng ra vào', 'enter-outline'),
    i('/security/tuan-tra', 'security/tuan-tra', 'Tuần tra', 'walk-outline'),
    i('/security/khach', 'security/khach', 'Khách thăm', 'people-outline'),
    i('/security/giao-hang', 'security/giao-hang', 'Giao hàng', 'cube-outline'),
    i('/security/tra-cuu', 'security/tra-cuu', 'Tra cứu & xác minh', 'search-outline'),
    i('/security/su-co', 'security/su-co', 'Sự cố', 'warning-outline'),
    i('/security/lich-su', 'security/lich-su', 'Lịch sử ra/vào', 'time-outline'),
  ] },
  { title: 'Thiết bị', items: [
    i('/cameras', 'cameras/index', 'Camera an ninh', 'videocam-outline'),
    i('/quet-mat', 'quet-mat', 'Quét mặt tại cổng', 'scan-outline'),
    i('/xem-anh', 'xem-anh', 'Xem ảnh', 'images-outline'),
  ] },
  { title: 'Vận hành', items: [
    i('/operations', 'operations/index', 'Tổng quan vận hành', 'grid-outline'),
    i('/operations/yeu-cau', 'operations/yeu-cau', 'Yêu cầu', 'construct-outline'),
    i('/operations/khach', 'operations/khach', 'Duyệt khách', 'people-outline'),
    i('/operations/dat-cho', 'operations/dat-cho', 'Duyệt đặt chỗ', 'calendar-outline'),
    i('/operations/lich-bao-tri', 'operations/lich-bao-tri', 'Lịch bảo trì', 'hammer-outline'),
    i('/operations/thong-bao', 'operations/thong-bao', 'Gửi thông báo', 'megaphone-outline'),
    i('/operations/doi-thong-tin', 'operations/doi-thong-tin', 'Duyệt đổi thông tin', 'person-outline'),
    i('/parcels', 'parcels', 'Đơn hàng', 'cube-outline'),
    i('/facilities', 'facilities', 'Tiện ích', 'calendar-outline'),
    i('/emergencies', 'emergencies', 'Khẩn cấp', 'medkit-outline'),
  ] },
  { title: 'Thu phí', items: [
    i('/billing', 'billing/index', 'Thu phí', 'receipt-outline'),
  ] },
  { title: 'Tuần tra', items: [
    i('/patrol-admin', 'patrol-admin', 'Ca trực & tuần tra', 'clipboard-outline'),
    i('/patrol-reports', 'patrol-reports', 'Báo cáo tuần tra', 'bar-chart-outline'),
  ] },
  { title: 'Hệ thống', items: [
    i('/accounts', 'accounts/index', 'Quản lý tài khoản', 'people-circle-outline'),
    i('/audit', 'audit', 'Nhật ký thao tác', 'list-outline'),
    i('/agent-knowledge', 'agent-knowledge', 'Kho tri thức AI', 'book-outline'),
    i('/agent-history', 'agent-history', 'Lịch sử trợ lý AI', 'chatbubbles-outline'),
    i('/agent-dashboard', 'agent-dashboard', 'Thống kê trợ lý AI', 'stats-chart-outline'),
  ] },
];

export const NAV_ITEMS = NAV.flatMap(g => g.items);

/** Lọc menu theo quyền (roles = quyenCua(user)); nhóm rỗng thì bỏ. */
export function visibleNav(roles: string[]): NavGroup[] {
  return NAV
    .map(g => ({ ...g, items: g.items.filter(it => canSee(it.path, roles)) }))
    .filter(g => g.items.length > 0);
}

/** Màn đặt vào tab "Tổng quan" của nhân viên — thứ tự giống landingPath của web. */
export function staffLanding(roles: string[]): string | null {
  return ['/admin', '/dashboard', '/operations', '/security'].find(p => canSee(p, roles)) ?? null;
}
