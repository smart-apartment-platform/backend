import { useCallback, useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { lichBaoTriApi, type LichBaoTri, type LichBaoTriInput, type LoaiLich, type PhamViLich } from '../../api/manager';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, confirm, space, text, toast, type Tone } from '../../ui';
import { LOAI_LICH, dangDienRa, khoangGioText, nhanLoaiLich, phamViText } from './lichBaoTriNhan';
import { parseLocalInput } from './vanHanh';

const trong = { loai: 'BAO_TRI' as LoaiLich, tieuDe: '', noiDung: '', batDau: '', ketThuc: '', phamVi: 'TOAN_TOA' as PhamViLich, toa: '', apartmentCode: '' };
const PHAM_VI: { value: PhamViLich; label: string }[] = [
  { value: 'TOAN_TOA', label: 'Toàn tòa nhà' }, { value: 'TOA', label: 'Theo tòa' }, { value: 'CAN_HO', label: 'Theo căn hộ' },
];

function trangThai(l: LichBaoTri, now: number): { text: string; tone: Tone } {
  if (l.huyLuc != null) return { text: 'Đã hủy', tone: 'neutral' };
  if (new Date(l.ketThuc).getTime() < now) return { text: 'Đã qua', tone: 'neutral' };
  if (dangDienRa(l, now)) return { text: 'Đang diễn ra', tone: 'warning' };
  return { text: 'Sắp tới', tone: 'success' };
}

/** Quản lý: đăng lịch bảo trì / cắt điện / cắt nước và hủy lịch; cư dân nhận thông báo theo phạm vi. */
export function LichBaoTriQuanLy() {
  const [ds, setDs] = useState<LichBaoTri[]>([]);
  const [form, setForm] = useState(trong);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [formError, setFormError] = useState('');

  const tai = useCallback(async () => {
    setLoadError('');
    try { setDs(await lichBaoTriApi.danhSach()); } catch (err) { setLoadError(err instanceof Error ? err.message : 'Không tải được lịch.'); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { void tai(); }, [tai]);

  async function gui() {
    setSaving(true); setFormError('');
    try {
      // Thay kiểm tra `required` / `min` của form web.
      const batDau = parseLocalInput(form.batDau);
      const ketThuc = parseLocalInput(form.ketThuc);
      if (!form.tieuDe.trim()) throw new Error('Vui lòng nhập tiêu đề.');
      if (!batDau || !ketThuc) throw new Error('Nhập thời gian bắt đầu và kết thúc theo dạng YYYY-MM-DD HH:mm.');
      if (ketThuc < batDau) throw new Error('Thời gian kết thúc phải sau thời gian bắt đầu.');
      if (form.phamVi === 'TOA' && !form.toa.trim()) throw new Error('Vui lòng nhập tòa.');
      if (form.phamVi === 'CAN_HO' && !form.apartmentCode.trim()) throw new Error('Vui lòng nhập mã căn hộ.');
      const input: LichBaoTriInput = {
        loai: form.loai, tieuDe: form.tieuDe.trim(), noiDung: form.noiDung.trim() || undefined,
        batDau: batDau.toISOString(), ketThuc: ketThuc.toISOString(),
        phamVi: form.phamVi,
        toa: form.phamVi === 'TOA' ? form.toa.trim() : undefined,
        apartmentCode: form.phamVi === 'CAN_HO' ? form.apartmentCode.trim() : undefined,
      };
      await lichBaoTriApi.tao(input);
      setForm(trong);
      toast('Đã đăng lịch và gửi thông báo đến cư dân.');
      await tai();
    } catch (err) {
      setFormError(err instanceof Error ? err.message : 'Không thể tạo lịch.');
    } finally {
      setSaving(false);
    }
  }

  async function huy(l: LichBaoTri) {
    if (!(await confirm({
      title: `Hủy lịch "${l.tieuDe}"?`,
      message: 'Cư dân trong phạm vi sẽ nhận thông báo hủy.',
      confirmText: 'Hủy lịch', danger: true,
    }))) return;
    try { await lichBaoTriApi.huy(l.id); toast('Đã hủy lịch.'); await tai(); }
    catch (err) { toast(err instanceof Error ? err.message : 'Không thể hủy lịch.', 'Lỗi'); }
  }

  const now = Date.now();
  return <>
    <Panel title="Đăng lịch bảo trì / cắt điện / cắt nước" icon="calendar-outline">
      <Text style={text.muted}>Đăng lịch theo toàn tòa nhà, theo tòa hoặc theo căn hộ; cư dân được thông báo ngay.</Text>
      <ChonMot label="Loại" value={form.loai} options={LOAI_LICH.map(l => ({ value: l.ma, label: l.nhan }))} onChange={loai => setForm({ ...form, loai })} />
      <Field label="Tiêu đề *" maxLength={200} value={form.tieuDe} onChangeText={tieuDe => setForm({ ...form, tieuDe })} placeholder="Ví dụ: Bảo trì thang máy" />
      <Field label="Bắt đầu *" value={form.batDau} onChangeText={batDau => setForm({ ...form, batDau })} placeholder="YYYY-MM-DD HH:mm" autoCapitalize="none" />
      <Field label="Kết thúc *" value={form.ketThuc} onChangeText={ketThuc => setForm({ ...form, ketThuc })} placeholder="YYYY-MM-DD HH:mm" autoCapitalize="none" />
      <ChonMot label="Phạm vi" value={form.phamVi} options={PHAM_VI} onChange={phamVi => setForm({ ...form, phamVi })} />
      {form.phamVi === 'TOA' && <Field label="Tòa *" maxLength={10} value={form.toa} onChangeText={toa => setForm({ ...form, toa })} placeholder="Ví dụ: A1" autoCapitalize="characters" />}
      {form.phamVi === 'CAN_HO' && <Field label="Mã căn hộ *" maxLength={20} value={form.apartmentCode} onChangeText={apartmentCode => setForm({ ...form, apartmentCode })} placeholder="Ví dụ: A1-101" autoCapitalize="characters" />}
      <Field label="Nội dung" multiline maxLength={2000} value={form.noiDung} onChangeText={noiDung => setForm({ ...form, noiDung })} />
      {formError ? <Alert tone="danger">{formError}</Alert> : null}
      <Button icon="add" title={saving ? 'Đang đăng…' : 'Đăng lịch'} loading={saving} onPress={() => void gui()} />
    </Panel>

    {loadError ? (
      <Alert tone="danger" title="Không tải được danh sách lịch"
        action={<Button variant="secondary" icon="refresh" title="Thử lại" onPress={() => void tai()} />}>
        {loadError}
      </Alert>
    ) : null}

    {loading ? <Panel><LoadingState /></Panel>
      : loadError && !ds.length ? null
      : ds.length ? ds.map(l => {
        const tt = trangThai(l, now);
        const conHieuLuc = l.huyLuc == null && new Date(l.ketThuc).getTime() >= now;
        return <Panel key={l.id}>
          <View style={{ flexDirection: 'row', gap: space.sm, alignItems: 'flex-start' }}>
            <View style={{ flex: 1, gap: 2 }}>
              <Text style={text.strong}>{l.tieuDe}</Text>
              <Text style={text.muted}>{nhanLoaiLich(l.loai)} · {phamViText(l)}</Text>
            </View>
            <Badge tone={tt.tone}>{tt.text}</Badge>
          </View>
          <Text style={text.body}>{khoangGioText(l)}</Text>
          {conHieuLuc && <Button variant="secondary" icon="close-circle-outline" title="Hủy lịch" onPress={() => void huy(l)} />}
        </Panel>;
      })
      : <Panel><EmptyState icon="calendar-outline" title="Chưa có lịch nào" description="Điền biểu mẫu phía trên để báo trước lịch bảo trì, cắt điện hoặc cắt nước cho cư dân." /></Panel>}
  </>;
}
