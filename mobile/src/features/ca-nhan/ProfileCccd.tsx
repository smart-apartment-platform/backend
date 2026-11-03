import { Image, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import type { ResidentProfile, VerificationStatus } from '../../api/residents';
import { Button, Panel, colors, radius, space, text, toneColors, type IconName } from '../../ui';
import { formatDate, mapGioiTinh } from './profileCccdHelpers';

/** Khối con của phần "Xác thực CCCD" trong màn Tài khoản (ProfileCccd web). */

const TRANG_THAI: Record<VerificationStatus, { icon: IconName; label: string; tone: 'success' | 'warning' | 'danger' }> = {
  NOT_VERIFIED: { icon: 'warning-outline', label: 'Chưa xác thực thông tin', tone: 'warning' },
  PENDING_VERIFICATION: { icon: 'time-outline', label: 'Đang xác thực', tone: 'warning' },
  VERIFIED: { icon: 'checkmark-circle-outline', label: 'Đã xác thực', tone: 'success' },
  VERIFICATION_FAILED: { icon: 'close-circle-outline', label: 'Xác thực thất bại', tone: 'danger' },
};

/** Nhãn trạng thái xác thực với màu và icon tương ứng. */
export function TrangThaiXacThuc({ status }: { status: VerificationStatus }) {
  const { icon, label, tone } = TRANG_THAI[status] ?? TRANG_THAI.NOT_VERIFIED;
  const c = toneColors[tone];
  return (
    <View style={[s.verify, { backgroundColor: c.bg }]}>
      <Ionicons name={icon} size={20} color={c.fg} />
      <Text style={{ color: c.fg, fontWeight: '600' }}>{label}</Text>
    </View>
  );
}

/** Dòng hiển thị label + value trong bảng thông tin. */
export function ThongTinDong({ label, value }: { label: string; value?: string | null }) {
  return (
    <View style={s.kv}>
      <Text style={[text.muted, s.kvLabel]}>{label}</Text>
      <Text style={[s.kvValue, !value && { color: colors.textMuted }]}>{value ?? '—'}</Text>
    </View>
  );
}

/** Ô chọn và xem trước một mặt của CCCD. */
export function CccdImagePicker({ label, hint, preview, onPress }: {
  label: string; hint: string; preview: string | null; onPress: () => void;
}) {
  return (
    <Pressable style={[s.picker, preview && { borderStyle: 'solid' }]} onPress={onPress} accessibilityRole="button" accessibilityLabel={label}>
      {preview
        ? <Image source={{ uri: preview }} style={s.pickerImg} accessibilityLabel={`Ảnh ${label}`} />
        : <Ionicons name="cloud-upload-outline" size={36} color={colors.textMuted} />}
      <Text style={text.strong}>{label}</Text>
      <Text style={[text.muted, { fontSize: 12, textAlign: 'center' }]}>{hint}</Text>
      <Text style={{ fontSize: 12, color: colors.primary, fontWeight: '600' }}>{preview ? 'Bấm để đổi ảnh' : 'Bấm để chọn ảnh'}</Text>
    </Pressable>
  );
}

/** Trường văn bản OCR có thể chỉnh sửa trước khi gửi xác nhận. */
export function TruongVanBanOcr({ label, value, onChange }: { label: string; value?: string | null; onChange: (value: string) => void }) {
  return (
    <View style={{ gap: 4, paddingVertical: 6 }}>
      <Text style={text.muted}>{label}</Text>
      <TextInput
        style={s.input}
        multiline
        value={value ?? ''}
        onChangeText={onChange}
        placeholder="Chưa nhận diện được"
        placeholderTextColor={colors.textMuted}
        accessibilityLabel={label}
      />
    </View>
  );
}

/** Panel thông tin CCCD đã xác thực thành công. */
export function ThongTinCccdDaXacThuc({ profile, onReverify }: { profile: ResidentProfile; onReverify?: () => void }) {
  return (
    <Panel title="Thông tin CCCD đã xác thực" icon="shield-checkmark-outline">
      <View>
        <ThongTinDong label="Họ và tên" value={profile.fullName} />
        <ThongTinDong label="Ngày sinh" value={formatDate(profile.dateOfBirth)} />
        <ThongTinDong label="Giới tính" value={mapGioiTinh(profile.gender)} />
        <ThongTinDong label="Quốc tịch" value={profile.nationality} />
        <ThongTinDong label="Quê quán" value={profile.hometown} />
        <ThongTinDong label="Nơi thường trú" value={profile.address} />
        <ThongTinDong label="Ngày cấp" value={formatDate(profile.issueDate)} />
        {profile.expiryDate && <ThongTinDong label="Ngày hết hạn" value={formatDate(profile.expiryDate)} />}
      </View>
      {onReverify && <Button variant="secondary" icon="refresh" title="Bổ sung ảnh hai mặt CCCD" onPress={onReverify} />}
    </Panel>
  );
}

const s = StyleSheet.create({
  verify: { flexDirection: 'row', alignItems: 'center', gap: space.sm, alignSelf: 'flex-start', paddingHorizontal: space.md, paddingVertical: space.sm, borderRadius: radius.md },
  kv: { flexDirection: 'row', gap: space.md, paddingVertical: 6, borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: colors.border },
  kvLabel: { width: 110 },
  kvValue: { flex: 1, fontSize: 15, color: colors.text, textAlign: 'right' },
  picker: { flex: 1, alignItems: 'center', gap: 4, padding: space.md, borderWidth: 1, borderStyle: 'dashed', borderColor: colors.border, borderRadius: radius.md, backgroundColor: colors.surface },
  pickerImg: { width: '100%', aspectRatio: 1.58, borderRadius: radius.sm, backgroundColor: '#eef1f5' },
  input: { minHeight: 64, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, paddingVertical: 8, fontSize: 15, color: colors.text, textAlignVertical: 'top', backgroundColor: colors.surface },
});
