import { useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import * as ImagePicker from 'expo-image-picker';
import { residentsApi, type Resident, type TemporaryResidenceReadiness } from '../../api/residents';
import { apartmentsApi, type Apartment } from '../../api/apartments';
import { filesApi } from '../../api/files';
import { doiLoi } from './residentErrors';
import { Alert, AnhXacThuc, Button, ChonMot, Field, HopThoai, InfoRow, Panel, colors, radius, space, text } from '../../ui';

const VERIFY_TEXT: Record<string, { label: string; color: string }> = {
  VERIFIED: { label: 'Đã xác thực', color: colors.success },
  NOT_VERIFIED: { label: 'Chưa xác thực', color: colors.textMuted },
};

/* ─────────── Form thêm / sửa hồ sơ ─────────── */
export function ResidentFormModal({ resident, onClose, onSave }: { resident?: Resident; onClose: () => void; onSave: (r: Resident) => void; }) {
  const isEdit = !!resident;
  const [form, setForm] = useState({
    name: resident?.name ?? '', block: resident?.block ?? '', apartment: resident?.apartment ?? '',
    phone: resident?.phone ?? '', email: resident?.email ?? '',
    idCard: resident?.idCard ?? '', gender: resident?.gender ?? 'MALE' as Resident['gender'],
    status: resident?.status ?? 'ACTIVE' as Resident['status'],
    joinDate: resident?.joinDate ?? new Date().toISOString().split('T')[0],
    avatar: resident?.avatar ?? '',
  });
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [apartments, setApartments] = useState<Apartment[]>([]);
  const [apartmentsLoading, setApartmentsLoading] = useState(true);
  const [loi, setLoi] = useState('');
  const set = (k: string, v: string) => setForm(f => ({ ...f, [k]: v }));

  useEffect(() => {
    let mounted = true;
    apartmentsApi.list()
      .then(data => { if (mounted) setApartments(data); })
      .catch(err => { if (mounted) setLoi(`Không tải được danh sách tòa/căn hộ: ${doiLoi(err)}`); })
      .finally(() => { if (mounted) setApartmentsLoading(false); });
    return () => { mounted = false; };
  }, []);

  const blockOptions = Array.from(new Set([
    ...apartments.map(apartment => apartment.block),
    ...(form.block ? [form.block] : []),
  ])).filter(Boolean).sort();
  const apartmentOptions = apartments.filter(apartment => apartment.block === form.block);
  const currentApartmentIsMissing = !!form.apartment && !apartmentOptions.some(apartment => apartment.number === form.apartment);

  function apartmentStatus(status: Apartment['status']) {
    return status === 'OCCUPIED' ? 'Đang có người' : status === 'MAINTENANCE' ? 'Bảo trì' : 'Còn trống';
  }

  const handleSubmit = async () => {
    // Thay thuộc tính `required` của form web.
    if (!form.name.trim() || !form.block || !form.apartment || !form.phone.trim() || !form.idCard.trim() || !form.joinDate) {
      setLoi('Vui lòng nhập đủ các trường bắt buộc (*).');
      return;
    }
    setSaving(true);
    setLoi('');
    try {
      onSave(isEdit
        ? await residentsApi.update(resident!.id, form)
        : await residentsApi.create(form));
      onClose();
    } catch (err) {
      // Trùng CCCD, sai định dạng số điện thoại, thiếu quyền ghi… đều rơi vào đây.
      setLoi(doiLoi(err));
    } finally { setSaving(false); }
  };

  const handleUpload = async () => {
    const kq = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images'] });
    if (kq.canceled) return;
    const a = kq.assets[0];
    setUploading(true);
    setLoi('');
    try {
      const url = await filesApi.upload({
        uri: a.uri, name: a.fileName ?? a.uri.split('/').pop() ?? 'anh.jpg', type: a.mimeType ?? 'image/jpeg', size: a.fileSize,
      });
      set('avatar', url);
    } catch (err) {
      setLoi(doiLoi(err));
    } finally {
      setUploading(false);
    }
  };

  const verify = resident && (VERIFY_TEXT[resident.verificationStatus] ?? { label: 'Đang xử lý', color: colors.warning });

  return (
    <HopThoai
      title={isEdit ? 'Chỉnh sửa hồ sơ' : 'Thêm cư dân mới'}
      onClose={onClose}
      footer={<>
        <Button title="Hủy" variant="secondary" style={{ flex: 1 }} onPress={onClose} />
        <Button title={saving ? 'Đang lưu...' : isEdit ? 'Cập nhật' : 'Thêm mới'} icon="save-outline" style={{ flex: 1 }}
          loading={saving} onPress={() => void handleSubmit()} />
      </>}
    >
      <View style={s.avatarRow}>
        <Pressable style={s.avatarUpload} onPress={() => void handleUpload()} disabled={uploading} accessibilityLabel="Tải ảnh đại diện lên">
          {form.avatar
            ? <AnhXacThuc src={form.avatar} style={s.avatarImg} />
            : <Ionicons name="camera-outline" size={32} color={colors.textMuted} />}
          {uploading && <View style={s.avatarBusy}><ActivityIndicator color="#fff" /></View>}
        </Pressable>
        <View style={{ flex: 1 }}>
          <Field label="Link ảnh đại diện (URL)" hint="Hoặc bấm vào ô ảnh bên trái để tải ảnh lên." placeholder="https://..."
            autoCapitalize="none" value={form.avatar} onChangeText={v => set('avatar', v)} editable={!uploading} />
        </View>
      </View>

      <Field label="Họ và tên *" value={form.name} onChangeText={v => set('name', v)} />
      {apartmentsLoading
        ? <Text style={text.muted}>Đang tải danh sách tòa…</Text>
        : <ChonMot label="Tòa nhà *" value={form.block}
            options={blockOptions.map(block => ({ value: block, label: `Tòa ${block}` }))}
            onChange={v => setForm(current => ({ ...current, block: v, apartment: '' }))} />}
      {!apartmentsLoading && (form.block
        ? <ChonMot label="Căn hộ *" value={form.apartment}
            options={[
              ...apartmentOptions.map(apartment => ({ value: apartment.number, label: `${apartment.number} · ${apartmentStatus(apartment.status)}` })),
              ...(currentApartmentIsMissing ? [{ value: form.apartment, label: `${form.apartment} · Đang lưu` }] : []),
            ]}
            onChange={v => set('apartment', v)} />
        : <Text style={text.muted}>Căn hộ: chọn tòa nhà trước</Text>)}
      <Field label="Số điện thoại *" keyboardType="phone-pad" value={form.phone} onChangeText={v => set('phone', v)} />
      <Field label="Email" keyboardType="email-address" autoCapitalize="none" value={form.email} onChangeText={v => set('email', v)} />
      <Field label="CCCD / CMND *" keyboardType="number-pad" value={form.idCard} onChangeText={v => set('idCard', v)} />
      <Field label="Ngày vào cư trú *" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
        value={form.joinDate} onChangeText={v => set('joinDate', v)} />
      <ChonMot label="Giới tính" value={form.gender}
        options={[{ value: 'MALE', label: 'Nam' }, { value: 'FEMALE', label: 'Nữ' }]} onChange={v => set('gender', v)} />
      <ChonMot label="Trạng thái cư trú" value={form.status}
        options={[{ value: 'ACTIVE', label: 'Đang cư trú' }, { value: 'MOVED_OUT', label: 'Đã chuyển đi' }]} onChange={v => set('status', v)} />

      {resident && verify && (
        <Panel title="Thông tin xác thực CCCD" icon="checkmark-circle-outline">
          <InfoRow label="Trạng thái" value={<Text style={{ color: verify.color, fontWeight: '600' }}>{verify.label}</Text>} />
          {resident.verificationStatus === 'VERIFIED' && (
            <>
              <InfoRow label="Ngày sinh" value={resident.dateOfBirth || '-'} />
              <InfoRow label="Quốc tịch" value={resident.nationality || '-'} />
              <InfoRow label="Ngày cấp" value={resident.issueDate || '-'} />
              <InfoRow label="Ngày hết hạn" value={resident.expiryDate || '-'} />
              <InfoRow label="Địa chỉ" value={resident.address || '-'} />
            </>
          )}
        </Panel>
      )}

      {loi ? <Alert tone="danger">{loi}</Alert> : null}
    </HopThoai>
  );
}

/* ─────────── Đăng ký tạm trú ─────────── */
export function TemporaryResidenceModal({
  resident,
  onClose,
  onSubmit,
  saving,
}: {
  resident: TemporaryResidenceReadiness;
  onClose: () => void;
  onSubmit: (moveInDate: string) => void;
  saving: boolean;
}) {
  const [moveInDate, setMoveInDate] = useState(() => new Date().toISOString().slice(0, 10));

  return (
    <HopThoai
      title="Đăng ký tạm trú cho cư dân"
      onClose={onClose}
      footer={<>
        <Button title="Hủy" variant="secondary" style={{ flex: 1 }} onPress={onClose} />
        <Button title={saving ? 'Đang ghi nhận...' : 'Ghi nhận tạm trú'} icon="clipboard-outline" style={{ flex: 1 }}
          loading={saving} disabled={!moveInDate} onPress={() => onSubmit(moveInDate)} />
      </>}
    >
      <Alert tone="success" title="Hồ sơ đã đủ điều kiện">
        {resident.residentName} · Tòa {resident.block} · Căn {resident.apartment}
      </Alert>
      <Field label="Ngày bắt đầu tạm trú *" hint="Ngày này được ghi vào sổ tạm trú nội bộ của ban quản lý."
        placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
        value={moveInDate} onChangeText={setMoveInDate} />
      <View style={s.subtle}>
        <Text style={text.muted}>
          Nếu căn hộ đã có sổ đang hoạt động, hệ thống sẽ thêm cư dân vào sổ đó; nếu chưa có, hệ thống sẽ tạo sổ mới cho căn hộ.
        </Text>
      </View>
    </HopThoai>
  );
}

const s = StyleSheet.create({
  avatarRow: { flexDirection: 'row', gap: space.md, alignItems: 'flex-start' },
  avatarUpload: {
    width: 88, height: 88, borderRadius: radius.lg, borderWidth: 1, borderStyle: 'dashed', borderColor: colors.border,
    backgroundColor: colors.surface, alignItems: 'center', justifyContent: 'center', overflow: 'hidden',
  },
  avatarImg: { width: 88, height: 88 },
  avatarBusy: { ...StyleSheet.absoluteFill, backgroundColor: 'rgba(0,0,0,0.35)', alignItems: 'center', justifyContent: 'center' },
  subtle: { backgroundColor: '#eef1f5', borderRadius: radius.md, padding: space.md },
});
