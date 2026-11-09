import { useCallback, useEffect, useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { ApiError } from '../../api/client';
import { invoicesApi, type AutoGenerateRun } from '../../api/invoices';
import { Alert, Badge, Button, EmptyState, LoadingState, Panel, colors, confirm, space, text, toast } from '../../ui';
import { doiLoi, formatPeriod } from './billingShared';

const kyHienTai = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
};

const gio = (iso: string | null) => (iso ? new Date(iso).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }) : '—');

/**
 * Khối "Tạo hóa đơn tự động": các lần chạy gần nhất của job đầu tháng và nút chạy tay cho kỳ
 * hiện tại. Backend chống chạy hai lần theo kỳ (UNIQUE period) nên kỳ đã chạy trả 409.
 */
export function AutoRunPanel({ onRan }: { onRan: () => void }) {
  const [runs, setRuns] = useState<AutoGenerateRun[]>([]);
  const [loading, setLoading] = useState(true);
  const [loi, setLoi] = useState('');
  const [running, setRunning] = useState(false);

  const load = useCallback(async () => {
    setLoading(true); setLoi('');
    try { setRuns(await invoicesApi.autoRuns()); }
    catch (e) { setLoi(doiLoi(e)); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const ky = kyHienTai();

  const chayNgay = async () => {
    const ok = await confirm({
      title: `Tạo hóa đơn kỳ ${formatPeriod(ky)} ngay?`,
      message: 'Tạo hóa đơn phí cho mọi căn chưa có hóa đơn kỳ này. Căn đã có hóa đơn sẽ được bỏ qua.',
      confirmText: 'Chạy ngay',
    });
    if (!ok) return;
    setRunning(true);
    try {
      const r = await invoicesApi.runAutoNow();
      if (r.error) toast(`Chạy kỳ ${formatPeriod(r.period)} gặp lỗi: ${r.error}`, 'Lỗi');
      else toast(`Đã tạo ${r.createdCount ?? 0} hóa đơn kỳ ${formatPeriod(r.period)}, bỏ qua ${r.skippedCount ?? 0} căn.`);
      onRan();
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) toast(`Kỳ ${formatPeriod(ky)} đã tạo hóa đơn tự động rồi.`, 'Cảnh báo');
      else toast(doiLoi(e), 'Lỗi');
    } finally {
      setRunning(false);
      void load();
    }
  };

  const trangThai = (r: AutoGenerateRun) => {
    if (r.error) return <Badge tone="danger">Lỗi</Badge>;
    if (!r.finishedAt) return <Badge tone="warning">Đang chạy</Badge>;
    return <Badge tone="success">Xong</Badge>;
  };

  return (
    <Panel title="Tạo hóa đơn tự động" icon="calendar-outline"
      actions={
        <Pressable onPress={() => void load()} disabled={loading} hitSlop={8} accessibilityLabel="Tải lại lần chạy">
          <Ionicons name="refresh" size={20} color={loading ? colors.textMuted : colors.primary} />
        </Pressable>
      }>
      <Button title="Chạy ngay kỳ này" icon="play-outline" variant="secondary" loading={running} onPress={() => void chayNgay()} />
      {loi ? <Alert tone="danger" title="Không tải được lịch sử chạy">{loi}</Alert> : null}
      {loading && !runs.length ? <LoadingState />
        : !runs.length ? (!loi && <EmptyState icon="calendar-outline" title="Chưa có lần chạy nào"
            description="Hệ thống tự tạo hóa đơn vào đầu mỗi tháng; có thể bấm “Chạy ngay kỳ này”." />)
        : runs.map(r => (
          <View key={r.period} style={{ gap: 4, borderTopWidth: 1, borderColor: colors.border, paddingTop: space.sm }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.sm }}>
              <Text style={[text.strong, { flex: 1 }]}>Kỳ {formatPeriod(r.period)}</Text>
              <Badge tone="neutral">{r.trigger === 'MANUAL' ? 'Thủ công' : 'Tự động'}</Badge>
              {trangThai(r)}
            </View>
            <Text style={text.muted}>
              {gio(r.startedAt)} · Tạo {r.createdCount ?? '—'} · Bỏ qua {r.skippedCount ?? '—'}
            </Text>
            {r.error ? <Text style={{ fontSize: 12, color: colors.danger }}>{r.error}</Text> : null}
          </View>
        ))}
    </Panel>
  );
}
