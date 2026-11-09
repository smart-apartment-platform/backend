import { useCallback, useEffect, useMemo, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { householdsApi, type Household, type HouseholdInput, type HouseholdMemberInput, type HouseholdStatus } from '../../../api/households';
import { apartmentsApi, type Apartment } from '../../../api/apartments';
import { ApiError } from '../../../api/client';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, HopThoai, LoadingState, Panel, Screen,
  colors, confirm, radius, space, text, toast, type Tone,
} from '../../../ui';

const TODAY = new Date().toISOString().slice(0, 10);
const STATUS_LABEL: Record<HouseholdStatus, string> = { APPROVED: 'Đã duyệt', PENDING: 'Chờ duyệt', MOVED_OUT: 'Đã chuyển đi' };
const STATUS_TONE: Record<HouseholdStatus, Tone> = { APPROVED: 'success', PENDING: 'warning', MOVED_OUT: 'neutral' };
const STATUS_OPTIONS: { value: HouseholdStatus; label: string }[] = [
  { value: 'PENDING', label: 'Chờ duyệt' },
  { value: 'APPROVED', label: 'Đã duyệt' },
  { value: 'MOVED_OUT', label: 'Đã chuyển đi' },
];
const RELATIONS = ['Chủ hộ', 'Vợ/chồng', 'Con', 'Cha/mẹ', 'Người thân', 'Khác'];

function errorText(error: unknown) {
  return error instanceof ApiError ? error.detail : error instanceof Error ? error.message : 'Không kết nối được máy chủ.';
}

function newMember(relation = 'Chủ hộ'): HouseholdMemberInput {
  return { name: '', relation, dob: TODAY, phone: '', job: '' };
}

function HouseholdFormModal({ household, apartments, onClose, onSaved }: { household?: Household; apartments: Apartment[]; onClose: () => void; onSaved: (value: Household) => void }) {
  const isEdit = !!household;
  const [form, setForm] = useState<HouseholdInput>({
    apartment: household?.apartment ?? '',
    moveInDate: household?.moveInDate ?? TODAY,
    status: household?.status ?? 'PENDING',
    members: household?.members.map(member => ({ name: member.name, relation: member.relation, dob: member.dob, phone: member.phone ?? '', job: member.job ?? '' })) ?? [newMember()],
  });
  // Mobile chọn tòa trước để danh sách căn hộ không quá dài (web dùng một <select> chung).
  const [block, setBlock] = useState(() => apartments.find(a => a.number === household?.apartment)?.block ?? '');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const updateMember = (index: number, patch: Partial<HouseholdMemberInput>) => setForm(current => ({ ...current, members: current.members.map((member, i) => i === index ? { ...member, ...patch } : member) }));
  const addMember = () => setForm(current => ({ ...current, members: [...current.members, newMember('Người thân')] }));
  const removeMember = (index: number) => setForm(current => ({ ...current, members: current.members.filter((_, i) => i !== index) }));

  const blocks = Array.from(new Set(apartments.map(a => a.block))).filter(Boolean).sort();
  const apartmentOptions = apartments.filter(a => a.block === block);

  async function submit() {
    setSaving(true); setError('');
    try {
      if (!form.apartment.trim() || !form.moveInDate) throw new Error('Vui lòng chọn căn hộ và nhập ngày chuyển vào.');
      if (!form.members.length) throw new Error('Hộ gia đình phải có ít nhất một thành viên.');
      if (form.members.filter(member => member.relation === 'Chủ hộ').length !== 1) throw new Error('Hộ gia đình phải có đúng một Chủ hộ.');
      if (form.members.some(member => !member.name.trim() || !member.dob)) throw new Error('Vui lòng nhập họ tên và ngày sinh cho từng thành viên.');
      const payload: HouseholdInput = { ...form, apartment: form.apartment.trim(), members: form.members.map(member => ({ ...member, name: member.name.trim(), phone: member.phone?.trim() || '', job: member.job?.trim() || '' })) };
      const saved = isEdit ? await householdsApi.update(household.id, payload) : await householdsApi.create(payload);
      onSaved(saved); onClose();
    } catch (err) { setError(errorText(err)); }
    finally { setSaving(false); }
  }

  return <HopThoai
    title={isEdit ? 'Chỉnh sửa hộ gia đình' : 'Tạo hộ gia đình'}
    onClose={onClose}
    footer={<>
      <Button title="Hủy" variant="secondary" style={{ flex: 1 }} onPress={onClose} />
      <Button title={saving ? 'Đang lưu…' : isEdit ? 'Lưu thay đổi' : 'Tạo hộ gia đình'} icon="save-outline" style={{ flex: 1 }}
        loading={saving} onPress={() => void submit()} />
    </>}
  >
    <ChonMot label="Tòa nhà" value={block} onChange={v => { setBlock(v); setForm(current => ({ ...current, apartment: '' })); }}
      options={blocks.map(b => ({ value: b, label: `Tòa ${b}` }))} />
    {block
      ? <ChonMot label="Căn hộ *" value={form.apartment} onChange={v => setForm(current => ({ ...current, apartment: v }))}
          options={apartmentOptions.map(apartment => ({ value: apartment.number, label: apartment.number }))} />
      : <Text style={text.muted}>{form.apartment ? `Căn hộ: ${form.apartment}` : 'Căn hộ: chọn tòa nhà trước'}</Text>}
    <Field label="Ngày chuyển vào *" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
      value={form.moveInDate} onChangeText={v => setForm(current => ({ ...current, moveInDate: v }))} />
    <ChonMot label="Trạng thái" value={form.status} options={STATUS_OPTIONS}
      onChange={v => setForm(current => ({ ...current, status: v }))} />

    <View style={s.between}>
      <Text style={text.strong}>Thành viên hộ gia đình ({form.members.length})</Text>
      <Button title="Thêm thành viên" variant="ghost" icon="person-add-outline" onPress={addMember} />
    </View>

    {form.members.map((member, index) => (
      <Panel key={index} title={`Thành viên ${index + 1}`}
        actions={<Pressable onPress={() => removeMember(index)} disabled={form.members.length === 1} hitSlop={8}
          accessibilityLabel={`Xóa thành viên ${index + 1}`} style={{ opacity: form.members.length === 1 ? 0.3 : 1 }}>
          <Ionicons name="trash-outline" size={20} color={colors.danger} />
        </Pressable>}>
        <Field label="Họ tên *" value={member.name} onChangeText={v => updateMember(index, { name: v })} placeholder="Nguyễn Văn A" />
        <ChonMot label="Quan hệ" value={member.relation} onChange={v => updateMember(index, { relation: v })}
          options={RELATIONS.map(relation => ({ value: relation, label: relation }))} />
        <Field label="Ngày sinh *" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
          value={member.dob} onChangeText={v => updateMember(index, { dob: v })} />
        <Field label="Số điện thoại" keyboardType="phone-pad" value={member.phone ?? ''} onChangeText={v => updateMember(index, { phone: v })} placeholder="090..." />
        <Field label="Nghề nghiệp" value={member.job ?? ''} onChangeText={v => updateMember(index, { job: v })} placeholder="Nghề nghiệp" />
      </Panel>
    ))}

    {error ? <Alert tone="danger">{error}</Alert> : null}
  </HopThoai>;
}

function MemberList({ household }: { household: Household }) {
  return <View style={s.memberList}>
    {household.members.map((member, index) => (
      <View key={member.id || `${member.name}-${index}`} style={s.rowCenter}>
        <View style={s.avatar}><Ionicons name={index === 0 ? 'star' : 'person'} size={14} color={colors.primary} /></View>
        <View style={{ flex: 1 }}>
          <Text style={text.strong} numberOfLines={1}>{member.name}</Text>
          <Text style={text.muted}>{member.relation} · {member.dob}{member.phone ? ` · ${member.phone}` : ''}</Text>
        </View>
      </View>
    ))}
  </View>;
}

function StatCard({ label, value, tone }: { label: string; value: number | string; tone: Tone }) {
  const color = tone === 'success' ? colors.success : tone === 'warning' ? colors.warning : colors.primary;
  return <View style={s.stat}>
    <Text style={[text.muted, { fontSize: 12 }]}>{label}</Text>
    <Text style={[s.statValue, { color }]}>{value}</Text>
  </View>;
}

export default function HouseholdManagementPage() {
  const [households, setHouseholds] = useState<Household[]>([]);
  const [apartments, setApartments] = useState<Apartment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<HouseholdStatus | ''>('');
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set());
  const [modal, setModal] = useState<'create' | 'edit' | null>(null);
  const [selected, setSelected] = useState<Household | undefined>();

  const load = useCallback(async () => {
    setLoading(true); setError('');
    try { const [nextHouseholds, nextApartments] = await Promise.all([householdsApi.list(), apartmentsApi.list()]); setHouseholds(nextHouseholds); setApartments(nextApartments); }
    catch (err) { setError(errorText(err)); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { void load(); }, [load]);

  const filtered = useMemo(() => {
    const keyword = search.trim().toLowerCase();
    return households.filter(household =>
      (!statusFilter || household.status === statusFilter) &&
      (!keyword || household.apartment.toLowerCase().includes(keyword) || household.headName.toLowerCase().includes(keyword) || household.members.some(member => member.name.toLowerCase().includes(keyword))));
  }, [households, search, statusFilter]);
  const apartmentMap = useMemo(() => new Map(apartments.map(apartment => [apartment.number, apartment])), [apartments]);
  const totalMembers = households.reduce((total, household) => total + household.members.length, 0);
  const pending = households.filter(household => household.status === 'PENDING').length;

  function saved(value: Household) { setHouseholds(current => current.some(item => item.id === value.id) ? current.map(item => item.id === value.id ? value : item) : [value, ...current]); toast(modal === 'edit' ? 'Đã cập nhật hộ gia đình.' : 'Đã tạo hộ gia đình.'); }
  async function remove(household: Household) {
    const ok = await confirm({
      title: `Xóa hồ sơ hộ tại căn hộ ${household.apartment}?`,
      message: 'Toàn bộ danh sách thành viên của hộ sẽ bị xóa theo hồ sơ này.',
      confirmText: 'Xác nhận xóa',
      danger: true,
    });
    if (!ok) return;
    try {
      await householdsApi.remove(household.id);
      setHouseholds(current => current.filter(item => item.id !== household.id));
      toast('Đã xóa hộ gia đình.');
    } catch (err) { toast(errorText(err), 'Lỗi'); }
  }
  const toggle = (id: string) => setExpanded(current => { const next = new Set(current); if (next.has(id)) next.delete(id); else next.add(id); return next; });
  const openCreate = () => { setSelected(undefined); setModal('create'); };

  return <Screen onRefresh={() => void load()} refreshing={loading && households.length > 0}>
    {modal === 'create' && <HouseholdFormModal apartments={apartments} onClose={() => setModal(null)} onSaved={saved} />}
    {modal === 'edit' && selected && <HouseholdFormModal household={selected} apartments={apartments} onClose={() => setModal(null)} onSaved={saved} />}

    <Text style={text.muted}>Quản lý hồ sơ cư trú, chủ hộ và thành viên theo từng căn hộ.</Text>
    <Button title="Tạo hộ gia đình" icon="add" onPress={openCreate} />

    <View style={s.row}>
      <StatCard label="Hộ gia đình" value={loading ? '—' : households.length} tone="primary" />
      <StatCard label="Tổng thành viên" value={loading ? '—' : totalMembers} tone="success" />
      <StatCard label="Hồ sơ chờ duyệt" value={loading ? '—' : pending} tone="warning" />
    </View>

    <Field label="Tìm kiếm" placeholder="Tìm căn hộ, chủ hộ hoặc thành viên…" value={search} onChangeText={setSearch} autoCorrect={false} />
    <ChonMot label="Trạng thái" value={statusFilter} onChange={setStatusFilter}
      options={[{ value: '' as const, label: 'Tất cả trạng thái' }, ...STATUS_OPTIONS]} />
    <Text style={text.muted}>{filtered.length} hồ sơ</Text>

    {error && !loading ? (
      <Alert tone="danger" title="Không tải được danh sách hộ gia đình"
        action={<Button title="Thử lại" variant="secondary" icon="refresh" onPress={() => void load()} />}>{error}</Alert>
    ) : loading ? (
      <Panel><LoadingState label="Đang tải hộ gia đình…" /></Panel>
    ) : !filtered.length ? (
      <Panel>
        {search || statusFilter
          ? <EmptyState icon="people-outline" title="Không tìm thấy hồ sơ phù hợp" description="Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc." />
          : <EmptyState icon="people-outline" title="Chưa có hộ gia đình" description="Hãy tạo hồ sơ hộ gia đình đầu tiên." action={<Button title="Tạo hộ gia đình" icon="add" onPress={openCreate} />} />}
      </Panel>
    ) : (
      filtered.map(household => {
        const apartment = apartmentMap.get(household.apartment);
        const isOpen = expanded.has(household.id);
        return <Panel key={household.id}>
          <View style={s.rowCenter}>
            <View style={{ flex: 1 }}>
              <Text style={text.h2}>{household.apartment}</Text>
              <Text style={text.muted}>Tòa {apartment?.block ?? '—'}{apartment ? ` · ${apartment.area} m² · ${apartment.bedrooms} PN` : ''}</Text>
            </View>
            <Badge tone={STATUS_TONE[household.status]}>{STATUS_LABEL[household.status]}</Badge>
          </View>
          <Text style={text.body}>Chủ hộ: {household.headName}</Text>
          <Text style={text.muted}>{household.members.length} người · Chuyển vào {household.moveInDate}</Text>
          {isOpen && <MemberList household={household} />}
          <View style={s.row}>
            <Button title={isOpen ? 'Thu gọn' : 'Thành viên'} variant="secondary" icon={isOpen ? 'chevron-up' : 'chevron-down'} style={{ flex: 1 }}
              onPress={() => toggle(household.id)} />
            <Button title="Sửa" variant="secondary" icon="create-outline" style={{ flex: 1 }}
              onPress={() => { setSelected(household); setModal('edit'); }} />
            <Button title="Xóa" variant="danger" icon="trash-outline" style={{ flex: 1 }}
              onPress={() => void remove(household)} />
          </View>
        </Panel>;
      })
    )}
  </Screen>;
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', gap: space.sm },
  rowCenter: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  between: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: space.sm },
  stat: { flex: 1, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.sm, gap: 2 },
  statValue: { fontSize: 20, fontWeight: '700' },
  memberList: { gap: space.sm, backgroundColor: colors.bg, borderRadius: radius.md, padding: space.sm },
  avatar: { width: 28, height: 28, borderRadius: 14, backgroundColor: colors.primaryLight, alignItems: 'center', justifyContent: 'center' },
});
