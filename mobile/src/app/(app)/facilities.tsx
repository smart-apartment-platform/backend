import { useCallback, useEffect, useState } from 'react';
import { Image, StyleSheet, Switch, Text, View } from 'react-native';
import * as ImagePicker from 'expo-image-picker';
import { residentPortalApi, type FacilityInput, type ResidentFacility } from '../../api/residentPortal';
import { filesApi, type TepChon } from '../../api/files';
import {
  Alert, AnhXacThuc, Badge, Button, ChonMot, EmptyState, Field, HopThoai, LoadingState, Panel, Screen,
  colors, confirm, radius, space, text, toast,
} from '../../ui';
import { isTimeText } from '../../features/van-hanh/vanHanh';

const initialForm: FacilityInput = {
  name: '', description: '', location: '', openTime: '06:00', closeTime: '22:00', bookingRequired: true, imageUrl: null,
};
type Loc = 'ALL' | 'ACTIVE' | 'HIDDEN';
const LOC: { value: Loc; label: string }[] = [
  { value: 'ALL', label: 'Tất cả trạng thái' }, { value: 'ACTIVE', label: 'Đang mở' }, { value: 'HIDDEN', label: 'Đang ẩn' },
];

function timeText(value: string) { return value.slice(0, 5); }

/**
 * Quản lý tiện ích. Web để form tạo/sửa ngay đầu trang; mobile mở form trong hộp thoại
 * (nút "Công bố tiện ích mới" hoặc "Sửa" trên thẻ) để khỏi cuộn lên tìm form.
 */
export default function FacilityManagementPage() {
  const [facilities, setFacilities] = useState<ResidentFacility[]>([]);
  const [form, setForm] = useState<FacilityInput>(initialForm);
  const [formOpen, setFormOpen] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [imageFile, setImageFile] = useState<TepChon | null>(null);
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [formError, setFormError] = useState('');
  const [search, setSearch] = useState('');
  const [activeFilter, setActiveFilter] = useState<Loc>('ALL');

  const load = useCallback(async () => {
    setLoading(true); setLoadError('');
    try { setFacilities(await residentPortalApi.adminFacilities()); }
    catch (err) { setLoadError(err instanceof Error ? err.message : 'Không thể tải danh sách tiện ích.'); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void load(); }, [load]);

  function resetForm() {
    setForm(initialForm); setEditingId(null); setImageFile(null); setFormError(''); setFormOpen(false);
  }

  function startCreate() {
    setForm(initialForm); setEditingId(null); setImageFile(null); setFormError(''); setFormOpen(true);
  }

  function startEdit(facility: ResidentFacility) {
    setEditingId(facility.id);
    setForm({
      name: facility.name, description: facility.description ?? '', location: facility.location ?? '',
      openTime: timeText(facility.openTime), closeTime: timeText(facility.closeTime),
      bookingRequired: facility.bookingRequired, imageUrl: facility.imageUrl,
    });
    setImageFile(null); setFormError(''); setFormOpen(true);
  }

  async function chonAnh() {
    const kq = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'] });
    if (kq.canceled || !kq.assets.length) return;
    const a = kq.assets[0];
    const file: TepChon = { uri: a.uri, name: a.fileName ?? a.uri.split('/').pop() ?? 'anh.jpg', type: a.mimeType ?? 'image/jpeg', size: a.fileSize };
    if (!file.type.startsWith('image/') || (file.size ?? 0) > 10 * 1024 * 1024) {
      setFormError('Ảnh phải là JPG, PNG hoặc WebP và không vượt quá 10MB.'); setImageFile(null); return;
    }
    setFormError(''); setImageFile(file);
  }

  async function save() {
    setSaving(true); setFormError('');
    try {
      // Thay kiểm tra `required` của form web.
      if (!form.name.trim()) throw new Error('Vui lòng nhập tên tiện ích.');
      if (!isTimeText(form.openTime) || !isTimeText(form.closeTime)) throw new Error('Giờ mở/đóng cửa nhập theo dạng HH:mm.');
      if (!editingId && !imageFile) throw new Error('Vui lòng chọn ảnh cho tiện ích.');
      const imageUrl = imageFile ? await filesApi.upload(imageFile) : form.imageUrl;
      if (!imageUrl) throw new Error('Tiện ích phải có ảnh.');
      const saved = editingId
        ? await residentPortalApi.updateFacility(editingId, { ...form, imageUrl })
        : await residentPortalApi.createFacility({ ...form, imageUrl });
      setFacilities(current => editingId ? current.map(item => item.id === saved.id ? saved : item) : [saved, ...current]);
      toast(editingId ? `Đã cập nhật tiện ích “${saved.name}”.` : `Đã công bố tiện ích “${saved.name}”.`);
      resetForm();
    } catch (err) { setFormError(err instanceof Error ? err.message : 'Không thể lưu tiện ích.'); }
    finally { setSaving(false); }
  }

  async function toggleActive(facility: ResidentFacility) {
    const action = facility.active ? 'ẩn' : 'kích hoạt';
    if (facility.active && !(await confirm({
      title: `Ẩn tiện ích “${facility.name}”?`,
      message: 'Cư dân sẽ không thấy và không đặt được tiện ích này nữa. Lịch sử đặt sẽ được giữ lại.',
      confirmText: 'Ẩn tiện ích', danger: true,
    }))) return;
    try {
      if (facility.active) await residentPortalApi.deactivateFacility(facility.id);
      else await residentPortalApi.activateFacility(facility.id);
      setFacilities(current => current.map(item => item.id === facility.id ? { ...item, active: !item.active } : item));
      toast(`Đã ${action} tiện ích “${facility.name}”.`);
    } catch (err) { toast(err instanceof Error ? err.message : `Không thể ${action} tiện ích.`, 'Lỗi'); }
  }

  async function refresh() { setRefreshing(true); await load(); setRefreshing(false); }

  const query = search.trim().toLowerCase();
  const visible = facilities.filter(f =>
    (!query || [f.name, f.location ?? ''].some(v => v.toLowerCase().includes(query)))
    && (activeFilter === 'ALL' || (activeFilter === 'ACTIVE') === f.active));

  const danhSach = () => {
    if (loading && !facilities.length) return <Panel><LoadingState /></Panel>;
    if (loadError && !facilities.length) return null;
    if (!visible.length) {
      return (
        <Panel>
          {facilities.length
            ? <EmptyState icon="calendar-outline" title="Không có tiện ích phù hợp" description="Thử đổi từ khóa hoặc bộ lọc trạng thái." />
            : <EmptyState icon="calendar-outline" title="Chưa có tiện ích nào" description="Bấm “Công bố tiện ích mới” ở trên để cư dân bắt đầu đặt lịch." />}
        </Panel>
      );
    }
    return visible.map(f => (
      <Panel key={f.id} style={f.active ? undefined : { opacity: 0.7 }}>
        {f.imageUrl
          ? <AnhXacThuc src={f.imageUrl} style={s.img} />
          : <View style={[s.img, s.placeholder]}><Text style={text.muted}>Chưa có ảnh</Text></View>}
        <View style={s.head}>
          <Text style={[text.h2, { flex: 1 }]}>{f.name}</Text>
          <Badge tone={f.active ? 'success' : 'neutral'}>{f.active ? 'Đang mở' : 'Đang ẩn'}</Badge>
        </View>
        <Text style={text.muted}>{f.location || 'Chưa cập nhật vị trí'} · {timeText(f.openTime)}–{timeText(f.closeTime)}</Text>
        <Text style={text.body}>{f.description || 'Chưa có mô tả.'}</Text>
        <View style={s.row}>
          <Button variant="secondary" icon="pencil-outline" title="Sửa" onPress={() => startEdit(f)} style={{ flex: 1 }} />
          {f.active
            ? <Button variant="secondary" icon="eye-off-outline" title="Ẩn" onPress={() => void toggleActive(f)} style={{ flex: 1 }} />
            : <Button icon="eye-outline" title="Kích hoạt" onPress={() => void toggleActive(f)} style={{ flex: 1 }} />}
        </View>
      </Panel>
    ));
  };

  const preview = imageFile?.uri ?? null;

  return (
    <Screen onRefresh={() => void refresh()} refreshing={refreshing}>
      {formOpen && (
        <HopThoai title={editingId ? 'Sửa tiện ích' : 'Công bố tiện ích mới'} onClose={resetForm} footer={<>
          <Button variant="secondary" icon="close" title={editingId ? 'Hủy sửa' : 'Hủy'} onPress={resetForm} style={{ flex: 1 }} />
          <Button icon={editingId ? 'pencil-outline' : 'add'} title={saving ? 'Đang lưu…' : editingId ? 'Lưu thay đổi' : 'Công bố tiện ích'}
            loading={saving} onPress={() => void save()} style={{ flex: 1 }} />
        </>}>
          <Field label="Tên tiện ích *" value={form.name} onChangeText={name => setForm({ ...form, name })} placeholder="Ví dụ: Hồ bơi" />
          <Field label="Vị trí" value={form.location} onChangeText={location => setForm({ ...form, location })} placeholder="Ví dụ: Tầng 2, tòa A" />
          <View style={s.row}>
            <View style={{ flex: 1 }}><Field label="Giờ mở cửa *" value={form.openTime} onChangeText={openTime => setForm({ ...form, openTime })} placeholder="HH:mm" keyboardType="numbers-and-punctuation" /></View>
            <View style={{ flex: 1 }}><Field label="Giờ đóng cửa *" value={form.closeTime} onChangeText={closeTime => setForm({ ...form, closeTime })} placeholder="HH:mm" keyboardType="numbers-and-punctuation" /></View>
          </View>
          <Field label="Mô tả" multiline value={form.description} onChangeText={description => setForm({ ...form, description })} placeholder="Mô tả quy định hoặc hướng dẫn sử dụng" />
          <View style={{ gap: 6 }}>
            <Text style={s.label}>Ảnh tiện ích{editingId ? '' : ' *'}</Text>
            <Button variant="secondary" icon="image-outline" title={imageFile ? 'Chọn ảnh khác' : 'Chọn ảnh'} onPress={() => void chonAnh()} />
            <Text style={text.muted}>{editingId ? 'Để trống nếu muốn giữ ảnh hiện tại · JPG, PNG hoặc WebP · tối đa 10MB' : 'JPG, PNG hoặc WebP · tối đa 10MB'}</Text>
            {preview
              ? <Image source={{ uri: preview }} style={s.img} accessibilityLabel="Xem trước ảnh tiện ích" />
              : form.imageUrl ? <AnhXacThuc src={form.imageUrl} style={s.img} /> : null}
          </View>
          <View style={s.check}>
            <Switch value={form.bookingRequired} onValueChange={bookingRequired => setForm({ ...form, bookingRequired })} />
            <Text style={[text.body, { flex: 1 }]}>Cư dân phải đặt lịch trước</Text>
          </View>
          {formError ? <Alert tone="danger">{formError}</Alert> : null}
        </HopThoai>
      )}

      <Text style={text.muted}>Tạo, sửa, ẩn hoặc kích hoạt lại tiện ích cho cư dân.</Text>

      {loadError ? (
        <Alert tone="danger" title="Không tải được danh sách tiện ích"
          action={<Button variant="secondary" title="Thử lại" onPress={() => void refresh()} />}>
          {loadError}
        </Alert>
      ) : null}

      <Button icon="add" title="Công bố tiện ích mới" onPress={startCreate} />

      <Field label="Tìm tiện ích" value={search} onChangeText={setSearch} placeholder="Tìm tên hoặc vị trí tiện ích…" />
      <ChonMot label="Lọc theo trạng thái" value={activeFilter} options={LOC} onChange={setActiveFilter} />
      <Text style={[text.muted, { textAlign: 'right' }]}>{visible.length}/{facilities.length} tiện ích</Text>
      {danhSach()}
    </Screen>
  );
}

const s = StyleSheet.create({
  img: { width: '100%', aspectRatio: 16 / 9, borderRadius: radius.md, backgroundColor: '#eef1f5' },
  placeholder: { alignItems: 'center', justifyContent: 'center' },
  head: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  row: { flexDirection: 'row', gap: space.sm },
  check: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
});
