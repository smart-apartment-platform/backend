import { useCallback, useEffect, useState } from 'react';
import { Platform, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { camerasApi, type Camera, type CameraInput } from '../../../api/cameras';
import { ApiError } from '../../../api/client';
import {
  Alert, Button, ChonMot, EmptyState, Field, HopThoai, LoadingState, Screen,
  colors, confirm, radius, space, text, toast, type IconName,
} from '../../../ui';
import { useTrongCa } from '../../../auth/useTrongCa';
import { useQuyen } from '../../../auth/useQuyen';
import { NgoaiCaBanner } from '../../../components/NgoaiCaBanner';

/* ─── Config ─── */
const STATUS_CFG: Record<Camera['status'], { label: string; color: string; icon: IconName }> = {
  ONLINE: { label: 'Trực tuyến', color: colors.success, icon: 'pulse-outline' },
  OFFLINE: { label: 'Mất kết nối', color: colors.danger, icon: 'cloud-offline-outline' },
  MAINTENANCE: { label: 'Đang bảo trì', color: colors.warning, icon: 'construct-outline' },
};

function errorText(error: unknown) {
  return error instanceof ApiError ? error.detail : 'Không kết nối được máy chủ.';
}

/* ─── Form Modal ─── */
function CameraFormModal({ cam, onClose, onSave }: { cam?: Camera; onClose: () => void; onSave: (c: Camera) => void }) {
  const isEdit = !!cam;
  const [form, setForm] = useState<CameraInput>({
    name: cam?.name ?? '',
    location: cam?.location ?? '',
    status: cam?.status ?? 'ONLINE',
    ipAddress: cam?.ipAddress ?? '192.168.1.',
    resolution: cam?.resolution ?? '1080p',
    brand: cam?.brand ?? 'Hikvision',
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const set = (key: keyof CameraInput, value: string) => setForm(current => ({ ...current, [key]: value } as CameraInput));

  const handleSubmit = async () => {
    // Thay `required` của form web.
    if (!form.name.trim() || !form.location.trim() || !form.ipAddress.trim() || !form.brand.trim()) {
      setError('Hãy điền đủ các trường bắt buộc.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      const result = isEdit ? await camerasApi.update(cam!.id, form) : await camerasApi.create(form);
      onSave(result);
      onClose();
    } catch (err) { setError(errorText(err)); }
    finally { setSaving(false); }
  };

  return (
    <HopThoai title={isEdit ? 'Cài đặt Camera' : 'Thêm Camera mới'} onClose={onClose}
      footer={<>
        <Button style={{ flex: 1 }} title="Hủy" variant="secondary" onPress={onClose} />
        <Button style={{ flex: 1 }} title={saving ? 'Đang lưu...' : 'Lưu cấu hình'} icon="save-outline" loading={saving} onPress={() => void handleSubmit()} />
      </>}>
      <Field label="Tên Camera *" placeholder="VD: Cam Sảnh 01" value={form.name} onChangeText={v => set('name', v)} />
      <Field label="Vị trí lắp đặt *" placeholder="Sảnh Tòa A, Hầm..." value={form.location} onChangeText={v => set('location', v)} />
      <Field label="Địa chỉ IP *" placeholder="192.168.1.x" value={form.ipAddress} onChangeText={v => set('ipAddress', v)} autoCapitalize="none" keyboardType="numbers-and-punctuation" />
      <ChonMot label="Độ phân giải *" value={form.resolution} onChange={v => set('resolution', v)}
        options={[{ value: '720p', label: '720p HD' }, { value: '1080p', label: '1080p Full HD' }, { value: '2K', label: '2K QHD' }, { value: '4K', label: '4K UHD' }]} />
      <Field label="Hãng sản xuất *" placeholder="Hikvision, Dahua..." value={form.brand} onChangeText={v => set('brand', v)} />
      <ChonMot label="Trạng thái kết nối" value={form.status} onChange={v => set('status', v)}
        options={[{ value: 'ONLINE', label: 'Trực tuyến' }, { value: 'OFFLINE', label: 'Mất kết nối' }, { value: 'MAINTENANCE', label: 'Bảo trì' }]} />
      {error ? <Alert tone="danger">{error}</Alert> : null}
    </HopThoai>
  );
}

function StatCard({ icon, label, value, color = colors.primary }: { icon: IconName; label: string; value: number | string; color?: string }) {
  return (
    <View style={s.stat}>
      <Ionicons name={icon} size={18} color={color} />
      <Text style={[s.statValue, { color }]}>{value}</Text>
      <Text style={text.muted}>{label}</Text>
    </View>
  );
}

/* ─── Main Page ─── */
export default function CameraManagementPage() {
  const { ngoaiCa } = useTrongCa();
  // Thêm/sửa/gỡ theo quyền CAMERA_MANAGE (bảo vệ sẵn có, ban quản lý được cấp thêm); ca trực chỉ khóa bảo vệ.
  const { co } = useQuyen();
  const chiXem = ngoaiCa || !co('CAMERA_MANAGE');
  const [cameras, setCameras] = useState<Camera[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'' | Camera['status']>('');
  const [error, setError] = useState('');
  const [modal, setModal] = useState<'create' | 'edit' | null>(null);
  const [selected, setSelected] = useState<Camera | null>(null);
  const [refreshing, setRefreshing] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try { setCameras(await camerasApi.list()); }
    catch (err) { setError(errorText(err)); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const handleRefresh = async () => { setRefreshing(true); await load(); setRefreshing(false); };

  const filtered = cameras.filter(c =>
    (c.name.toLowerCase().includes(search.toLowerCase()) || c.location.toLowerCase().includes(search.toLowerCase()) || c.ipAddress.includes(search)) &&
    (statusFilter ? c.status === statusFilter : true)
  );

  const handleSave = (c: Camera) => {
    setCameras(prev => {
      const idx = prev.findIndex(x => x.id === c.id);
      return idx >= 0 ? prev.map(x => x.id === c.id ? c : x) : [c, ...prev];
    });
    toast(modal === 'edit' ? 'Đã cập nhật camera.' : 'Đã thêm camera mới.');
  };

  /* Web dùng modal xác nhận riêng; mobile dùng hộp thoại hệ thống, lỗi báo bằng toast. */
  const handleDelete = async (cam: Camera) => {
    const ok = await confirm({
      title: 'Xác nhận gỡ Camera',
      message: `Bạn muốn xóa cấu hình "${cam.name}"?\nHệ thống sẽ mất kết nối với camera này.`,
      confirmText: 'Gỡ camera',
      danger: true,
    });
    if (!ok) return;
    try {
      await camerasApi.remove(cam.id);
      setCameras(prev => prev.filter(x => x.id !== cam.id));
      toast('Đã xóa camera.');
    } catch (err) { toast(errorText(err), 'Lỗi'); }
  };

  const onlineCount = cameras.filter(c => c.status === 'ONLINE').length;
  const offlineCount = cameras.filter(c => c.status === 'OFFLINE').length;
  const maintenanceCount = cameras.filter(c => c.status === 'MAINTENANCE').length;

  return (
    <Screen onRefresh={() => void handleRefresh()} refreshing={refreshing}>
      {modal === 'create' && <CameraFormModal onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'edit' && selected && <CameraFormModal cam={selected} onClose={() => setModal(null)} onSave={handleSave} />}

      <Text style={text.muted}>Theo dõi trạng thái cấu hình camera an ninh trong khu vực</Text>
      <Button title="Thêm Camera" icon="add" disabled={chiXem} onPress={() => setModal('create')} />

      {ngoaiCa && <NgoaiCaBanner />}

      {error ? <Alert tone="danger" title="Không tải được danh sách camera" action={<Button title="Thử lại" variant="secondary" onPress={() => void handleRefresh()} />}>{error}</Alert> : null}

      {/* Metrics */}
      <View style={s.statGrid}>
        <StatCard icon="videocam-outline" label="Tổng số Camera" value={loading ? '—' : cameras.length} />
        <StatCard icon="pulse-outline" color={colors.success} label="Đang hoạt động" value={loading ? '—' : onlineCount} />
        <StatCard icon="cloud-offline-outline" color={offlineCount > 0 ? colors.danger : colors.success} label="Mất tín hiệu" value={loading ? '—' : offlineCount} />
        <StatCard icon="construct-outline" color={colors.warning} label="Đang bảo trì" value={loading ? '—' : maintenanceCount} />
      </View>

      {/* Filters */}
      <Field label="Tìm kiếm" placeholder="Tìm tên cam, vị trí, IP..." value={search} onChangeText={setSearch} autoCapitalize="none" />
      <ChonMot label="Lọc trạng thái" value={statusFilter} onChange={setStatusFilter}
        options={[{ value: '', label: 'Tất cả trạng thái' }, { value: 'ONLINE', label: 'Đang hoạt động' }, { value: 'OFFLINE', label: 'Mất kết nối' }, { value: 'MAINTENANCE', label: 'Bảo trì' }]} />
      <Text style={text.muted}>Đang xem: {filtered.length} luồng</Text>

      {/* Danh sách: trạng thái và cấu hình camera */}
      {loading ? <LoadingState /> : filtered.length === 0 ? (
        !error && <EmptyState icon="videocam-off-outline"
          title={cameras.length ? 'Không tìm thấy camera nào phù hợp' : 'Chưa có camera nào'}
          description={cameras.length ? 'Thử đổi từ khóa hoặc bộ lọc trạng thái.' : 'Thêm camera để theo dõi trạng thái kết nối.'}
          action={!cameras.length ? <Button title="Thêm Camera" icon="add" disabled={chiXem} onPress={() => setModal('create')} /> : undefined} />
      ) : filtered.map(cam => {
        const isOnline = cam.status === 'ONLINE';
        const st = STATUS_CFG[cam.status];
        return (
          <View key={cam.id} style={s.card}>
            {/* Vùng "khung hình" */}
            <View style={[s.feed, isOnline && s.feedOnline]}>
              {isOnline ? (
                <View style={s.feedCenter}>
                  <Ionicons name="videocam-outline" size={40} color="#94a3b8" />
                  <Text style={s.feedText}>Đã cấu hình · Chưa có luồng trực tiếp</Text>
                </View>
              ) : (
                <View style={s.feedCenter}>
                  <Ionicons name="videocam-off-outline" size={32} color="#f87171" />
                  <Text style={[s.feedText, { color: '#f87171', fontWeight: '700', letterSpacing: 1 }]}>NO SIGNAL</Text>
                </View>
              )}

              {/* Tên + vị trí, nút cài đặt / gỡ */}
              <View style={s.top}>
                <View style={{ flex: 1 }}>
                  <Text style={s.camName}>{cam.name}</Text>
                  <View style={s.row}><Ionicons name="location-outline" size={12} color="#cbd5e1" /><Text style={s.camLoc}>{cam.location}</Text></View>
                </View>
                <Pressable style={[s.iconBtn, chiXem && s.off]} disabled={chiXem} accessibilityLabel={`Cài đặt camera ${cam.name}`} onPress={() => { setSelected(cam); setModal('edit'); }}>
                  <Ionicons name="settings-outline" size={18} color="#fff" />
                </Pressable>
                <Pressable style={[s.iconBtn, chiXem && s.off]} disabled={chiXem} accessibilityLabel={`Gỡ camera ${cam.name}`} onPress={() => void handleDelete(cam)}>
                  <Ionicons name="trash-outline" size={18} color="#fca5a5" />
                </Pressable>
              </View>
            </View>

            {/* Thanh thông tin dưới */}
            <View style={s.bar}>
              <View style={s.row}>
                <Ionicons name="server-outline" size={14} color={colors.textMuted} />
                <Text style={s.mono}>{cam.ipAddress}</Text>
                <Text style={{ fontWeight: '700', color: colors.text }}>{cam.resolution}</Text>
              </View>
              <View style={s.row}>
                <Ionicons name={st.icon} size={14} color={st.color} />
                <Text style={{ fontWeight: '600', color: st.color }}>{st.label}</Text>
              </View>
            </View>
          </View>
        );
      })}
    </Screen>
  );
}

const s = StyleSheet.create({
  statGrid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  stat: { flexBasis: '48%', flexGrow: 1, backgroundColor: colors.surface, borderRadius: radius.md, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 2 },
  statValue: { fontSize: 22, fontWeight: '700' },
  card: { borderRadius: radius.lg, overflow: 'hidden', borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface },
  feed: { height: 180, backgroundColor: '#1e1b1b' },
  feedOnline: { backgroundColor: '#0b0f14' },
  feedCenter: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: space.xs },
  feedText: { fontSize: 12, color: '#94a3b8' },
  top: { position: 'absolute', left: 0, right: 0, top: 0, flexDirection: 'row', alignItems: 'flex-start', gap: space.sm, padding: space.md, backgroundColor: 'rgba(0,0,0,0.35)' },
  camName: { color: '#fff', fontWeight: '700', fontSize: 15 },
  camLoc: { color: '#cbd5e1', fontSize: 12 },
  iconBtn: { padding: 6, borderRadius: radius.sm, backgroundColor: 'rgba(255,255,255,0.15)' },
  off: { opacity: 0.4 },
  bar: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', padding: space.md, gap: space.sm, flexWrap: 'wrap' },
  row: { flexDirection: 'row', alignItems: 'center', gap: 6 },
  mono: { fontFamily: Platform.select({ ios: 'Menlo', default: 'monospace' }), fontSize: 13, color: colors.textSecondary },
});
