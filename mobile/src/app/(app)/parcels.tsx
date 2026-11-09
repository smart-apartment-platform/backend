import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { parcelsApi, type Parcel, type ParcelStatus } from '../../api/parcels';
import type { Trang } from '../../api/trang';
import { ApiError } from '../../api/client';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, InfoRow, LoadingState, Panel, Screen, space, text, type Tone } from '../../ui';

const STATUS_TEXT: Record<ParcelStatus, { text: string; tone: Tone }> = {
  WAITING: { text: 'Đang giữ', tone: 'warning' },
  REQUESTED: { text: 'Cư dân chờ lấy', tone: 'primary' },
  PICKED_UP: { text: 'Đã giao', tone: 'success' },
  CANCELLED: { text: 'Đã hủy', tone: 'neutral' },
};
const PAGE_SIZE = 20;
type Loc = ParcelStatus | 'ALL';
const LOC: { value: Loc; label: string }[] = [
  { value: 'ALL', label: 'Tất cả trạng thái' },
  ...(Object.keys(STATUS_TEXT) as ParcelStatus[]).map(st => ({ value: st, label: STATUS_TEXT[st].text })),
];

function timeText(value: string | null) { return value ? new Date(value).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }) : '—'; }

/** Admin / quản lý xem đơn hàng bảo vệ nhận hộ — chỉ xem (spec 2026-10-04 mục 6.3). */
export default function ParcelsPage() {
  const [status, setStatus] = useState<Loc>('ALL');
  const [query, setQuery] = useState('');
  const [debounced, setDebounced] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Trang<Parcel> | null>(null);
  const [error, setError] = useState('');
  // Tăng để bấm "Thử lại" chạy lại effect tải dữ liệu với cùng bộ lọc.
  const [reload, setReload] = useState(0);

  useEffect(() => { const t = setTimeout(() => { setDebounced(query); setPage(0); }, 300); return () => clearTimeout(t); }, [query]);

  useEffect(() => {
    let alive = true;
    parcelsApi.list({ status: status !== 'ALL' ? [status] : undefined, query: debounced }, page, PAGE_SIZE)
      .then(d => { if (alive) { setData(d); setError(''); } })
      .catch(err => { if (alive) setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.'); });
    return () => { alive = false; };
  }, [status, debounced, page, reload]);

  const pages = Math.max(1, data?.pages ?? 1);
  const coLoc = !!(status !== 'ALL' || debounced);

  return <Screen onRefresh={() => setReload(n => n + 1)}>
    <Text style={text.muted}>Hàng shipper gửi bảo vệ nhận hộ. Bảo vệ ghi nhận và giao tại tab Giao hàng; cư dân xác nhận lấy trên app.</Text>
    {error ? (
      <Alert tone="danger" title="Không tải được danh sách đơn hàng"
        action={<Button variant="secondary" title="Thử lại" onPress={() => setReload(n => n + 1)} />}>
        {error}
      </Alert>
    ) : null}

    <Field label="Tìm đơn hàng" value={query} onChangeText={setQuery} placeholder="Tìm căn hộ hoặc tên người nhận" autoCapitalize="none" />
    <ChonMot label="Lọc trạng thái" value={status} options={LOC} onChange={v => { setStatus(v); setPage(0); }} />
    <Text style={[text.muted, { textAlign: 'right' }]}>{data?.total ?? 0} đơn</Text>

    {!data ? (!error && <Panel><LoadingState /></Panel>)
      : data.items.length ? data.items.map(p => <Panel key={p.id}>
        <View style={s.head}>
          <View style={{ flex: 1, gap: 2 }}>
            <Text style={text.strong}>{p.residentName}</Text>
            <Text style={text.muted}>Căn hộ {p.apartmentCode}</Text>
          </View>
          <Badge tone={STATUS_TEXT[p.status].tone}>{STATUS_TEXT[p.status].text}</Badge>
        </View>
        <View>
          <InfoRow label="Số kiện" value={p.quantity} />
          <InfoRow label="Ghi chú" value={p.note ?? '—'} />
          <InfoRow label="Bảo vệ nhận" value={timeText(p.receivedAt)} />
          <InfoRow label="Giao / hủy" value={timeText(p.closedAt)} />
        </View>
      </Panel>)
      : <Panel><EmptyState icon="cube-outline"
          title={coLoc ? 'Không có đơn phù hợp' : 'Chưa có đơn hàng nào'}
          description={coLoc ? 'Thử đổi từ khóa hoặc bộ lọc trạng thái.' : 'Khi bảo vệ ghi nhận hàng shipper gửi, đơn sẽ hiện ở đây.'} /></Panel>}

    {pages > 1 && <View style={s.pager}>
      <Button variant="secondary" icon="chevron-back" title="Trước" disabled={page === 0} onPress={() => setPage(p => p - 1)} />
      <Text style={text.body}>Trang {page + 1}/{pages}</Text>
      <Button variant="secondary" icon="chevron-forward" title="Sau" disabled={page + 1 >= pages} onPress={() => setPage(p => p + 1)} />
    </View>}
  </Screen>;
}

const s = StyleSheet.create({
  head: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  pager: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: space.sm },
});
