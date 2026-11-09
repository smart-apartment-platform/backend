import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { parcelsApi, type Parcel } from '../../api/parcels';
import { ApiError } from '../../api/client';
import { Alert, Badge, Button, EmptyState, LoadingState, Panel, Screen, Segmented, colors, space, text, toast } from '../../ui';
import { usePoll } from '../../ui';

function timeText(value: string) { return new Date(value).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }); }

/**
 * Mục "Đơn hàng" của cư dân (spec 2026-10-04 mục 6.2) — port `ResidentParcelSection` của web.
 * Backend chỉ trả đơn có người nhận là chính tài khoản này; đơn CANCELLED (bảo vệ nhập nhầm)
 * không hiện. Poll 10 giây để thấy đơn mới và lúc bảo vệ bấm Đã giao.
 */
export default function HangGuiScreen() {
  const [tab, setTab] = useState<'pending' | 'done'>('pending');
  const [parcels, setParcels] = useState<Parcel[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [busyId, setBusyId] = useState('');
  const [loadError, setLoadError] = useState('');
  const [refreshing, setRefreshing] = useState(false);

  const load = useCallback(async () => {
    try {
      const page = await parcelsApi.list({ status: ['WAITING', 'REQUESTED', 'PICKED_UP'] }, 0, 100);
      setParcels(page.items);
      setLoadError('');
    } catch (err) { setLoadError(err instanceof Error ? err.message : 'Không tải được đơn hàng.'); }
    finally { setLoaded(true); }
  }, []);

  useEffect(() => { void load(); }, [load]);
  usePoll(10000, () => void load());

  async function refresh() { setRefreshing(true); await load(); setRefreshing(false); }

  async function requestPickup(p: Parcel) {
    setBusyId(p.id);
    try {
      await parcelsApi.requestPickup(p.id);
      toast('Đã báo bảo vệ chuẩn bị hàng cho bạn.');
    } catch (err) {
      toast(err instanceof ApiError && err.status === 409 ? 'Đơn này đã được xử lý.' : err instanceof Error ? err.message : 'Không gửi được yêu cầu.', 'Lỗi');
    } finally { setBusyId(''); await load(); }
  }

  const pending = parcels.filter(p => p.status === 'WAITING' || p.status === 'REQUESTED');
  const done = parcels.filter(p => p.status === 'PICKED_UP')
    .sort((a, b) => (b.closedAt ?? b.receivedAt).localeCompare(a.closedAt ?? a.receivedAt));
  const list = tab === 'pending' ? pending : done;
  const pendingKien = pending.reduce((s, p) => s + p.quantity, 0);

  return <Screen onRefresh={() => void refresh()} refreshing={refreshing}>
    <Panel title="Hàng gửi tại chốt bảo vệ" icon="cube-outline">
      <Segmented value={tab} onChange={setTab} options={[
        { value: 'pending', label: `Chưa nhận${pending.length ? ` (${pendingKien} kiện)` : ''}` },
        { value: 'done', label: 'Đã nhận' },
      ]} />
      {loadError ? <Alert tone="danger" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void load()} />}>{loadError}</Alert> : null}
      {!loaded ? <LoadingState label="Đang tải đơn hàng…" />
        : list.length === 0 ? (loadError ? null : <EmptyState icon="cube-outline" title={tab === 'pending' ? 'Không có hàng nào đang chờ bạn' : 'Chưa có đơn nào đã nhận'} description={tab === 'pending' ? 'Khi bảo vệ nhận hàng giúp bạn, đơn sẽ hiện ở đây.' : undefined} />)
        : list.map(p => <View key={p.id} style={s.row}>
            <Text style={text.strong}>{p.quantity} kiện hàng</Text>
            <Text style={text.muted}>
              {p.status === 'PICKED_UP' ? `Đã nhận lúc ${timeText(p.closedAt ?? p.receivedAt)}` : `Bảo vệ nhận lúc ${timeText(p.receivedAt)}`}{p.note ? ` · ${p.note}` : ''}
            </Text>
            {p.status === 'WAITING' && <Button title="Xác nhận lấy hàng" icon="checkmark-circle-outline" style={s.action} disabled={busyId === p.id} onPress={() => void requestPickup(p)} />}
            {p.status === 'REQUESTED' && <Badge tone="warning">Đang chờ bảo vệ giao</Badge>}
            {p.status === 'PICKED_UP' && <Badge tone="success">Đã nhận</Badge>}
          </View>)}
      <Text style={text.muted}>Bấm “Xác nhận lấy hàng” khi bạn chuẩn bị xuống quầy — bảo vệ sẽ thấy và chuẩn bị sẵn hàng cho bạn.</Text>
    </Panel>
  </Screen>;
}

const s = StyleSheet.create({
  row: { gap: space.xs, paddingVertical: space.sm, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  action: { marginTop: space.xs },
});
