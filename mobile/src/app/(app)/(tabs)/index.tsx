import type { ComponentType } from 'react';
import { useAuth } from '../../../auth/useAuth';
import { quyenCua } from '../../../auth/quyen';
import { staffLanding } from '../../../auth/nav';
import TongQuanCuDan from '../../../features/tong-quan/TongQuanCuDan';
import { EmptyState, Screen } from '../../../ui';
import AdminScreen from '../admin';
import DashboardScreen from '../dashboard';
import OperationsScreen from '../operations/index';
import SecurityScreen from '../security/index';

/** Màn tổng quan đầu tiên của từng vai trò — cùng thứ tự với landingPath của web. */
const MAN_DAU: Record<string, ComponentType> = {
  '/admin': AdminScreen,
  '/dashboard': DashboardScreen,
  '/operations': OperationsScreen,
  '/security': SecurityScreen,
};

export default function TongQuanScreen() {
  const { user } = useAuth();
  if (user?.roles.includes('RESIDENT')) return <TongQuanCuDan />;
  const dau = staffLanding(quyenCua(user));
  const Man = dau ? MAN_DAU[dau] : null;
  if (Man) return <Man />;
  return <Screen><EmptyState title="Chưa có màn tổng quan cho vai trò này" description="Mở tab Chức năng để vào các mục được phân quyền." /></Screen>;
}
