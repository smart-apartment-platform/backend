import { useCallback, useEffect, useState } from 'react';
import { Text } from 'react-native';
import { patrolAdminApi, type CaTruc } from '../../api/patrol';
import { Alert, Badge, Button, EmptyState, Field, HopThoai, LoadingState, Panel, confirm, text, toast } from '../../ui';
import { Hang, The, laGio, loiCua } from './chung';

const hhmm = (t: string) => t.slice(0, 5);

type FormCa = { id: string | null; ten: string; bd: string; kt: string };

export function CaTrucTab({ chiXem, lamMoi }: { chiXem: boolean; lamMoi: number }) {
  const [ca, setCa] = useState<CaTruc[]>([]);
  const [dangTai, setDangTai] = useState(true);
  const [loi, setLoi] = useState<string | null>(null);
  // Form thêm (id null) hoặc sửa một ca.
  const [form, setForm] = useState<FormCa | null>(null);
  const [dangLuu, setDangLuu] = useState(false);

  const tai = useCallback(async () => {
    setDangTai(true); setLoi(null);
    try { setCa(await patrolAdminApi.shifts()); } catch (e) { setLoi(loiCua(e)); } finally { setDangTai(false); }
  }, []);
  useEffect(() => { void tai(); }, [tai, lamMoi]);

  const lam = async (viec: () => Promise<unknown>, xong: string) => {
    try { await viec(); toast(xong); await tai(); return true; } catch (e) { toast(loiCua(e), 'Lỗi'); return false; }
  };

  const luu = async () => {
    if (!form) return;
    const c = ca.find(x => x.id === form.id);
    setDangLuu(true);
    const ok = await lam(
      () => c
        ? patrolAdminApi.updateShift(c.id, { ten: form.ten, gioBatDau: form.bd, gioKetThuc: form.kt, dangDung: c.dangDung })
        : patrolAdminApi.createShift({ ten: form.ten, gioBatDau: form.bd, gioKetThuc: form.kt }),
      c ? 'Đã cập nhật ca trực.' : 'Đã thêm ca trực.');
    setDangLuu(false);
    if (ok) setForm(null);
  };

  const batTat = async (c: CaTruc) => {
    if (c.dangDung && !(await confirm({
      title: `Tắt ca ${c.ten}?`,
      message: 'Ca đã tắt không dùng được cho phân công mới. Có thể bật lại sau.',
      confirmText: 'Tắt ca', danger: true,
    }))) return;
    await lam(() => c.dangDung
      ? patrolAdminApi.disableShift(c.id)
      : patrolAdminApi.updateShift(c.id, { ten: c.ten, gioBatDau: hhmm(c.gioBatDau), gioKetThuc: hhmm(c.gioKetThuc), dangDung: true }),
    c.dangDung ? 'Đã tắt ca trực.' : 'Đã bật lại ca trực.');
  };

  const moThem = () => setForm({ id: null, ten: '', bd: '06:00', kt: '14:00' });
  const hopLe = !!form && !!form.ten.trim() && laGio(form.bd) && laGio(form.kt);

  return (
    <>
      {form && (
        <HopThoai title={form.id ? 'Sửa ca trực' : 'Thêm ca trực'} onClose={() => { if (!dangLuu) setForm(null); }}
          footer={<>
            <Button title="Hủy" variant="secondary" onPress={() => setForm(null)} disabled={dangLuu} style={{ flex: 1 }} />
            <Button title={dangLuu ? 'Đang lưu…' : 'Lưu'} onPress={() => void luu()} disabled={!hopLe} loading={dangLuu} style={{ flex: 1 }} />
          </>}>
          <Field label="Tên ca *" placeholder="vd Sáng" value={form.ten} onChangeText={ten => setForm({ ...form, ten })} />
          <Field label="Giờ bắt đầu *" placeholder="HH:mm" value={form.bd} onChangeText={bd => setForm({ ...form, bd })}
            keyboardType="numbers-and-punctuation" maxLength={5} error={form.bd && !laGio(form.bd) ? 'Nhập giờ dạng HH:mm' : null} />
          <Field label="Giờ kết thúc *" placeholder="HH:mm" value={form.kt} onChangeText={kt => setForm({ ...form, kt })}
            keyboardType="numbers-and-punctuation" maxLength={5} error={form.kt && !laGio(form.kt) ? 'Nhập giờ dạng HH:mm' : null}
            hint="Giờ kết thúc nhỏ hơn giờ bắt đầu = ca qua đêm." />
        </HopThoai>
      )}

      <Hang>
        <Text style={[text.muted, { flex: 1 }]}>{ca.length} ca trực</Text>
        {!chiXem && <Button title="Thêm ca" icon="add" onPress={moThem} />}
      </Hang>

      {loi && !dangTai ? (
        <Alert tone="danger" title="Không tải được danh sách ca trực"
          action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void tai()} />}>
          {loi}
        </Alert>
      ) : dangTai && ca.length === 0 ? (
        <Panel><LoadingState label="Đang tải ca trực…" /></Panel>
      ) : ca.length === 0 ? (
        <Panel>
          <EmptyState icon="time-outline" title="Chưa có ca trực"
            description={chiXem ? 'Quản trị viên chưa tạo ca trực nào.' : 'Tạo ca trực (vd Sáng 06:00–14:00) để bắt đầu phân công bảo vệ.'}
            action={!chiXem && <Button title="Thêm ca" icon="add" onPress={moThem} />} />
        </Panel>
      ) : ca.map(c => (
        <The key={c.id} tat={!c.dangDung}>
          <Hang>
            <Text style={[text.strong, { flex: 1 }]}>{c.ten}</Text>
            {c.dangDung ? <Badge tone="success">Đang dùng</Badge> : <Badge tone="neutral">Đã tắt</Badge>}
          </Hang>
          <Text style={text.body}>{hhmm(c.gioBatDau)} – {hhmm(c.gioKetThuc)}{c.quaDem ? '  ·  Qua đêm' : ''}</Text>
          {!chiXem && (
            <Hang>
              <Button title="Sửa" icon="create-outline" variant="secondary"
                onPress={() => setForm({ id: c.id, ten: c.ten, bd: hhmm(c.gioBatDau), kt: hhmm(c.gioKetThuc) })} />
              <Button title={c.dangDung ? 'Tắt' : 'Bật lại'} icon="power" variant={c.dangDung ? 'danger' : 'secondary'} onPress={() => void batTat(c)} />
            </Hang>
          )}
        </The>
      ))}
    </>
  );
}
