import { useEffect, useState } from 'react';
import { View } from 'react-native';
import { residentPortalApi, type ResidentApartmentView } from '../../api/residentPortal';
import { residentsApi, type ResidentProfile } from '../../api/residents';
import { Alert, Button, EmptyState, Field, InfoRow, LoadingState, Panel, Screen, space, toast } from '../../ui';
import { LoiChao } from '../../features/tong-quan/LoiChao';
import { useCongCuDan } from '../../features/tong-quan/useCongCuDan';
import { dateText, statusLabel } from '../../features/tong-quan/dinhDang';

/** Thông tin căn hộ của cư dân — port từ web ResidentApartmentPage. */
export default function CanHoScreen() {
  const { profile, data, loading, refreshing, error, reload, refresh } = useCongCuDan(residentPortalApi.apartment);

  return (
    <Screen refreshing={refreshing} onRefresh={() => void refresh()}>
      <LoiChao profile={profile} />
      {error ? <Alert tone="danger" title="Không tải được dữ liệu"
        action={<Button title="Thử lại" icon="refresh" variant="secondary" loading={loading} onPress={() => void reload()} />}>{error}</Alert> : null}
      {loading ? <LoadingState label="Đang tải không gian cư dân…" /> : <Apartment data={data} profile={profile} />}
    </Screen>
  );
}

function Apartment({ data, profile }: { data: ResidentApartmentView | null; profile: ResidentProfile | null }) {
  const a = data?.apartment;
  return (
    <>
      <Panel title="Thông tin căn hộ" icon="business-outline">
        {a ? <View>
          {([['Mã căn hộ', a.code], ['Tòa nhà', a.block], ['Tầng', a.floor], ['Trạng thái', statusLabel(a.status)], ['Diện tích', `${a.areaSqm} m²`], ['Phòng ngủ', a.bedrooms], ['Phòng tắm', a.bathrooms], ['Chủ hộ', profile?.fullName ?? '—'], ['Ngày nhận nhà', a.moveInDate ? dateText(a.moveInDate) : '—']] as const)
            .map(([l, v]) => <InfoRow key={l} label={l} value={String(v)} />)}
        </View> : <EmptyState icon="business-outline" title="Chưa có dữ liệu căn hộ trong hệ thống" description="Liên hệ ban quản lý để được cập nhật." />}
      </Panel>
      <ContactPanel profile={profile} />
    </>
  );
}

function ContactPanel({ profile }: { profile: ResidentProfile | null }) {
  const [shown, setShown] = useState(profile);
  const [editing, setEditing] = useState(false);
  const [profileForm, setProfileForm] = useState({ name: profile?.fullName ?? '', phone: profile?.phone ?? '', email: profile?.email ?? '' });
  const [message, setMessage] = useState('');
  const [saving, setSaving] = useState(false);
  useEffect(() => { setShown(profile); setProfileForm({ name: profile?.fullName ?? '', phone: profile?.phone ?? '', email: profile?.email ?? '' }); }, [profile]);

  async function saveProfile() {
    // Web dựa vào kiểm tra của trình duyệt (required, pattern 0[0-9]{9}) — mobile tự kiểm.
    if (!profileForm.name.trim()) { setMessage('Vui lòng nhập họ tên.'); return; }
    if (profileForm.phone && !/^0[0-9]{9}$/.test(profileForm.phone)) { setMessage('Số điện thoại gồm 10 số, bắt đầu bằng 0.'); return; }
    setSaving(true); setMessage('');
    try { setShown(await residentsApi.updateMe({ name: profileForm.name, phone: profileForm.phone, email: profileForm.email })); setEditing(false); toast('Đã cập nhật thông tin liên hệ.'); }
    catch (err) { setMessage(err instanceof Error ? err.message : 'Không thể cập nhật hồ sơ.'); }
    finally { setSaving(false); }
  }

  function cancelEdit() {
    setEditing(false); setMessage('');
    setProfileForm({ name: shown?.fullName ?? '', phone: shown?.phone ?? '', email: shown?.email ?? '' });
  }

  return (
    <Panel title={editing ? 'Sửa thông tin liên hệ' : 'Thông tin liên hệ'} icon="person-outline"
      actions={!editing ? <Button title="Chỉnh sửa" icon="create-outline" variant="secondary" style={{ minHeight: 34, paddingHorizontal: space.md }}
        onPress={() => { setMessage(''); setEditing(true); }} /> : null}>
      {editing ? <View style={{ gap: space.md }}>
        <Field label="Họ tên" value={profileForm.name} onChangeText={name => setProfileForm({ ...profileForm, name })} />
        <Field label="Số điện thoại" hint="10 số, bắt đầu bằng 0" keyboardType="phone-pad" maxLength={10}
          value={profileForm.phone} onChangeText={phone => setProfileForm({ ...profileForm, phone })} />
        <Field label="Email" keyboardType="email-address" autoCapitalize="none" autoComplete="email" error={message}
          value={profileForm.email} onChangeText={email => setProfileForm({ ...profileForm, email })} />
        <View style={{ flexDirection: 'row', gap: space.sm }}>
          <Button title="Hủy" variant="secondary" onPress={cancelEdit} style={{ flex: 1 }} />
          <Button title={saving ? 'Đang lưu…' : 'Lưu thay đổi'} loading={saving} onPress={() => void saveProfile()} style={{ flex: 1 }} />
        </View>
      </View> : <View>
        <InfoRow label="Họ tên" value={shown?.fullName || '—'} />
        <InfoRow label="Số điện thoại" value={shown?.phone || '—'} />
        <InfoRow label="Email" value={shown?.email || '—'} />
      </View>}
    </Panel>
  );
}
