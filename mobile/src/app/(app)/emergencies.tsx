import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { emergencyApi, type EmergencyPage, type EmergencyStatus } from '../../api/emergency';
import { ApiError } from '../../api/client';
import { Alert, Button, ChonMot, EmptyState, InfoRow, LoadingState, Panel, Screen, colors, space, text, usePoll } from '../../ui';
import { durationText, locationText, statusLabel, typeLabel } from '../../features/bao-ve/emergencyText';

const FILTERS: Array<{ value: EmergencyStatus | ''; label: string }> = [
  { value: '', label: 'Tất cả' }, { value: 'NEW', label: 'Chờ tiếp nhận' }, { value: 'ACKNOWLEDGED', label: 'Đang xử lý' },
  { value: 'RESOLVED', label: 'Đã xử lý' }, { value: 'CANCELLED', label: 'Đã hủy' },
];

/**
 * Lịch sử ca khẩn cấp cho bảo vệ và quản lý (port `EmergencyPage` + `EmergencyBoard`). Chỉ đọc:
 * thao tác tiếp nhận/đóng ca nằm ở banner toàn cục để bảo vệ không phải tìm trong danh sách lúc gấp.
 */
export default function EmergencyScreen() {
  const [status, setStatus] = useState<EmergencyStatus | ''>('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<EmergencyPage | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  const load = useCallback(async () => {
    try { setData(await emergencyApi.history(status, page)); setError(null); }
    catch (err) { setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.'); }
  }, [status, page]);

  useEffect(() => { void load(); }, [load]);
  usePoll(10_000, () => void load());

  return <Screen onRefresh={async () => { setRefreshing(true); await load(); setRefreshing(false); }} refreshing={refreshing}>
    <Text style={text.muted}>Các ca cư dân báo khẩn cấp, thời gian bảo vệ phản hồi và xử lý.</Text>
    <Panel title="Ca khẩn cấp" icon="medkit-outline">
      <ChonMot label="Lọc trạng thái" value={status} onChange={v => { setStatus(v); setPage(0); }} options={FILTERS} />
      {error ? <Alert tone="danger" title="Không tải được lịch sử khẩn cấp" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>{error}</Alert> : null}
      {!data ? (!error ? <LoadingState /> : null)
        : data.items.length === 0 ? <EmptyState icon="shield-checkmark-outline" title="Chưa có ca khẩn cấp nào" description={status ? 'Thử chọn “Tất cả” ở bộ lọc trạng thái.' : 'Khi cư dân bấm SOS, ca sẽ hiện ở đây kèm thời gian phản hồi.'} />
        : data.items.map(e => <View key={e.id} style={s.dong}>
          <Text style={[text.strong, (e.type === 'FIRE' || e.type === 'GAS_LEAK') && { color: colors.danger }]}>{typeLabel(e.type)} — {locationText(e)}</Text>
          <InfoRow label="Lúc báo" value={new Date(e.createdAt).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' })} />
          <InfoRow label="Người báo" value={`${e.reporterName}${e.reporterPhone ? ` · ${e.reporterPhone}` : ''}`} />
          <InfoRow label="Trạng thái" value={statusLabel(e.status)} />
          <InfoRow label="Phản hồi" value={durationText(e.responseSeconds)} />
          <InfoRow label="Xử lý" value={durationText(e.handleSeconds)} />
          <InfoRow label="Ghi chú" value={[e.note, e.resolutionNote].filter(Boolean).join(' — ') || '—'} />
        </View>)}
      {data && data.pages > 1 && <View style={s.trang}>
        <Button variant="secondary" title="Trước" disabled={page === 0} onPress={() => setPage(p => p - 1)} />
        <Text style={text.body}>Trang {page + 1}/{data.pages}</Text>
        <Button variant="secondary" title="Sau" disabled={page + 1 >= data.pages} onPress={() => setPage(p => p + 1)} />
      </View>}
    </Panel>
  </Screen>;
}

const s = StyleSheet.create({
  dong: { borderTopWidth: 1, borderTopColor: colors.border, paddingTop: space.sm },
  trang: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: space.sm },
});
