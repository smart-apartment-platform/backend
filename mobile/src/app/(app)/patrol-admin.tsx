import { useState } from 'react';
import { Text } from 'react-native';
import { useQuyen } from '../../auth/useQuyen';
import { Badge, Screen, Segmented, text } from '../../ui';
import { KhuVucTab } from '../../features/tuan-tra/KhuVucTab';
import { CaTrucTab } from '../../features/tuan-tra/CaTrucTab';
import { PhanCongTab } from '../../features/tuan-tra/PhanCongTab';

type Tab = 'khu-vuc' | 'ca' | 'phan-cong';

const TABS: { value: Tab; label: string }[] = [
  { value: 'khu-vuc', label: 'Khu vực & điểm' },
  { value: 'ca', label: 'Ca trực' },
  { value: 'phan-cong', label: 'Phân công' },
];

/** Có quyền PATROL_CONFIG (ADMIN, hoặc được ADMIN cấp thêm) thì cấu hình; còn lại chỉ xem (gateway chặn ghi). */
export default function PatrolAdminPage() {
  const chiXem = !useQuyen().co('PATROL_CONFIG');
  const [tab, setTab] = useState<Tab>('khu-vuc');
  // Kéo để tải lại → tab đang mở tải lại dữ liệu của nó.
  const [lamMoi, setLamMoi] = useState(0);

  return (
    <Screen onRefresh={() => setLamMoi(n => n + 1)}>
      <Text style={text.muted}>Khu vực, điểm kiểm tra, ca trực và lịch phân công bảo vệ theo tuần.</Text>
      {chiXem && <Badge tone="warning">Chỉ xem — cần quyền cấu hình ca trực & tuần tra</Badge>}
      <Segmented value={tab} options={TABS} onChange={setTab} />
      {tab === 'khu-vuc' && <KhuVucTab chiXem={chiXem} lamMoi={lamMoi} />}
      {tab === 'ca' && <CaTrucTab chiXem={chiXem} lamMoi={lamMoi} />}
      {tab === 'phan-cong' && <PhanCongTab chiXem={chiXem} lamMoi={lamMoi} />}
    </Screen>
  );
}
