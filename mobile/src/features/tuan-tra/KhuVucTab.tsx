import { useCallback, useEffect, useState } from 'react';
import { Text } from 'react-native';
import { patrolAdminApi, type DiemKiemTra, type KhuVuc } from '../../api/patrol';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, HopThoai, LoadingState, Panel, confirm, text, toast } from '../../ui';
import { Hang, The, loiCua } from './chung';

/** Form khu vực: id null = thêm mới. */
type FormKv = { id: string | null; ten: string; moTa: string };
/** Form điểm kiểm tra: id null = thêm mới; thuTu hiển thị từ 1. */
type FormDiem = { id: string | null; ten: string; huongDan: string; thuTu: string };

export function KhuVucTab({ chiXem, lamMoi }: { chiXem: boolean; lamMoi: number }) {
  const [khuVuc, setKhuVuc] = useState<KhuVuc[]>([]);
  const [chon, setChon] = useState<string | null>(null);
  const [diem, setDiem] = useState<DiemKiemTra[]>([]);
  const [dangTaiKv, setDangTaiKv] = useState(true);
  const [dangTaiDiem, setDangTaiDiem] = useState(false);
  const [loi, setLoi] = useState<string | null>(null);
  const [loiDiem, setLoiDiem] = useState<string | null>(null);
  const [formKv, setFormKv] = useState<FormKv | null>(null);
  const [formDiem, setFormDiem] = useState<FormDiem | null>(null);
  const [dangLuu, setDangLuu] = useState(false);

  const taiKhuVuc = useCallback(async () => {
    setDangTaiKv(true); setLoi(null);
    try {
      const ds = await patrolAdminApi.zones();
      setKhuVuc(ds);
      setChon(c => c ?? ds[0]?.id ?? null);
    } catch (e) { setLoi(loiCua(e)); } finally { setDangTaiKv(false); }
  }, []);

  const taiDiem = useCallback(async (id: string) => {
    setDangTaiDiem(true); setLoiDiem(null);
    try { setDiem(await patrolAdminApi.checkpoints(id)); } catch (e) { setLoiDiem(loiCua(e)); } finally { setDangTaiDiem(false); }
  }, []);

  useEffect(() => { void taiKhuVuc(); }, [taiKhuVuc, lamMoi]);
  useEffect(() => { if (chon) void taiDiem(chon); else setDiem([]); }, [chon, taiDiem, lamMoi]);

  const lam = async (viec: () => Promise<unknown>, xong: string) => {
    try { await viec(); toast(xong); await taiKhuVuc(); if (chon) await taiDiem(chon); return true; }
    catch (e) { toast(loiCua(e), 'Lỗi'); return false; }
  };

  const kvDangChon = khuVuc.find(k => k.id === chon);

  const luuKv = async () => {
    if (!formKv) return;
    const kv = khuVuc.find(k => k.id === formKv.id);
    setDangLuu(true);
    const ok = await lam(
      () => kv
        ? patrolAdminApi.updateZone(kv.id, { ten: formKv.ten, moTa: formKv.moTa || null, dangDung: kv.dangDung })
        : patrolAdminApi.createZone({ ten: formKv.ten, moTa: formKv.moTa || null }),
      kv ? 'Đã cập nhật khu vực.' : 'Đã thêm khu vực.');
    setDangLuu(false);
    if (ok) setFormKv(null);
  };

  const luuDiem = async () => {
    if (!formDiem || !kvDangChon) return;
    const d = diem.find(x => x.id === formDiem.id);
    setDangLuu(true);
    const ok = await lam(
      () => d
        ? patrolAdminApi.updateCheckpoint(d.id, {
          ten: formDiem.ten, huongDan: formDiem.huongDan || null,
          thuTu: Math.max(0, Number(formDiem.thuTu) - 1), dangDung: d.dangDung,
        })
        : patrolAdminApi.createCheckpoint(kvDangChon.id, { ten: formDiem.ten, huongDan: formDiem.huongDan || null, thuTu: diem.length }),
      d ? 'Đã cập nhật điểm kiểm tra.' : 'Đã thêm điểm kiểm tra.');
    setDangLuu(false);
    if (ok) setFormDiem(null);
  };

  const batTatKv = async (kv: KhuVuc) => {
    if (kv.dangDung && !(await confirm({
      title: `Tắt khu vực ${kv.ten}?`,
      message: 'Khu vực đã tắt không dùng được cho phân công mới. Có thể bật lại sau.',
      confirmText: 'Tắt khu vực', danger: true,
    }))) return;
    await lam(() => kv.dangDung
      ? patrolAdminApi.disableZone(kv.id)
      : patrolAdminApi.updateZone(kv.id, { ten: kv.ten, moTa: kv.moTa, dangDung: true }),
    kv.dangDung ? 'Đã tắt khu vực.' : 'Đã bật lại khu vực.');
  };

  const batTatDiem = (d: DiemKiemTra) => void lam(() => d.dangDung
    ? patrolAdminApi.disableCheckpoint(d.id)
    : patrolAdminApi.updateCheckpoint(d.id, { ten: d.ten, huongDan: d.huongDan, thuTu: d.thuTu, dangDung: true }),
  d.dangDung ? 'Đã tắt điểm kiểm tra.' : 'Đã bật lại điểm kiểm tra.');

  const moThemKv = () => setFormKv({ id: null, ten: '', moTa: '' });
  const moThemDiem = () => setFormDiem({ id: null, ten: '', huongDan: '', thuTu: '' });
  const kvHopLe = !!formKv?.ten.trim();
  const diemHopLe = !!formDiem?.ten.trim() && (formDiem.id === null || formDiem.thuTu !== '');

  const nutHuyLuu = (huy: () => void, luu: () => void, hopLe: boolean) => <>
    <Button title="Hủy" variant="secondary" onPress={huy} disabled={dangLuu} style={{ flex: 1 }} />
    <Button title={dangLuu ? 'Đang lưu…' : 'Lưu'} onPress={luu} disabled={!hopLe} loading={dangLuu} style={{ flex: 1 }} />
  </>;

  return (
    <>
      {formKv && (
        <HopThoai title={formKv.id ? 'Sửa khu vực' : 'Thêm khu vực'} onClose={() => { if (!dangLuu) setFormKv(null); }}
          footer={nutHuyLuu(() => setFormKv(null), () => void luuKv(), kvHopLe)}>
          <Field label="Tên khu vực *" placeholder="vd Tầng hầm B1" value={formKv.ten} onChangeText={ten => setFormKv({ ...formKv, ten })} />
          <Field label="Mô tả" value={formKv.moTa} onChangeText={moTa => setFormKv({ ...formKv, moTa })} />
        </HopThoai>
      )}

      {formDiem && kvDangChon && (
        <HopThoai title={formDiem.id ? 'Sửa điểm kiểm tra' : `Thêm điểm kiểm tra — ${kvDangChon.ten}`} onClose={() => { if (!dangLuu) setFormDiem(null); }}
          footer={nutHuyLuu(() => setFormDiem(null), () => void luuDiem(), diemHopLe)}>
          <Field label="Tên điểm *" placeholder="vd Bình chữa cháy cột 3" value={formDiem.ten} onChangeText={ten => setFormDiem({ ...formDiem, ten })} />
          <Field label="Hướng dẫn kiểm tra" value={formDiem.huongDan} onChangeText={huongDan => setFormDiem({ ...formDiem, huongDan })} />
          {formDiem.id ? (
            <Field label="Thứ tự *" keyboardType="number-pad" hint="Vị trí của điểm trong checklist, bắt đầu từ 1."
              value={formDiem.thuTu} onChangeText={v => setFormDiem({ ...formDiem, thuTu: v.replace(/\D/g, '') })} />
          ) : <Text style={text.muted}>Điểm mới được thêm vào cuối checklist.</Text>}
        </HopThoai>
      )}

      <Panel title="Khu vực" icon="location-outline"
        actions={!chiXem && <Button title="Thêm" icon="add" onPress={moThemKv} />}>
        {loi && !dangTaiKv ? (
          <Alert tone="danger" title="Không tải được khu vực"
            action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void taiKhuVuc()} />}>
            {loi}
          </Alert>
        ) : dangTaiKv && khuVuc.length === 0 ? (
          <LoadingState label="Đang tải khu vực…" />
        ) : khuVuc.length === 0 ? (
          <EmptyState icon="location-outline" title="Chưa có khu vực"
            description={chiXem ? 'Quản trị viên chưa tạo khu vực tuần tra.' : 'Thêm khu vực tuần tra (vd Tầng hầm B1), rồi thêm các điểm cần kiểm tra.'} />
        ) : (
          <ChonMot label="Chọn khu vực để xem điểm kiểm tra" value={chon ?? ''}
            options={khuVuc.map(k => ({ value: k.id, label: `${k.ten} · ${k.dangDung ? `${k.soDiem} điểm` : 'Đã tắt'}` }))}
            onChange={id => { setChon(id); setFormKv(null); setFormDiem(null); }} />
        )}
      </Panel>

      {kvDangChon && (
        <Panel title={`Điểm kiểm tra — ${kvDangChon.ten}`} icon="list-outline">
          {!chiXem && (
            <Hang>
              <Button title="Sửa khu vực" icon="create-outline" variant="secondary"
                onPress={() => setFormKv({ id: kvDangChon.id, ten: kvDangChon.ten, moTa: kvDangChon.moTa ?? '' })} />
              <Button title={kvDangChon.dangDung ? 'Tắt khu vực' : 'Bật lại khu vực'} icon="power" variant="secondary" onPress={() => void batTatKv(kvDangChon)} />
              {kvDangChon.dangDung && <Button title="Thêm điểm" icon="add" onPress={moThemDiem} />}
            </Hang>
          )}
          {loiDiem && !dangTaiDiem ? (
            <Alert tone="danger" title="Không tải được điểm kiểm tra"
              action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void taiDiem(kvDangChon.id)} />}>
              {loiDiem}
            </Alert>
          ) : dangTaiDiem && diem.length === 0 ? (
            <LoadingState label="Đang tải điểm kiểm tra…" />
          ) : diem.length === 0 ? (
            <EmptyState icon="list-outline" title="Khu vực chưa có điểm kiểm tra"
              description={kvDangChon.dangDung ? 'Thêm các điểm bảo vệ cần kiểm tra khi tuần tra khu vực này.' : 'Khu vực đang tắt — bật lại để thêm điểm.'} />
          ) : diem.map(d => (
            <The key={d.id} tat={!d.dangDung}>
              <Hang>
                <Text style={[text.strong, { flex: 1 }]}>{d.thuTu + 1}. {d.ten}</Text>
                {d.dangDung ? <Badge tone="success">Đang dùng</Badge> : <Badge tone="neutral">Đã tắt</Badge>}
              </Hang>
              <Text style={text.muted}>{d.huongDan || '—'}</Text>
              {!chiXem && (
                <Hang>
                  <Button title="Sửa" icon="create-outline" variant="secondary"
                    onPress={() => setFormDiem({ id: d.id, ten: d.ten, huongDan: d.huongDan ?? '', thuTu: String(d.thuTu + 1) })} />
                  <Button title={d.dangDung ? 'Tắt' : 'Bật lại'} icon="power" variant={d.dangDung ? 'danger' : 'secondary'} onPress={() => batTatDiem(d)} />
                </Hang>
              )}
            </The>
          ))}
        </Panel>
      )}
    </>
  );
}
