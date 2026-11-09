import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { leasesApi, type Lease, type LeaseStatus } from '../../../api/leases';
import { apartmentsApi, type Apartment } from '../../../api/apartments';
import { residentsApi, type Resident } from '../../../api/residents';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen,
  colors, radius, space, text, toast, type Tone,
} from '../../../ui';
import { LeaseFormModal, LeaseTerminateModal } from '../../../features/can-ho-ql/LeaseFormModal';
import { doiLoi, ngayVN, vnd } from '../../../features/can-ho-ql/leaseShared';
import { StatCard, StatGrid } from '../../../features/can-ho-ql/StatCard';

const STATUS_CFG: Record<LeaseStatus, { label: string; tone: Tone }> = {
  ACTIVE: { label: 'Đang hiệu lực', tone: 'success' },
  ENDED: { label: 'Đã hết hạn', tone: 'neutral' },
  TERMINATED: { label: 'Đã chấm dứt', tone: 'danger' },
};

function ConLai({ l }: { l: Lease }) {
  if (l.status === 'TERMINATED') return <Text style={text.muted}>Chấm dứt {ngayVN(l.terminatedAt)}</Text>;
  if (l.status === 'ENDED' || l.daysLeft < 0) return <Text style={text.muted}>Đã hết hạn</Text>;
  return <Text style={l.expiringSoon ? s.warn : text.body}>Còn {l.daysLeft} ngày</Text>;
}

/** Hợp đồng thuê căn hộ: ban quản lý theo dõi thời hạn, tiền thuê, cọc; chấm dứt sớm có lý do. */
export default function LeaseManagementPage() {
  const [leases, setLeases] = useState<Lease[]>([]);
  const [apartments, setApartments] = useState<Apartment[]>([]);
  const [residents, setResidents] = useState<Resident[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<LeaseStatus | ''>('');
  const [expiringOnly, setExpiringOnly] = useState(false);
  const [modal, setModal] = useState<'create' | 'edit' | 'terminate' | null>(null);
  const [selected, setSelected] = useState<Lease | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      // Tải hết một lần: cả thẻ số liệu lẫn bộ lọc đều tính trên cùng danh sách.
      setLeases(await leasesApi.list());
    } catch (err) { setError(doiLoi(err)); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void load(); }, [load]);

  // Căn hộ và cư dân chỉ cần cho hộp thoại tạo/sửa — lỗi thì vẫn mở được với danh sách rỗng.
  useEffect(() => {
    apartmentsApi.list().then(setApartments).catch(() => {});
    residentsApi.list().then(setResidents).catch(() => {});
  }, []);

  const q = search.trim().toLowerCase();
  const filtered = leases.filter(l =>
    (!q || l.tenantName.toLowerCase().includes(q) || (l.tenantPhone ?? '').includes(q) || l.apartmentCode.toLowerCase().includes(q)) &&
    (!statusFilter || l.status === statusFilter) &&
    (!expiringOnly || l.expiringSoon));

  const activeCount = leases.filter(l => l.status === 'ACTIVE').length;
  const expiringCount = leases.filter(l => l.expiringSoon).length;
  const endedCount = leases.filter(l => l.status !== 'ACTIVE').length;

  const onSaved = (l: Lease, created: boolean) => {
    setLeases(prev => {
      const next = created ? [...prev, l] : prev.map(x => x.id === l.id ? l : x);
      return next.sort((a, b) => a.endDate.localeCompare(b.endDate));
    });
    toast(created ? `Đã tạo hợp đồng căn ${l.apartmentCode}.` : 'Đã cập nhật hợp đồng.');
  };

  const onTerminated = (l: Lease) => {
    setLeases(prev => prev.map(x => x.id === l.id ? l : x));
    toast(`Đã chấm dứt hợp đồng căn ${l.apartmentCode}.`);
  };

  const danhSach = () => {
    if (loading && !leases.length) return <LoadingState />;
    if (error && !leases.length) return null;
    if (!filtered.length) {
      return (
        <Panel>
          {leases.length
            ? <EmptyState icon="document-text-outline" title="Không có hợp đồng phù hợp" description="Thử đổi từ khóa hoặc bộ lọc." />
            : <EmptyState icon="document-text-outline" title="Chưa có hợp đồng thuê nào"
                description="Ghi nhận hợp đồng để theo dõi thời hạn, tiền thuê và tiền cọc của từng căn hộ."
                action={<Button title="Tạo hợp đồng" icon="add" onPress={() => setModal('create')} />} />}
        </Panel>
      );
    }
    return filtered.map(l => {
      const st = STATUS_CFG[l.status];
      return (
        <View key={l.id} style={[s.card, l.expiringSoon && s.cardExpiring]}>
          <View style={s.row}>
            <Text style={s.apt}>{l.apartmentCode}</Text>
            <View style={{ flex: 1 }} />
            <Badge tone={st.tone}>{st.label}</Badge>
          </View>
          <Text style={text.strong}>{l.tenantName}</Text>
          <Text style={text.muted}>{l.tenantPhone || 'Chưa có SĐT'}</Text>
          <View style={s.row}>
            <Text style={text.body}>{ngayVN(l.startDate)} – {ngayVN(l.endDate)}</Text>
            <View style={{ flex: 1 }} />
            <ConLai l={l} />
          </View>
          {l.expiringSoon && <Text style={s.warn}>Sắp hết hạn</Text>}
          <View style={s.row}>
            <Text style={text.muted}>Tiền thuê/tháng</Text>
            <View style={{ flex: 1 }} />
            <Text style={s.money}>{vnd(l.monthlyRent)}</Text>
          </View>
          <View style={s.row}>
            <Text style={text.muted}>Tiền cọc</Text>
            <View style={{ flex: 1 }} />
            <Text style={s.money}>{vnd(l.deposit)}</Text>
          </View>
          <View style={s.actions}>
            <Button title="Sửa" variant="secondary" icon="create-outline" onPress={() => { setSelected(l); setModal('edit'); }} style={{ flex: 1 }} />
            {l.status === 'ACTIVE' && (
              <Button title="Chấm dứt" variant="danger" icon="stop-circle-outline" onPress={() => { setSelected(l); setModal('terminate'); }} style={{ flex: 1 }} />
            )}
          </View>
        </View>
      );
    });
  };

  return (
    <Screen onRefresh={() => void load()} refreshing={loading && leases.length > 0}>
      {modal === 'create' && <LeaseFormModal apartments={apartments} residents={residents} onClose={() => setModal(null)} onSaved={onSaved} />}
      {modal === 'edit' && selected && <LeaseFormModal lease={selected} apartments={apartments} residents={residents} onClose={() => setModal(null)} onSaved={onSaved} />}
      {modal === 'terminate' && selected && <LeaseTerminateModal lease={selected} onClose={() => setModal(null)} onDone={onTerminated} />}

      <Text style={text.muted}>Theo dõi thời hạn, tiền thuê và tiền cọc của các căn hộ cho thuê.</Text>
      <Button title="Tạo hợp đồng" icon="add" onPress={() => setModal('create')} />

      {error ? (
        <Alert tone="danger" title="Không tải được danh sách hợp đồng"
          action={<View style={s.actions}>
            <Button title="Thử lại" variant="secondary" onPress={() => void load()} style={{ flex: 1 }} />
            <Button title="Đóng" variant="ghost" onPress={() => setError('')} />
          </View>}>
          {error}
        </Alert>
      ) : null}

      <StatGrid>
        <StatCard tone="success" icon="document-text-outline" label="Đang hiệu lực" value={activeCount} />
        <StatCard tone="warning" icon="calendar-outline" label="Sắp hết hạn (30 ngày)" value={expiringCount} />
        <StatCard icon="close-circle-outline" label="Đã kết thúc" value={endedCount} hint="Hết hạn hoặc chấm dứt" />
      </StatGrid>

      <Field label="Tìm kiếm" value={search} onChangeText={setSearch} placeholder="Tìm tên, SĐT, căn hộ…" />
      <ChonMot label="Trạng thái" value={statusFilter} onChange={setStatusFilter}
        options={[{ value: '', label: 'Tất cả trạng thái' }, { value: 'ACTIVE', label: 'Đang hiệu lực' }, { value: 'ENDED', label: 'Đã hết hạn' }, { value: 'TERMINATED', label: 'Đã chấm dứt' }]} />
      <Button title="Sắp hết hạn (30 ngày)" icon="calendar-outline" variant={expiringOnly ? 'primary' : 'secondary'}
        onPress={() => setExpiringOnly(v => !v)} />
      <Text style={text.muted}>Hiển thị {filtered.length} hợp đồng</Text>
      {danhSach()}
    </Screen>
  );
}

const s = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 4 },
  cardExpiring: { borderColor: colors.warning, backgroundColor: colors.warningLight },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  apt: { fontSize: 17, fontWeight: '700', color: colors.text },
  money: { fontSize: 14, fontWeight: '600', color: colors.text, fontVariant: ['tabular-nums'] },
  warn: { fontSize: 13, color: colors.warning, fontWeight: '600' },
  actions: { flexDirection: 'row', gap: space.sm, marginTop: space.xs },
});
