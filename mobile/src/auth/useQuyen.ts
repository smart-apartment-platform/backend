import { useAuth } from './useAuth';
import { coQuyen, type MaQuyen } from './quyen';

/** `const { co } = useQuyen(); if (co('INCIDENT_HANDLE')) …` — hiện/ẩn thao tác theo quyền chi tiết. */
export function useQuyen() {
  const { user } = useAuth();
  return { co: (ma: MaQuyen) => coQuyen(user, ma) };
}
