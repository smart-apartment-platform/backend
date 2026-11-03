import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { vehiclesApi, type LicensePlateColor, type Vehicle, type VehicleInput } from '../../../api/vehicles';
import { residentsApi, type Resident } from '../../../api/residents';
import { ApiError } from '../../../api/client';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, HopThoai, InfoRow, LoadingState, Panel, Screen, Segmented,
  colors, confirm, radius, space, text, toast, type IconName, type Tone,
} from '../../../ui';
import { RejectReasonModal } from '../../../features/can-ho-ql/RejectReasonModal';
import { ChonCoTim } from '../../../features/can-ho-ql/ChonCoTim';
import { StatCard, StatGrid } from '../../../features/can-ho-ql/StatCard';

/* ─── Config ─── */
const TYPE_CFG: Record<Vehicle['type'], { icon: IconName; label: string }> = {
  CAR: { icon: 'car-outline', label: 'Ô tô' },
  MOTORBIKE: { icon: 'bicycle-outline', label: 'Xe máy' },
  BICYCLE: { icon: 'bicycle-outline', label: 'Xe đạp' },
};

const STATUS_CFG: Record<Vehicle['status'], { label: string; tone: Tone }> = {
  APPROVED: { label: 'Đã duyệt', tone: 'success' },
  REJECTED: { label: 'Từ chối', tone: 'danger' },
  PENDING: { label: 'Chờ duyệt', tone: 'warning' },
};

/** Màu biển số là màu dữ liệu (biển trắng/vàng/xanh/đỏ theo quy định) nên giữ mã màu cứng. */
const PLATE_COLOR_CFG: Record<LicensePlateColor, { background: string; color: string }> = {
  WHITE: { background: '#ffffff', color: '#111827' },
  YELLOW: { background: '#fde047', color: '#111827' },
  BLUE: { background: '#2563eb', color: '#ffffff' },
  RED: { background: '#ef4444', color: '#ffffff' },
};

const PLATE_COLORS: { value: LicensePlateColor; label: string }[] = [
  { value: 'WHITE', label: 'Trắng · cá nhân' }, { value: 'YELLOW', label: 'Vàng · kinh doanh' },
  { value: 'BLUE', label: 'Xanh · cơ quan' }, { value: 'RED', label: 'Đỏ · đặc thù' },
];

function errorText(error: unknown) {
  return error instanceof ApiError ? error.detail : 'Không kết nối được máy chủ.';
}

function Plate({ veh }: { veh: Vehicle }) {
  if (!veh.licensePlate) return <Text style={[s.plate, s.plateNone]}>Không có biển số</Text>;
  const c = PLATE_COLOR_CFG[veh.licensePlateColor ?? 'WHITE'];
  return <Text style={[s.plate, { backgroundColor: c.background, color: c.color }]}>{veh.licensePlate}</Text>;
}

/* ─── Form Modal ─── */
function VehicleFormModal({ veh, residents, onClose, onSave }: { veh?: Vehicle; residents: Resident[]; onClose: () => void; onSave: (v: Vehicle) => void }) {
  const isEdit = !!veh;
  const eligibleResidents = residents.filter(resident => resident.userId && (resident.status === 'ACTIVE' || resident.userId === veh?.userId));
  const [form, setForm] = useState<VehicleInput>({
    userId: veh?.userId ?? eligibleResidents[0]?.userId ?? '',
    vehicleType: veh?.type ?? 'MOTORBIKE',
    brand: veh?.brand ?? '',
    color: veh?.color ?? '',
    licensePlate: veh?.licensePlate ?? '',
    licensePlateColor: veh?.licensePlateColor ?? (veh?.licensePlate ? 'WHITE' : null),
    status: veh?.status ?? 'PENDING',
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const owner = eligibleResidents.find(resident => resident.userId === form.userId);
  const plateRequired = form.vehicleType !== 'BICYCLE';
  const vehicleInfoChanged = isEdit && (form.userId !== veh!.userId
    || form.vehicleType !== veh!.type
    || form.brand.trim() !== veh!.brand.trim()
    || form.color.trim() !== veh!.color.trim()
    || (form.licensePlate ?? '').trim().toUpperCase() !== (veh!.licensePlate ?? '').trim().toUpperCase()
    || form.licensePlateColor !== veh!.licensePlateColor);
  const set = <K extends keyof VehicleInput,>(key: K, value: VehicleInput[K]) => setForm(current => ({ ...current, [key]: value }));

  const handleSubmit = async () => {
    if (!form.userId) { setError('Vui lòng chọn cư dân sở hữu phương tiện.'); return; }
    if (plateRequired && !(form.licensePlate ?? '').trim()) { setError('Ô tô và xe máy phải có biển số xe.'); return; }
    setSaving(true);
    setError('');
    try {
      const payload = { ...form, status: isEdit ? (vehicleInfoChanged ? 'PENDING' : veh!.status) : 'PENDING' } satisfies VehicleInput;
      const result = isEdit ? await vehiclesApi.update(veh!.id, payload) : await vehiclesApi.create(payload);
      onSave(result);
      onClose();
    } catch (err) { setError(errorText(err)); }
    finally { setSaving(false); }
  };

  const footer = <>
    <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
    <Button title={saving ? 'Đang lưu...' : isEdit ? (vehicleInfoChanged ? 'Lưu và chờ duyệt lại' : 'Lưu thay đổi') : 'Thêm vào danh sách chờ duyệt'}
      icon="save-outline" loading={saving} disabled={!eligibleResidents.length} onPress={() => void handleSubmit()} style={{ flex: 1 }} />
  </>;

  return (
    <HopThoai title={isEdit ? 'Chỉnh sửa phương tiện' : 'Thêm phương tiện cho cư dân'} onClose={onClose} footer={footer}>
      <Alert tone="info">
        {isEdit && vehicleInfoChanged ? 'Thông tin thay đổi sẽ quay về trạng thái Chờ duyệt để ban quản lý kiểm tra lại.' : 'Phương tiện mới luôn được lưu ở trạng thái Chờ duyệt. Ban quản lý sẽ là người quyết định duyệt hoặc từ chối.'}
      </Alert>
      <View style={{ gap: 6 }}>
        <Text style={s.label}>Loại xe *</Text>
        <Segmented value={form.vehicleType} onChange={vehicleType => setForm(current => ({ ...current, vehicleType, licensePlate: vehicleType === 'BICYCLE' ? null : current.licensePlate, licensePlateColor: vehicleType === 'BICYCLE' ? null : current.licensePlateColor ?? 'WHITE' }))}
          options={[{ value: 'CAR', label: 'Ô tô' }, { value: 'MOTORBIKE', label: 'Xe máy' }, { value: 'BICYCLE', label: 'Xe đạp' }]} />
      </View>
      {plateRequired ? <>
        <Field label="Biển số xe *" autoCapitalize="characters" placeholder={form.vehicleType === 'MOTORBIKE' ? '59A1-123.45' : '30A-123.45'}
          value={form.licensePlate ?? ''} onChangeText={v => set('licensePlate', v)} />
        <ChonMot label="Màu biển số *" value={form.licensePlateColor ?? 'WHITE'} options={PLATE_COLORS} onChange={v => set('licensePlateColor', v)} />
      </> : <Text style={text.muted}>Xe đạp không cần biển số hoặc màu biển số.</Text>}
      <Field label="Hãng xe" placeholder="Honda, Toyota…" value={form.brand} onChangeText={v => set('brand', v)} />
      <Field label="Màu sắc" placeholder="Đen, Trắng…" value={form.color} onChangeText={v => set('color', v)} />
      <ChonCoTim label="Cư dân sở hữu *" value={form.userId} onChange={v => set('userId', v)}
        options={eligibleResidents.map(resident => ({ value: resident.userId!, label: `${resident.name} · Căn hộ ${resident.apartment}` }))} />
      <Panel>
        <InfoRow label="Căn hộ" value={owner?.apartment ?? veh?.apartment ?? '—'} />
        <InfoRow label="Ngày đăng ký" value={veh?.registerDate ?? 'Tự động khi lưu'} />
        <InfoRow label="Trạng thái" value={<Badge tone={STATUS_CFG[form.status].tone}>{STATUS_CFG[form.status].label}</Badge>} />
      </Panel>
      {!eligibleResidents.length && <Alert tone="warning">Chưa có cư dân đang ở được liên kết tài khoản để gán phương tiện.</Alert>}
      {error ? <Alert tone="danger">{error}</Alert> : null}
    </HopThoai>
  );
}

/* ─── Main Page ─── */
export default function VehicleManagementPage() {
  const [vehicles, setVehicles] = useState<Vehicle[]>([]);
  const [residents, setResidents] = useState<Resident[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('PENDING');
  const [modal, setModal] = useState<'create' | 'edit' | 'reject' | null>(null);
  const [selected, setSelected] = useState<Vehicle | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [savingId, setSavingId] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [vehicleData, residentData] = await Promise.all([vehiclesApi.list(), residentsApi.list()]);
      setVehicles(vehicleData);
      setResidents(residentData);
    } catch (err) { setError(errorText(err)); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const handleRefresh = async () => { setRefreshing(true); try { await load(); } finally { setRefreshing(false); } };

  const filtered = vehicles.filter(v =>
    ((v.licensePlate ?? '').toLowerCase().includes(search.toLowerCase()) || v.ownerName.toLowerCase().includes(search.toLowerCase()) || v.apartment.toLowerCase().includes(search.toLowerCase())) &&
    (typeFilter ? v.type === typeFilter : true) &&
    (statusFilter ? v.status === statusFilter : true)
  );

  const handleSave = (v: Vehicle) => {
    setVehicles(prev => {
      const idx = prev.findIndex(x => x.id === v.id);
      return idx >= 0 ? prev.map(x => x.id === v.id ? v : x) : [v, ...prev];
    });
    const returnedToPending = modal === 'edit' && selected?.status === 'APPROVED' && v.status === 'PENDING';
    toast(modal === 'edit'
      ? (returnedToPending ? 'Đã cập nhật. Phương tiện đang chờ ban quản lý duyệt lại.' : 'Đã cập nhật phương tiện thành công.')
      : 'Đã thêm phương tiện vào danh sách chờ duyệt.');
  };

  /** Từ chối bắt buộc có lý do để cư dân biết cách bổ sung/sửa lại hồ sơ (nhập ở RejectReasonModal). */
  const updateVehicleStatus = async (veh: Vehicle, status: 'APPROVED' | 'REJECTED', reason?: string) => {
    if (status === 'REJECTED' && !reason) return;
    setSavingId(veh.id);
    try {
      const updated = await vehiclesApi.updateStatus(veh.id, status, reason);
      setVehicles(current => current.map(item => item.id === updated.id ? updated : item));
      toast(status === 'APPROVED' ? 'Đã duyệt phương tiện.' : 'Đã từ chối đăng ký phương tiện.');
    } catch (err) { toast(errorText(err), 'Lỗi'); }
    finally { setSavingId(''); }
  };

  const handleDelete = async (veh: Vehicle) => {
    const ok = await confirm({
      title: `Xóa phương tiện "${veh.licensePlate ?? 'xe đạp không có biển số'}"?`,
      message: 'Hành động này không thể hoàn tác.',
      confirmText: 'Xác nhận xóa', danger: true,
    });
    if (!ok) return;
    setSavingId(veh.id);
    try {
      await vehiclesApi.remove(veh.id);
      setVehicles(prev => prev.filter(v => v.id !== veh.id));
      if (selected?.id === veh.id) setSelected(null);
      toast('Đã xóa phương tiện thành công.');
    } catch (err) { toast(errorText(err), 'Lỗi'); }
    finally { setSavingId(''); }
  };

  const carsCount = vehicles.filter(v => v.type === 'CAR').length;
  const motoCount = vehicles.filter(v => v.type === 'MOTORBIKE').length;

  const danhSach = () => {
    if (loading && !vehicles.length) return <LoadingState />;
    if (error && !vehicles.length) return null;
    if (!filtered.length) {
      return (
        <Panel>
          {vehicles.length
            ? <EmptyState icon="car-outline" title="Không tìm thấy phương tiện nào phù hợp"
                description={statusFilter === 'PENDING' ? 'Không còn đăng ký nào chờ duyệt. Chọn "Tất cả trạng thái" để xem toàn bộ.' : 'Thử đổi từ khóa hoặc bộ lọc.'} />
            : <EmptyState icon="car-outline" title="Chưa có phương tiện nào"
                description="Cư dân đăng ký tại Cổng cư dân, hoặc ban quản lý thêm hộ."
                action={<Button title="Thêm phương tiện" icon="add" onPress={() => setModal('create')} />} />}
        </Panel>
      );
    }
    return filtered.map(veh => {
      const typeCfg = TYPE_CFG[veh.type];
      const st = STATUS_CFG[veh.status];
      const saving = savingId === veh.id;
      return (
        <View key={veh.id} style={s.card}>
          <View style={s.row}>
            <Plate veh={veh} />
            <View style={{ flex: 1 }} />
            <Badge tone={st.tone}>{st.label}</Badge>
          </View>
          <View style={s.row}>
            <Ionicons name={typeCfg.icon} size={16} color={colors.textMuted} />
            <Text style={text.strong}>{veh.brand || typeCfg.label}</Text>
          </View>
          <Text style={text.muted}>{typeCfg.label} · Màu {veh.color || '—'}</Text>
          <Text style={text.body}>{veh.ownerName} <Text style={text.muted}>· Căn hộ {veh.apartment}</Text></Text>
          <Text style={text.muted}>Đăng ký {veh.registerDate}</Text>
          {veh.status === 'PENDING' && (
            <View style={s.row}>
              <Button title="Duyệt" icon="checkmark-circle-outline" disabled={saving} onPress={() => void updateVehicleStatus(veh, 'APPROVED')} style={[{ flex: 1 }, s.approve]} />
              <Button title="Từ chối" variant="secondary" icon="close-circle-outline" disabled={saving} onPress={() => { setSelected(veh); setModal('reject'); }} style={{ flex: 1 }} />
            </View>
          )}
          <View style={s.row}>
            <Button title="Chỉnh sửa" variant="secondary" icon="create-outline" disabled={saving} onPress={() => { setSelected(veh); setModal('edit'); }} style={{ flex: 1 }} />
            <Button title="Xóa" variant="danger" icon="trash-outline" disabled={saving} onPress={() => void handleDelete(veh)} />
          </View>
        </View>
      );
    });
  };

  return (
    <Screen onRefresh={() => void handleRefresh()} refreshing={refreshing}>
      {modal === 'create' && <VehicleFormModal residents={residents} onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'edit' && selected && <VehicleFormModal veh={selected} residents={residents} onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'reject' && selected && (
        <RejectReasonModal
          title="Từ chối đăng ký phương tiện?"
          message={<>Phương tiện <Text style={text.strong}>{selected.licensePlate ?? 'xe đạp không có biển số'}</Text> của <Text style={text.strong}>{selected.ownerName}</Text>.</>}
          hint="Cư dân sẽ thấy lý do này để bổ sung/sửa lại hồ sơ."
          onClose={() => setModal(null)}
          onConfirm={reason => void updateVehicleStatus(selected, 'REJECTED', reason)}
        />
      )}

      <Text style={text.muted}>Ban quản lý duyệt đăng ký của cư dân trước khi bảo vệ cho phép phương tiện ra vào.</Text>
      <Button title="Thêm phương tiện" icon="add" onPress={() => setModal('create')} />

      <Alert tone="info" title="Quy trình duyệt">
        Cư dân đăng ký tại Cổng cư dân → phương tiện ở trạng thái Chờ duyệt → ban quản lý chọn Duyệt hoặc Từ chối → bảo vệ chỉ tra cứu được phương tiện đã duyệt.
      </Alert>

      {error ? (
        <Alert tone="danger" title="Không tải được danh sách phương tiện"
          action={<View style={s.row}>
            <Button title="Thử lại" variant="secondary" onPress={() => void handleRefresh()} style={{ flex: 1 }} />
            <Button title="Đóng" variant="ghost" onPress={() => setError('')} />
          </View>}>
          {error}
        </Alert>
      ) : null}

      <StatGrid>
        <StatCard icon="car-outline" label="Tổng xe đăng ký" value={vehicles.length} />
        <StatCard icon="car-outline" label="Ô tô" value={carsCount} />
        <StatCard icon="bicycle-outline" label="Xe máy" value={motoCount} />
        <StatCard tone="warning" icon="time-outline" label="Chờ ban quản lý duyệt" value={vehicles.filter(v => v.status === 'PENDING').length} />
        <StatCard tone="success" icon="shield-checkmark-outline" label="Đã duyệt" value={vehicles.filter(v => v.status === 'APPROVED').length} />
        <StatCard tone="danger" icon="alert-circle-outline" label="Từ chối" value={vehicles.filter(v => v.status === 'REJECTED').length} />
      </StatGrid>

      <Field label="Tìm kiếm" value={search} onChangeText={setSearch} placeholder="Tìm biển số, chủ xe, căn hộ…" />
      <ChonMot label="Loại xe" value={typeFilter} onChange={setTypeFilter}
        options={[{ value: '', label: 'Tất cả loại xe' }, { value: 'CAR', label: 'Ô tô' }, { value: 'MOTORBIKE', label: 'Xe máy' }, { value: 'BICYCLE', label: 'Xe đạp' }]} />
      <ChonMot label="Trạng thái" value={statusFilter} onChange={setStatusFilter}
        options={[{ value: '', label: 'Tất cả trạng thái' }, { value: 'APPROVED', label: 'Đã duyệt' }, { value: 'PENDING', label: 'Chờ ban quản lý duyệt' }, { value: 'REJECTED', label: 'Từ chối' }]} />
      <Text style={text.muted}>Hiển thị {filtered.length} kết quả</Text>
      {danhSach()}
    </Screen>
  );
}

const s = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 6 },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  plate: { fontSize: 15, fontWeight: '700', paddingHorizontal: 10, paddingVertical: 4, borderRadius: 6, borderWidth: 1, borderColor: '#111827', overflow: 'hidden', letterSpacing: 0.5 },
  plateNone: { fontSize: 13, fontWeight: '500', color: colors.textMuted, borderColor: colors.border, borderStyle: 'dashed' },
  approve: { backgroundColor: colors.success, borderColor: colors.success },
});
