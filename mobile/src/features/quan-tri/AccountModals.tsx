import { useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { usersApi, type Account } from '../../api/users';
import { apartmentsApi, type Apartment } from '../../api/apartments';
import { Alert, Badge, Button, ChonMot, Field, HopThoai, InfoRow, colors, type Tone } from '../../ui';
import { PasswordPolicyHint } from '../ca-nhan/PasswordPolicyHint';
import { loiMatKhau } from '../ca-nhan/passwordPolicy';
import { doiLoi } from './accountUtils';

/* Hộp thoại của trang Quản lý tài khoản: xem chi tiết, sửa, tạo mới. */

const ROLE_TONE: Record<string, Tone> = { ADMIN: 'danger', MANAGER: 'warning', RESIDENT: 'success', SECURITY: 'primary' };

export function RoleBadge({ role }: { role: string }) {
  return <Badge tone={ROLE_TONE[role] ?? 'neutral'}>{role}</Badge>;
}

export function StatusBadge({ status, lockedUntil }: { status: string; lockedUntil?: string | null }) {
  const a = status === 'ACTIVE';
  return (
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 4 }}>
      <Badge tone={a ? 'success' : 'danger'}>{a ? 'Active' : 'Locked'}</Badge>
      {lockedUntil && <TamKhoaBadge lockedUntil={lockedUntil} />}
    </View>
  );
}

/** Khóa tạm do đăng nhập sai nhiều lần (#7) — khác với khóa hẳn (enabled = false). */
export function TamKhoaBadge({ lockedUntil }: { lockedUntil: string }) {
  const d = new Date(lockedUntil);
  const gio = d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' });
  const homNay = d.toDateString() === new Date().toDateString();
  return <Badge tone="warning">Tạm khóa đến {homNay ? gio : `${gio} ${d.toLocaleDateString('vi-VN')}`}</Badge>;
}

const ROLE_OPTIONS: { value: Account['role']; label: string }[] = [
  { value: 'ADMIN', label: 'ADMIN – Quản trị viên' },
  { value: 'MANAGER', label: 'MANAGER – Ban quản lý' },
  { value: 'RESIDENT', label: 'RESIDENT – Cư dân' },
  { value: 'SECURITY', label: 'SECURITY – Bảo vệ' },
];

/* ─────────────────────── Chi tiết ─────────────────────── */
export function DetailModal({ account, onClose, onEdit }: { account: Account; onClose: () => void; onEdit: () => void }) {
  const fields: { label: string; value: string }[] = [
    { label: 'ID tài khoản', value: account.id },
    { label: 'Tên đăng nhập', value: account.username },
    { label: 'Họ và tên', value: account.fullName },
    { label: 'Email', value: account.email || '—' },
    { label: 'Vai trò', value: account.role },
    { label: 'Ngày tạo', value: account.createdAt },
    { label: 'Trạng thái', value: account.status === 'ACTIVE' ? 'Đang hoạt động' : 'Bị khóa' },
    ...(account.lockedUntil ? [{ label: 'Tạm khóa đăng nhập đến', value: new Date(account.lockedUntil).toLocaleString('vi-VN') }] : []),
  ];

  return (
    <HopThoai title="Chi tiết tài khoản" onClose={onClose}
      footer={<>
        <Button title="Đóng" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title="Chỉnh sửa" icon="create-outline" onPress={onEdit} style={{ flex: 1 }} />
      </>}>
      <View style={{ gap: 4 }}>
        <Text style={{ fontSize: 18, fontWeight: '700', color: colors.text }}>{account.username}</Text>
        <Text style={{ color: colors.textSecondary }}>{account.fullName}</Text>
        <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6 }}>
          <RoleBadge role={account.role} />
          <StatusBadge status={account.status} lockedUntil={account.lockedUntil} />
        </View>
      </View>
      <View>
        {fields.map(f => <InfoRow key={f.label} label={f.label} value={f.value} />)}
      </View>
    </HopThoai>
  );
}

/* ─────────────────────── Chỉnh sửa ─────────────────────── */
export function EditModal({ account, onClose, onSave }: { account: Account; onClose: () => void; onSave: (updated: Account) => void }) {
  const [form, setForm] = useState({
    fullName: account.fullName, email: account.email, role: account.role, status: account.status,
  });
  const [saving, setSaving] = useState(false);
  const [loi, setLoi] = useState('');

  const handleSubmit = async () => {
    if (!form.fullName.trim()) { setLoi('Vui lòng nhập họ và tên.'); return; }
    setSaving(true);
    setLoi('');
    try {
      onSave(await usersApi.update(account.id, form));
      onClose();
    } catch (err) {
      // Backend chặn những thao tác tự khóa mình ra ngoài hệ thống (hạ vai trò của
      // quản trị viên cuối cùng chẳng hạn) — phải cho người dùng thấy lý do.
      setLoi(doiLoi(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <HopThoai title="Chỉnh sửa tài khoản" onClose={onClose}
      footer={<>
        <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title={saving ? 'Đang lưu...' : 'Lưu thay đổi'} icon="save-outline" loading={saving} onPress={() => void handleSubmit()} style={{ flex: 1 }} />
      </>}>
      <Field label="ID tài khoản" value={account.id} editable={false} />
      {/* Không cho đổi: mọi dịch vụ khác tham chiếu tài khoản qua id, nhưng tên
          đăng nhập là thứ người dùng ghi nhớ — đổi ngầm gây nhầm lẫn. */}
      <Field label="Tên đăng nhập" value={account.username} editable={false} hint="Không đổi được tên đăng nhập." />
      <Field label="Họ và tên *" value={form.fullName} onChangeText={v => setForm(f => ({ ...f, fullName: v }))} />
      <Field label="Email" placeholder="vidu@srp.local" keyboardType="email-address" autoCapitalize="none" value={form.email}
        onChangeText={v => setForm(f => ({ ...f, email: v }))} />
      <ChonMot label="Vai trò" value={form.role} options={ROLE_OPTIONS} onChange={v => setForm(f => ({ ...f, role: v }))} />
      <ChonMot label="Trạng thái" value={form.status}
        options={[{ value: 'ACTIVE', label: 'Hoạt động' }, { value: 'LOCKED', label: 'Bị khóa' }]}
        onChange={v => setForm(f => ({ ...f, status: v }))} />
      {loi ? <Alert tone="danger">{loi}</Alert> : null}
    </HopThoai>
  );
}

/* ─────────────────────── Tạo mới ─────────────────────── */
export function CreateModal({ onClose, onCreate, defaultRole = 'RESIDENT' }: { onClose: () => void; onCreate: (acc: Account) => void; defaultRole?: Account['role'] }) {
  const [form, setForm] = useState({
    username: '', password: '', fullName: '', email: '', role: defaultRole,
    idCard: '', block: '', roomNumber: '', gender: 'MALE', apartmentCode: '',
  });
  const [saving, setSaving] = useState(false);
  const [loi, setLoi] = useState('');
  const [apartments, setApartments] = useState<Apartment[]>([]);

  useEffect(() => {
    apartmentsApi.list().then(setApartments).catch(console.error);
  }, []);

  const handleSubmit = async () => {
    setLoi('');
    // Thay `required` của form web.
    const thieu = !form.username.trim() || !form.password || !form.fullName.trim()
      || (form.role === 'RESIDENT' && (!form.idCard.trim() || !form.block || !form.roomNumber));
    if (thieu) { setLoi('Vui lòng điền đủ các trường bắt buộc (*).'); return; }
    const loiMk = loiMatKhau(form.password, form.username);
    if (loiMk) { setLoi(loiMk); return; }
    setSaving(true);
    try {
      const apartmentCode = form.role === 'RESIDENT' ? `${form.block}-${form.roomNumber}` : undefined;
      const payload = {
        username: form.username,
        password: form.password,
        fullName: form.fullName,
        email: form.email,
        role: form.role,
        ...(form.role === 'RESIDENT' && {
          idCard: form.idCard,
          block: form.block,
          apartmentCode,
          gender: form.gender || 'MALE',
        }),
      };
      onCreate(await usersApi.create(payload));
      onClose();
    } catch (err) {
      setLoi(doiLoi(err));   // trùng username, sai định dạng email, mật khẩu ngắn...
    } finally {
      setSaving(false);
    }
  };

  const blocks = Array.from(new Set(apartments.map(a => a.block))).sort();
  const phong = apartments.filter(a => a.block === form.block).map(a => a.number.split('-')[1] || a.number);

  return (
    <HopThoai title="Tạo tài khoản mới" onClose={onClose}
      footer={<>
        <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title={saving ? 'Đang tạo...' : 'Tạo tài khoản'} icon="add" loading={saving} onPress={() => void handleSubmit()} style={{ flex: 1 }} />
      </>}>
      <Field label="Tên đăng nhập *" placeholder="VD: nguyen_van_a" autoCapitalize="none" autoCorrect={false} value={form.username}
        onChangeText={v => setForm(f => ({ ...f, username: v }))} />
      <Field label="Mật khẩu *" placeholder="Ít nhất 8 ký tự" secureTextEntry autoCapitalize="none" value={form.password}
        onChangeText={v => setForm(f => ({ ...f, password: v }))} />
      <PasswordPolicyHint password={form.password} username={form.username} />
      <Field label="Họ và tên *" placeholder="VD: Nguyễn Văn A" value={form.fullName}
        onChangeText={v => setForm(f => ({ ...f, fullName: v }))} />
      <Field label="Email" placeholder="vidu@srp.local" keyboardType="email-address" autoCapitalize="none" value={form.email}
        onChangeText={v => setForm(f => ({ ...f, email: v }))} />
      <ChonMot label="Vai trò" value={form.role} options={ROLE_OPTIONS} onChange={v => setForm(f => ({ ...f, role: v }))} />

      {form.role === 'RESIDENT' && (
        <View style={{ gap: 12, borderTopWidth: 1, borderTopColor: colors.border, paddingTop: 12 }}>
          <Text style={{ fontSize: 13, fontWeight: '700', color: colors.textSecondary }}>Thông tin cư dân (bắt buộc)</Text>
          <Field label="Số CCCD *" placeholder="Nhập 12 số CCCD" keyboardType="number-pad" value={form.idCard}
            onChangeText={v => setForm(f => ({ ...f, idCard: v }))} />
          {blocks.length > 0
            ? <ChonMot label="Block *" value={form.block} options={blocks.map(b => ({ value: b, label: b }))}
                onChange={v => setForm(f => ({ ...f, block: v, roomNumber: '' }))} />
            : <Text style={{ color: colors.textMuted }}>Chưa có căn hộ nào.</Text>}
          {!!form.block && (
            <ChonMot label={`Số phòng * (${form.block}-…)`} value={form.roomNumber} options={phong.map(r => ({ value: r, label: r }))}
              onChange={v => setForm(f => ({ ...f, roomNumber: v }))} />
          )}
          <ChonMot label="Giới tính *" value={form.gender}
            options={[{ value: 'MALE', label: 'Nam' }, { value: 'FEMALE', label: 'Nữ' }]}
            onChange={v => setForm(f => ({ ...f, gender: v }))} />
        </View>
      )}

      {loi ? <Alert tone="danger">{loi}</Alert> : null}
    </HopThoai>
  );
}
