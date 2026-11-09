import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { residentPortalApi, type LicensePlateColor, type ResidentVehicle } from '../../api/residentPortal';
import { Alert, Badge, Button, EmptyState, Field, LoadingState, Panel, Screen, Segmented, colors, confirm, space, text, toast } from '../../ui';
import { ChonMot } from '../../ui';
import { statusLabel } from '../../features/ho-gia-dinh/dinhDang';

const VEHICLE_COLORS = ['Đen', 'Trắng', 'Đỏ', 'Xanh', 'Xám', 'Bạc', 'Vàng', 'Nâu'];
const PLATE_COLORS: { value: LicensePlateColor; label: string }[] = [
  { value: 'WHITE', label: 'Trắng · cá nhân' },
  { value: 'YELLOW', label: 'Vàng · kinh doanh' },
  { value: 'BLUE', label: 'Xanh · cơ quan' },
  { value: 'RED', label: 'Đỏ · đặc thù' },
];
const VEHICLE_TYPES = [{ value: 'MOTORBIKE', label: 'Xe máy' }, { value: 'CAR', label: 'Ô tô' }, { value: 'BICYCLE', label: 'Xe đạp' }];

/** Phương tiện của căn hộ: đăng ký mới, hủy khi còn chờ, gửi duyệt lại khi bị từ chối. */
export default function ResidentVehiclePage() {
  const [vehicles, setVehicles] = useState<ResidentVehicle[] | null>(null);
  const [loadError, setLoadError] = useState('');
  const [vehicleForm, setVehicleForm] = useState<{ vehicleType: string; brand: string; color: string; licensePlate: string; licensePlateColor: LicensePlateColor | null }>({ vehicleType: 'MOTORBIKE', brand: '', color: '', licensePlate: '', licensePlateColor: 'WHITE' });
  const [resubmittingId, setResubmittingId] = useState<string | null>(null);
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);

  const tai = () => {
    setLoadError('');
    residentPortalApi.apartment().then(v => setVehicles(v.vehicles)).catch(err => setLoadError(err instanceof Error ? err.message : 'Không tải được phương tiện.'));
  };
  useEffect(tai, []);

  async function addVehicle() {
    if (!vehicleForm.color) { setMessage('Vui lòng chọn màu xe.'); return; }
    const bicycle = vehicleForm.vehicleType === 'BICYCLE';
    // Thay `required` của ô biển số trên web.
    if (!bicycle && !vehicleForm.licensePlate.trim()) { setMessage('Vui lòng nhập biển số xe.'); return; }
    setSaving(true); setMessage('');
    try {
      const input = { ...vehicleForm, licensePlate: bicycle ? null : vehicleForm.licensePlate, licensePlateColor: bicycle ? null : vehicleForm.licensePlateColor };
      const saved = resubmittingId ? await residentPortalApi.updateVehicle(resubmittingId, input) : await residentPortalApi.createVehicle(input);
      setVehicles(current => current && (resubmittingId ? current.map(v => v.id === saved.id ? saved : v) : [saved, ...current]));
      toast(resubmittingId ? 'Đã gửi duyệt lại phương tiện.' : 'Đã đăng ký phương tiện, chờ ban quản lý duyệt.');
      setResubmittingId(null);
      setVehicleForm({ vehicleType: 'MOTORBIKE', brand: '', color: '', licensePlate: '', licensePlateColor: 'WHITE' });
    } catch (err) { setMessage(err instanceof Error ? err.message : 'Không thể đăng ký phương tiện.'); }
    finally { setSaving(false); }
  }

  async function removeVehicle(vehicle: ResidentVehicle) {
    if (!(await confirm({ title: 'Hủy đăng ký phương tiện?', message: `${vehicle.brand || statusLabel(vehicle.vehicleType)} · ${vehicle.licensePlate ?? 'không biển số'}`, confirmText: 'Hủy đăng ký', danger: true }))) return;
    const id = vehicle.id;
    try { await residentPortalApi.deleteVehicle(id); setVehicles(current => current && current.filter(v => v.id !== id)); }
    catch (err) { toast(err instanceof Error ? err.message : 'Không thể xóa phương tiện.', 'Lỗi'); }
  }

  function startResubmit(vehicle: ResidentVehicle) {
    setResubmittingId(vehicle.id);
    setVehicleForm({ vehicleType: vehicle.vehicleType, brand: vehicle.brand ?? '', color: vehicle.color ?? '', licensePlate: vehicle.licensePlate ?? '', licensePlateColor: vehicle.licensePlateColor ?? 'WHITE' });
    setMessage('Bạn có thể chỉnh lại thông tin rồi gửi duyệt lại.');
  }

  function cancelResubmit() {
    setResubmittingId(null);
    setVehicleForm({ vehicleType: 'MOTORBIKE', brand: '', color: '', licensePlate: '', licensePlateColor: 'WHITE' });
    setMessage('');
  }

  return (
    <Screen onRefresh={tai}>
      <Text style={text.muted}>Xe của căn hộ đăng ký với ban quản lý để ra vào bãi.</Text>
      {message ? <Alert tone={message.startsWith('Bạn có thể') ? 'info' : 'danger'} action={<Button title="Đóng" variant="ghost" onPress={() => setMessage('')} />}>{message}</Alert> : null}
      <Panel title={resubmittingId ? 'Gửi duyệt lại phương tiện' : 'Đăng ký phương tiện'} icon="add">
        <Text style={s.hint}>{resubmittingId ? 'Cập nhật thông tin bị từ chối rồi gửi lại cho ban quản lý duyệt.' : 'Chọn đúng màu xe và màu biển số để bảo vệ đối chiếu khi phương tiện ra vào. Đăng ký mới sẽ chờ ban quản lý duyệt.'}</Text>
        <View style={{ gap: 6 }}>
          <Text style={s.label}>Loại xe</Text>
          <Segmented value={vehicleForm.vehicleType} options={VEHICLE_TYPES} onChange={vehicleType => setVehicleForm(current => ({ ...current, vehicleType, licensePlate: vehicleType === 'BICYCLE' ? '' : current.licensePlate, licensePlateColor: vehicleType === 'BICYCLE' ? null : current.licensePlateColor ?? 'WHITE' }))} />
        </View>
        <Field label="Nhãn hiệu" value={vehicleForm.brand} onChangeText={brand => setVehicleForm({ ...vehicleForm, brand })} placeholder="Honda, Toyota…" />
        <ChonMot label="Màu xe *" value={vehicleForm.color} options={VEHICLE_COLORS.map(color => ({ value: color, label: color }))} onChange={color => setVehicleForm({ ...vehicleForm, color })} />
        {vehicleForm.vehicleType === 'BICYCLE' ? <Text style={s.hint}>Xe đạp không cần biển số hoặc màu biển số.</Text> : <>
          <Field label="Biển số xe *" autoCapitalize="characters" value={vehicleForm.licensePlate} onChangeText={licensePlate => setVehicleForm({ ...vehicleForm, licensePlate })} placeholder={vehicleForm.vehicleType === 'MOTORBIKE' ? '59A1-123.45' : '30A-123.45'} />
          <ChonMot label="Màu biển số *" value={vehicleForm.licensePlateColor ?? 'WHITE'} options={PLATE_COLORS} onChange={licensePlateColor => setVehicleForm({ ...vehicleForm, licensePlateColor })} />
        </>}
        <View style={{ gap: space.sm }}>
          <Button title={resubmittingId ? 'Gửi duyệt lại' : 'Đăng ký'} icon="add" loading={saving} onPress={() => void addVehicle()} />
          {resubmittingId && <Button title="Hủy sửa" variant="secondary" disabled={saving} onPress={cancelResubmit} />}
        </View>
      </Panel>
      <Panel title="Phương tiện đã đăng ký" icon="car-outline">
        {loadError ? <Alert tone="danger" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={tai} />}>{loadError}</Alert>
          : vehicles === null ? <LoadingState label="Đang tải phương tiện…" />
          : vehicles.length ? vehicles.map(v => <View key={v.id} style={s.item}>
            <Text style={text.strong}>{v.brand || statusLabel(v.vehicleType)}</Text>
            <Text style={text.muted}>{v.licensePlate ?? 'Xe đạp không có biển số'} · Màu xe: {v.color || 'Chưa cập nhật'}{v.licensePlate ? ` · Biển ${PLATE_COLORS.find(color => color.value === v.licensePlateColor)?.label.split(' · ')[0] ?? 'Trắng'}` : ''}</Text>
            <View style={s.row}>
              <Badge tone={v.status === 'APPROVED' ? 'success' : v.status === 'REJECTED' ? 'danger' : 'warning'}>{statusLabel(v.status)}</Badge>
              <View style={{ flex: 1 }} />
              {v.status === 'PENDING' && <Button title="Hủy" variant="ghost" onPress={() => void removeVehicle(v)} />}
              {v.status === 'REJECTED' && <Button title="Đăng ký lại" variant="secondary" onPress={() => startResubmit(v)} />}
            </View>
          </View>)
          : <EmptyState icon="car-outline" title="Chưa có phương tiện đăng ký." />}
      </Panel>
    </Screen>
  );
}

const s = StyleSheet.create({
  hint: { fontSize: 12, color: colors.textMuted },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  item: { gap: 4, paddingVertical: space.md, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
});
