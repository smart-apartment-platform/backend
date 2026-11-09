import { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { apartmentsApi, type Apartment } from '../../../api/apartments';
import { excelApi } from '../../../api/excel';
import { ExcelImportModal } from '../../../components/ExcelImportModal';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, HopThoai, InfoRow, LoadingState, Panel, Screen,
  colors, confirm, radius, space, text, toast, type IconName, type Tone,
} from '../../../ui';
import { doiLoi } from '../../../features/can-ho-ql/leaseShared';

/* ─── Status config ─── */
const STATUS_CFG: Record<Apartment['status'], { label: string; tone: Tone; color: string; icon: IconName }> = {
  OCCUPIED:    { label: 'Đã có người ở', tone: 'primary', color: colors.primary, icon: 'people-outline' },
  VACANT:      { label: 'Còn trống',     tone: 'success', color: colors.success, icon: 'home-outline' },
  MAINTENANCE: { label: 'Đang bảo trì',  tone: 'warning', color: colors.warning, icon: 'construct-outline' },
};

const BLOCKS = ['A1', 'B2', 'C3', 'D4'];
// Màu nhận diện tòa: tông trầm, đủ khác nhau giữa bốn tòa.
const BLOCK_COLORS: Record<string, string> = { A1: '#2f5d9c', B2: '#7b4b94', C3: '#2f7d6d', D4: '#a3672a' };
const mauToa = (block: string) => BLOCK_COLORS[block] ?? colors.primary;

/* ─── Apartment Card ─── */
function ApartmentCard({ apt, onPress }: { apt: Apartment; onPress: () => void }) {
  const cfg = STATUS_CFG[apt.status];
  return (
    <Pressable onPress={onPress} style={({ pressed }) => [s.card, { borderLeftColor: mauToa(apt.block) }, pressed && { opacity: 0.8 }]}
      accessibilityLabel={`Căn ${apt.number}, tòa ${apt.block}, tầng ${apt.floor}, ${cfg.label}`}>
      <View style={s.cardHead}>
        <View style={{ flex: 1 }}>
          <Text style={[s.blockTag, { color: mauToa(apt.block) }]}>Tòa {apt.block}</Text>
          <Text style={s.aptNumber}>{apt.number}</Text>
          <Text style={text.muted}>Tầng {apt.floor}</Text>
        </View>
        <View style={{ alignItems: 'flex-end', gap: 6 }}>
          <Badge tone={cfg.tone}>{cfg.label}</Badge>
          <Text style={s.fee}>{apt.monthlyFee.toLocaleString()}k</Text>
        </View>
      </View>
      <Text style={text.muted}>{apt.area}m² · {apt.bedrooms} PN · {apt.bathrooms} WC</Text>
      {apt.residentName && (
        <View style={s.resident}><Ionicons name="people-outline" size={13} color={colors.textSecondary} /><Text style={s.residentText}>{apt.residentName}</Text></View>
      )}
    </Pressable>
  );
}

/* ─── Chi tiết căn (thay khung bên phải của web) ─── */
function ChiTietCanHo({ apt, onEdit, onDelete, onClose }: { apt: Apartment; onEdit: () => void; onDelete: () => void; onClose: () => void }) {
  const cfg = STATUS_CFG[apt.status];
  return (
    <HopThoai title={`Căn ${apt.number}`} onClose={onClose} footer={<>
      <Button title="Chỉnh sửa" variant="secondary" icon="create-outline" onPress={onEdit} style={{ flex: 1 }} />
      <Button title="Xóa" variant="danger" icon="trash-outline" onPress={onDelete} />
    </>}>
      <Text style={text.muted}>Tòa {apt.block} · Tầng {apt.floor}</Text>
      <Panel>
        <View style={s.statusRow}>
          <Ionicons name={cfg.icon} size={20} color={cfg.color} />
          <Text style={text.muted}>Trạng thái</Text>
          <Badge tone={cfg.tone}>{cfg.label}</Badge>
        </View>
        {apt.residentName && <InfoRow label="Cư dân" value={apt.residentName} />}
        <InfoRow label="Diện tích" value={`${apt.area} m²`} />
        <InfoRow label="Phòng ngủ" value={`${apt.bedrooms} phòng`} />
        <InfoRow label="Nhà vệ sinh" value={`${apt.bathrooms} phòng`} />
        <InfoRow label="Phí hàng tháng" value={`${apt.monthlyFee.toLocaleString()}k`} />
      </Panel>
      {apt.note ? <Alert tone="warning">{apt.note}</Alert> : null}
      <Button title="Đóng" variant="ghost" onPress={onClose} />
    </HopThoai>
  );
}

/* ─── Form Modal ─── */
type NumberField = 'floor' | 'area' | 'bedrooms' | 'bathrooms' | 'monthlyFee';
const NUMBER_FIELDS: { k: NumberField; l: string }[] = [
  { k: 'floor', l: 'Tầng' },
  { k: 'area', l: 'Diện tích (m²)' },
  { k: 'bedrooms', l: 'Phòng ngủ' },
  { k: 'bathrooms', l: 'Nhà vệ sinh' },
  { k: 'monthlyFee', l: 'Phí tháng (nghìn VND)' },
];

function ApartmentFormModal({ apt, onClose, onSave }: { apt?: Apartment; onClose: () => void; onSave: (a: Apartment) => void }) {
  const isEdit = !!apt;
  const initialRoomCode = isEdit && apt.number.startsWith(apt.block + '-')
    ? apt.number.substring(apt.block.length + 1)
    : (isEdit ? apt.number : '');

  const [form, setForm] = useState({
    roomCode: initialRoomCode,
    block: apt?.block ?? 'A1',
    floor: String(apt?.floor ?? 1),
    area: String(apt?.area ?? 65),
    bedrooms: String(apt?.bedrooms ?? 2),
    bathrooms: String(apt?.bathrooms ?? 1),
    status: apt?.status ?? 'VACANT' as Apartment['status'],
    monthlyFee: String(apt?.monthlyFee ?? 3500),
    note: apt?.note ?? '',
  });
  const [saving, setSaving] = useState(false);
  const [loi, setLoi] = useState('');
  const set = (k: string, v: string) => setForm(f => ({ ...f, [k]: v }));

  const handleSubmit = async () => {
    // Thay `required min={1}` của web.
    if (!form.roomCode.trim()) { setLoi('Vui lòng nhập mã căn hộ.'); return; }
    const sai = NUMBER_FIELDS.find(f => !(Number(form[f.k]) >= 1));
    if (sai) { setLoi(`${sai.l} phải là số từ 1 trở lên.`); return; }
    setSaving(true);
    setLoi('');
    try {
      const number = `${form.block}-${form.roomCode}`;
      const data = { ...form, number, floor: Number(form.floor), area: Number(form.area), bedrooms: Number(form.bedrooms), bathrooms: Number(form.bathrooms), monthlyFee: Number(form.monthlyFee) };
      onSave(isEdit ? await apartmentsApi.update(apt!.id, data) : await apartmentsApi.create(data));
      onClose();
    } catch (err) {
      setLoi(doiLoi(err));   // trùng mã căn, sai định dạng mã, thiếu quyền ghi...
    } finally { setSaving(false); }
  };

  return (
    <HopThoai
      title={isEdit ? `Chỉnh sửa căn hộ ${apt?.number}` : 'Thêm căn hộ mới'}
      onClose={onClose}
      footer={<>
        <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title={saving ? 'Đang lưu...' : isEdit ? 'Lưu thay đổi' : 'Thêm căn hộ'} icon="save-outline" loading={saving}
          onPress={() => void handleSubmit()} style={{ flex: 1 }} />
      </>}
    >
      {isEdit ? (
        <Field label="Tòa nhà" value={form.block} editable={false} />
      ) : (
        <ChonMot label="Tòa nhà *" value={form.block} options={BLOCKS.map(v => ({ value: v, label: v }))} onChange={v => set('block', v)} />
      )}
      <Field label={`Mã căn hộ * (${form.block}-…)`} placeholder="VD: 101" value={form.roomCode} onChangeText={v => set('roomCode', v)}
        editable={!isEdit} hint={isEdit ? 'Không đổi được mã căn sau khi tạo.' : undefined} />

      {NUMBER_FIELDS.map(f => (
        <Field key={f.k} label={`${f.l} *`} keyboardType="decimal-pad" value={form[f.k]} onChangeText={v => set(f.k, v)} />
      ))}

      <Pressable style={s.check} onPress={() => set('status', form.status === 'MAINTENANCE' ? 'VACANT' : 'MAINTENANCE')}>
        <Ionicons name={form.status === 'MAINTENANCE' ? 'checkbox' : 'square-outline'} size={22} color={colors.primary} />
        <Text style={text.body}>Đang bảo trì</Text>
      </Pressable>
      <Text style={text.muted}>Có người ở / Trống do hệ thống tự tính từ danh bạ cư dân, không đặt tay được.</Text>

      <Field label="Ghi chú" placeholder="VD: Đang sửa chữa hệ thống điện" value={form.note} onChangeText={v => set('note', v)} />

      {loi ? <Alert tone="danger">{loi}</Alert> : null}
    </HopThoai>
  );
}

/* ─── Main Page ─── */
export default function ApartmentManagementPage() {
  const [apts, setApts] = useState<Apartment[]>([]);
  const [loading, setLoading] = useState(true);
  const [selected, setSelected] = useState<Apartment | null>(null);
  const [search, setSearch] = useState('');
  const [blockFilter, setBlockFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [modal, setModal] = useState<'create' | 'edit' | 'import' | null>(null);
  const [exporting, setExporting] = useState(false);
  const [loiTrang, setLoiTrang] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setLoiTrang('');
    try {
      setApts(await apartmentsApi.list());
    } catch (err) {
      setLoiTrang(doiLoi(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const filtered = apts.filter(a =>
    (a.number.toLowerCase().includes(search.toLowerCase()) || (a.residentName ?? '').toLowerCase().includes(search.toLowerCase())) &&
    (blockFilter ? a.block === blockFilter : true) &&
    (statusFilter ? a.status === statusFilter : true)
  );

  const handleSave = (a: Apartment) => {
    setApts(prev => {
      const idx = prev.findIndex(x => x.id === a.id);
      return idx >= 0 ? prev.map(x => x.id === a.id ? a : x) : [a, ...prev];
    });
    if (selected?.id === a.id) setSelected(a);
    toast(modal === 'edit' ? 'Đã cập nhật căn hộ thành công.' : 'Đã thêm căn hộ mới.');
  };

  const handleDelete = async (apt: Apartment) => {
    const ok = await confirm({
      title: `Xóa căn hộ "${apt.number}"?`,
      message: 'Hành động này không thể hoàn tác.',
      confirmText: 'Xác nhận xóa',
      danger: true,
    });
    if (!ok) return;
    try {
      await apartmentsApi.remove(apt.id);
      setApts(prev => prev.filter(a => a.id !== apt.id));
      setSelected(null);
      toast('Đã xóa căn hộ thành công.');
    } catch (err) {
      // Backend chặn xóa căn đang có người cư trú.
      toast(doiLoi(err), 'Lỗi');
    }
  };

  const xuatExcel = async () => {
    setExporting(true);
    try {
      await excelApi.tai('/residence/apartments/export.xlsx', `can-ho_${new Date().toISOString().slice(0, 10)}.xlsx`);
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    } finally {
      setExporting(false);
    }
  };

  const occupiedCount = apts.filter(a => a.status === 'OCCUPIED').length;
  const vacantCount = apts.filter(a => a.status === 'VACANT').length;
  const maintCount = apts.filter(a => a.status === 'MAINTENANCE').length;
  const occupancyRate = apts.length ? Math.round((occupiedCount / apts.length) * 100) : 0;
  const pct = (n: number) => (apts.length ? (n / apts.length) * 100 : 0);

  return (
    <Screen onRefresh={() => void load()} refreshing={loading && apts.length > 0}>
      {/* Modals */}
      {modal === 'create' && <ApartmentFormModal onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'edit' && selected && <ApartmentFormModal apt={selected} onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'import' && (
        <ExcelImportModal title="Nhập căn hộ từ Excel"
          importPath="/residence/apartments/import" templatePath="/residence/apartments/import-template.xlsx" templateFileName="mau-nhap-can-ho.xlsx"
          description="Khớp theo Mã căn hộ: đã có thì cập nhật, chưa có thì tạo mới. Trạng thái ghi Đang ở / Trống / Bảo trì."
          onClose={() => setModal(null)} onDone={() => { setSelected(null); void load(); }} />
      )}
      {selected && modal === null && (
        <ChiTietCanHo apt={selected} onEdit={() => setModal('edit')} onDelete={() => void handleDelete(selected)} onClose={() => setSelected(null)} />
      )}

      <Text style={text.muted}>Tổng quan tình trạng toàn bộ căn hộ trong tòa nhà.</Text>
      <View style={s.actions}>
        <Button title="Xuất Excel" variant="secondary" icon="download-outline" loading={exporting} onPress={() => void xuatExcel()} style={{ flex: 1 }} />
        <Button title="Nhập Excel" variant="secondary" icon="cloud-upload-outline" onPress={() => setModal('import')} style={{ flex: 1 }} />
      </View>
      <Button title="Thêm căn hộ" icon="add" onPress={() => setModal('create')} />

      {/* Occupancy Bar */}
      <Panel>
        <View>
          <Text style={s.eyebrow}>Tỷ lệ lấp đầy</Text>
          <Text style={s.bigStat}>{loading ? '—' : `${occupancyRate}%`}</Text>
        </View>
        <View style={s.statRow}>
          {[
            { label: 'Tổng căn hộ', val: apts.length, color: colors.text },
            { label: 'Đã có người ở', val: occupiedCount, color: STATUS_CFG.OCCUPIED.color },
            { label: 'Còn trống', val: vacantCount, color: STATUS_CFG.VACANT.color },
            { label: 'Bảo trì', val: maintCount, color: STATUS_CFG.MAINTENANCE.color },
          ].map(x => (
            <View key={x.label} style={s.statInline}>
              <Text style={[s.statVal, { color: x.color }]}>{x.val}</Text>
              <Text style={s.statLabel}>{x.label}</Text>
            </View>
          ))}
        </View>
        <View style={s.bar} accessibilityLabel={`Có người ở ${occupiedCount}, bảo trì ${maintCount}, còn trống ${vacantCount}`}>
          <View style={{ width: `${pct(occupiedCount)}%`, backgroundColor: STATUS_CFG.OCCUPIED.color }} />
          <View style={{ width: `${pct(maintCount)}%`, backgroundColor: STATUS_CFG.MAINTENANCE.color }} />
        </View>
        <View style={s.legendRow}>
          <View style={s.legend}><View style={[s.dot, { backgroundColor: STATUS_CFG.OCCUPIED.color }]} /><Text style={text.muted}>Có người ở</Text></View>
          <View style={s.legend}><View style={[s.dot, { backgroundColor: STATUS_CFG.MAINTENANCE.color }]} /><Text style={text.muted}>Bảo trì</Text></View>
          <View style={s.legend}><View style={[s.dot, { backgroundColor: '#e3e7ee' }]} /><Text style={text.muted}>Còn trống</Text></View>
        </View>
      </Panel>

      {/* Toolbar */}
      <Field label="Tìm kiếm" value={search} onChangeText={setSearch} placeholder="Tìm căn hộ, cư dân…" />
      <ChonMot label="Tòa" value={blockFilter} onChange={setBlockFilter}
        options={[{ value: '', label: 'Tất cả tòa' }, ...BLOCKS.map(b => ({ value: b, label: `Tòa ${b}` }))]} />
      <ChonMot label="Trạng thái" value={statusFilter} onChange={setStatusFilter}
        options={[{ value: '', label: 'Tất cả trạng thái' }, { value: 'OCCUPIED', label: 'Có người' }, { value: 'VACANT', label: 'Trống' }, { value: 'MAINTENANCE', label: 'Bảo trì' }]} />
      <Text style={text.muted}>{filtered.length} căn hộ</Text>

      {loiTrang && !loading ? (
        <Alert tone="danger" title="Không tải được danh sách căn hộ" action={<Button title="Thử lại" variant="secondary" icon="refresh" onPress={() => void load()} />}>
          {loiTrang}
        </Alert>
      ) : loading && !apts.length ? (
        <LoadingState />
      ) : filtered.length === 0 ? (
        <Panel>
          {apts.length === 0
            ? <EmptyState icon="business-outline" title="Chưa có căn hộ" description="Thêm căn hộ đầu tiên để bắt đầu quản lý." action={<Button title="Thêm căn hộ" icon="add" onPress={() => setModal('create')} />} />
            : <EmptyState icon="business-outline" title="Không tìm thấy căn hộ nào" description="Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc." />}
        </Panel>
      ) : (
        filtered.map(apt => <ApartmentCard key={apt.id} apt={apt} onPress={() => setSelected(apt)} />)
      )}
    </Screen>
  );
}

const s = StyleSheet.create({
  actions: { flexDirection: 'row', gap: space.sm },
  card: { backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, borderLeftWidth: 4, padding: space.md, gap: 6 },
  cardHead: { flexDirection: 'row', gap: space.sm },
  blockTag: { fontSize: 12, fontWeight: '700' },
  aptNumber: { fontSize: 18, fontWeight: '700', color: colors.text },
  fee: { fontSize: 14, fontWeight: '700', color: colors.text, fontVariant: ['tabular-nums'] },
  resident: { flexDirection: 'row', alignItems: 'center', gap: 4 },
  residentText: { fontSize: 13, color: colors.textSecondary, flexShrink: 1 },
  statusRow: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  check: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  eyebrow: { fontSize: 12, fontWeight: '600', color: colors.textMuted, textTransform: 'uppercase' },
  bigStat: { fontSize: 28, fontWeight: '700', color: colors.primary },
  statRow: { flexDirection: 'row', justifyContent: 'space-between' },
  statInline: { alignItems: 'center' },
  statVal: { fontSize: 17, fontWeight: '700', fontVariant: ['tabular-nums'] },
  statLabel: { fontSize: 11, color: colors.textMuted },
  bar: { flexDirection: 'row', height: 10, borderRadius: 5, overflow: 'hidden', backgroundColor: '#e3e7ee' },
  legendRow: { flexDirection: 'row', gap: space.md, flexWrap: 'wrap' },
  legend: { flexDirection: 'row', alignItems: 'center', gap: 4 },
  dot: { width: 10, height: 10, borderRadius: 2 },
});
