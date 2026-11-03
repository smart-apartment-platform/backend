import { useState } from 'react';
import { Text } from 'react-native';
import { Panel, Screen, text } from '../../ui';
import { BaoCaoPanel } from '../../features/tuan-tra/BaoCaoPanel';
import { BanGiaoPanel } from '../../features/tuan-tra/BanGiaoPanel';

/** ADMIN/MANAGER xem báo cáo tuần tra mọi ca. */
export default function PatrolReportsPage() {
  // Kéo để tải lại → chạy lại truy vấn đang hiển thị của cả hai khối.
  const [lamMoi, setLamMoi] = useState(0);
  return (
    <Screen onRefresh={() => setLamMoi(n => n + 1)}>
      <Text style={text.muted}>Kết quả kiểm tra từng điểm theo ca, khu vực, bảo vệ và biên bản bàn giao ca.</Text>
      <BaoCaoPanel coLoc lamMoi={lamMoi} />
      <Panel title="Biên bản bàn giao ca" icon="swap-horizontal-outline">
        <BanGiaoPanel lamMoi={lamMoi} />
      </Panel>
    </Screen>
  );
}
