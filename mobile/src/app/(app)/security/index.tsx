import { useCallback, useEffect, useState } from 'react';
import { Text } from 'react-native';
import { router } from 'expo-router';
import { accessApi, type SecurityIncident } from '../../../api/access';
import { parcelsApi, type Parcel } from '../../../api/parcels';
import { Alert, Badge, Button, EmptyState, ListItem, LoadingState, Panel, Screen, text } from '../../../ui';
import { LuoiSo, TheSo, errorText, statusText, statusTone, timeText, useBaoVe } from '../../../features/bao-ve/shared';

/** Tab Tổng quan của nhóm Kiểm soát ra vào (port `TongQuanTab`). */
export default function TongQuanAnNinh() {
  const { refreshKey, lamMoi, banner } = useBaoVe('');
  const [dashboard, setDashboard] = useState({ totalEvents: 0, allowedEvents: 0, deniedEvents: 0, openIncidents: 0, activePeople: 0 });
  const [incidents, setIncidents] = useState<SecurityIncident[]>([]);
  const [requested, setRequested] = useState<Parcel[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    try {
      const [d, i, p] = await Promise.all([accessApi.dashboard(), accessApi.incidents(), parcelsApi.list({ status: ['REQUESTED'] }, 0, 20)]);
      setDashboard(d); setIncidents(i); setRequested(p.items); setError('');
    } catch (err) { setError(errorText(err)); }
    finally { setLoaded(true); }
  }, []);

  useEffect(() => { void load(); }, [load, refreshKey]);

  // Sự cố mới (OPEN) lên trước sự cố đang xử lý để bảo vệ thấy việc chưa ai nhận.
  const openIncidents = incidents.filter(i => i.status === 'OPEN' || i.status === 'INVESTIGATING')
    .sort((a, b) => (a.status === 'OPEN' ? 0 : 1) - (b.status === 'OPEN' ? 0 : 1));
  const dash = (v: number) => loaded ? v : '—';

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    {error ? <Alert tone="danger" title="Không tải được tổng quan" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>{error}</Alert> : null}
    <LuoiSo>
      <TheSo icon="pulse" label="Lượt kiểm tra gần đây" value={dash(dashboard.totalEvents)} />
      <TheSo icon="checkmark-circle" tone="success" label="Lượt được phép" value={dash(dashboard.allowedEvents)} />
      <TheSo icon="close-circle" tone={dashboard.deniedEvents > 0 ? 'danger' : 'primary'} label="Lượt bị từ chối" value={dash(dashboard.deniedEvents)} />
      <TheSo icon="swap-horizontal" tone="warning" label="Chênh lệch vào - ra" value={dash(dashboard.activePeople)} />
      <TheSo icon="warning" tone={dashboard.openIncidents > 0 ? 'danger' : 'success'} label="Sự cố cần xử lý" value={dash(dashboard.openIncidents)} onPress={() => router.push('/security/su-co')} />
    </LuoiSo>

    <Panel title="Sự cố đang mở" icon="warning-outline" actions={<Button title="Xem tất cả" variant="ghost" onPress={() => router.push('/security/su-co')} />}>
      {!loaded ? <LoadingState />
        : openIncidents.length ? openIncidents.slice(0, 5).map(i => <ListItem key={i.id}
          title={<Text style={[text.body, { fontWeight: i.status === 'OPEN' ? '700' : '500' }]}>{i.title}</Text>}
          subtitle={`${i.location} · ${timeText(i.createdAt)}`}
          right={<Badge tone={statusTone(i.status)}>{statusText(i.status)}</Badge>} />)
        : <EmptyState icon="checkmark-circle-outline" title="Không có sự cố đang mở" description="Sự cố mới ghi ở tab Sự cố sẽ hiện ở đây." />}
    </Panel>

    <Panel title="Cư dân đang chờ lấy hàng" icon="clipboard-outline" actions={<Button title="Mở Giao hàng" variant="ghost" onPress={() => router.push('/security/giao-hang')} />}>
      {!loaded ? <LoadingState />
        : requested.length ? requested.slice(0, 5).map(p => <ListItem key={p.id}
          title={p.residentName} subtitle={`Căn ${p.apartmentCode}`}
          right={<Badge tone="warning">{p.quantity} kiện</Badge>} />)
        : <EmptyState icon="cube-outline" title="Không có cư dân đang chờ" description="Khi cư dân bấm xác nhận xuống lấy hàng, tên sẽ hiện ở đây." />}
    </Panel>
  </Screen>;
}
