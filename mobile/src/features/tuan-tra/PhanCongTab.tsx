import { useCallback, useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { patrolAdminApi, type CaTruc, type KhuVuc, type PhanCong } from '../../api/patrol';
import { usersApi } from '../../api/users';
import { staffApi, staffName } from '../../api/staff';
import { useAuth } from '../../auth/useAuth';
import { Alert, Button, ChonMot, EmptyState, HopThoai, LoadingState, Panel, colors, confirm, space, text, toast } from '../../ui';
import { Hang, The, loiCua } from './chung';
import { congNgay, dauTuan, isoNgay, nhanNgay } from './tuan';

/** Lịch tuần: web là lưới khu vực × ngày; mobile chọn một ngày rồi liệt kê khu vực → ca → bảo vệ. */
export function PhanCongTab({ chiXem, lamMoi }: { chiXem: boolean; lamMoi: number }) {
  const [tuan, setTuan] = useState(() => dauTuan(new Date()));
  const [ngayChon, setNgayChon] = useState(() => isoNgay(new Date()));
  const [khuVuc, setKhuVuc] = useState<KhuVuc[]>([]);
  const [ca, setCa] = useState<CaTruc[]>([]);
  const [lich, setLich] = useState<PhanCong[]>([]);
  const [baoVe, setBaoVe] = useState<{ id: string; fullName: string; username: string }[]>([]);
  const laAdmin = (useAuth().user?.roles ?? []).includes('ADMIN');
  const [dangTai, setDangTai] = useState(true);
  const [loi, setLoi] = useState<string | null>(null);
  const [o, setO] = useState<{ khuVucId: string; ngay: string } | null>(null);
  const [caChon, setCaChon] = useState('');
  const [baoVeChon, setBaoVeChon] = useState('');
  const [dangLuu, setDangLuu] = useState(false);

  const ngay = useMemo(() => Array.from({ length: 7 }, (_, i) => congNgay(tuan, i)), [tuan]);

  // Luôn hiện khu vực/ca đang dùng; khu vực/ca đã tắt chỉ hiện khi tuần này còn phân công (để gỡ được).
  const khuVucHienThi = useMemo(
    () => khuVuc.filter(k => k.dangDung || lich.some(p => p.khuVucId === k.id)), [khuVuc, lich]);
  const caHienThi = useMemo(
    () => ca.filter(c => c.dangDung || lich.some(p => p.caTrucId === c.id)), [ca, lich]);
  const coKhuVucVaCa = khuVuc.some(k => k.dangDung) && ca.some(c => c.dangDung);

  const taiLich = useCallback(async () => {
    try { setLich(await patrolAdminApi.assignments(isoNgay(ngay[0]), isoNgay(ngay[6]))); } catch (e) { setLoi(loiCua(e)); }
  }, [ngay]);

  const taiDanhMuc = useCallback(async () => {
    setDangTai(true); setLoi(null);
    try {
      const [kv, c] = await Promise.all([patrolAdminApi.zones(), patrolAdminApi.shifts()]);
      setKhuVuc(kv);
      setCa(c);
    } catch (e) { setLoi(loiCua(e)); }
    // Chỉ người được sửa mới cần danh sách bảo vệ. ADMIN đọc /identity/users; người được cấp
    // PATROL_CONFIG không vào được /identity/** nên đọc /identity/staff (nhân viên đang hoạt động).
    if (!chiXem) {
      try {
        setBaoVe(laAdmin
          ? (await usersApi.list()).filter(u => u.role === 'SECURITY' && u.status === 'ACTIVE')
          : (await staffApi.list()).filter(m => m.roles.includes('SECURITY')).map(m => ({ id: m.id, fullName: staffName(m), username: m.username })));
      }
      catch (e) { toast(`Không tải được danh sách bảo vệ: ${loiCua(e)}`, 'Lỗi'); }
    }
    setDangTai(false);
  }, [chiXem, laAdmin]);

  useEffect(() => { void taiDanhMuc(); }, [taiDanhMuc, lamMoi]);
  useEffect(() => { void taiLich(); }, [taiLich, lamMoi]);

  const taiLai = () => { void taiDanhMuc(); void taiLich(); };

  // Đổi tuần → chọn ngày cùng thứ trong tuần mới.
  const doiTuan = (moi: Date) => {
    const lech = Math.round((moi.getTime() - tuan.getTime()) / 86400000);
    setTuan(moi);
    setNgayChon(n => isoNgay(congNgay(new Date(`${n}T00:00:00`), lech)));
  };
  const tuanNay = () => { setTuan(dauTuan(new Date())); setNgayChon(isoNgay(new Date())); };

  const lam = async (viec: () => Promise<unknown>, xong: string) => {
    try { await viec(); toast(xong); await taiLich(); } catch (e) { toast(loiCua(e), 'Lỗi'); }
  };

  const themPhanCong = async () => {
    const bv = baoVe.find(b => b.id === baoVeChon);
    if (!o || !caChon || !bv) return;
    setDangLuu(true);
    await lam(async () => {
      await patrolAdminApi.assign({ ngay: o.ngay, caTrucId: caChon, khuVucId: o.khuVucId, baoVeId: bv.id, baoVeTen: bv.fullName });
      setBaoVeChon('');
    }, `Đã phân công ${bv.fullName}.`);
    setDangLuu(false);
  };

  const boPhanCong = async (p: PhanCong, tenCa: string) => {
    if (!(await confirm({
      title: 'Bỏ phân công?',
      message: `${p.baoVeTen} sẽ không còn trực ${tenCa} ngày ${p.ngay}.`,
      confirmText: 'Bỏ phân công', danger: true,
    }))) return;
    await lam(() => patrolAdminApi.unassign(p.id), 'Đã bỏ phân công.');
  };

  const kvCuaO = o ? khuVuc.find(k => k.id === o.khuVucId) : undefined;
  const trongOChon = o ? lich.filter(p => p.khuVucId === o.khuVucId && p.ngay === o.ngay) : [];
  const ngayChonDate = ngay.find(d => isoNgay(d) === ngayChon) ?? ngay[0];
  const iso = isoNgay(ngayChonDate);

  return (
    <>
      {!chiXem && o && (
        <HopThoai title="Phân công bảo vệ" onClose={() => { if (!dangLuu) setO(null); }}
          footer={<>
            <Button title="Đóng" variant="secondary" onPress={() => setO(null)} disabled={dangLuu} style={{ flex: 1 }} />
            <Button title={dangLuu ? 'Đang lưu…' : 'Phân công'} icon="add" onPress={() => void themPhanCong()}
              disabled={!caChon || !baoVeChon} loading={dangLuu} style={{ flex: 1 }} />
          </>}>
          <Text style={text.strong}>{kvCuaO?.ten} · {o.ngay}</Text>
          {trongOChon.length > 0 && (
            <Text style={text.muted}>
              Đã phân công: {trongOChon.map(p => `${p.baoVeTen} (${ca.find(c => c.id === p.caTrucId)?.ten ?? '?'})`).join(', ')}
            </Text>
          )}
          <ChonMot label="Ca trực *" value={caChon} onChange={setCaChon}
            options={ca.filter(c => c.dangDung).map(c => ({ value: c.id, label: `${c.ten} (${c.gioBatDau.slice(0, 5)}–${c.gioKetThuc.slice(0, 5)})` }))} />
          <ChonMot label="Bảo vệ *" value={baoVeChon} onChange={setBaoVeChon}
            options={baoVe.map(b => ({ value: b.id, label: `${b.fullName} (${b.username})` }))} />
          {baoVe.length === 0 && <Text style={text.muted}>Chưa có tài khoản bảo vệ nào đang hoạt động.</Text>}
        </HopThoai>
      )}

      <Panel>
        <Hang>
          <Button title="" icon="chevron-back" variant="secondary" onPress={() => doiTuan(congNgay(tuan, -7))} />
          <Text style={[text.strong, { flex: 1, textAlign: 'center' }]}>Tuần {nhanNgay(ngay[0])} – {nhanNgay(ngay[6])}</Text>
          <Button title="" icon="chevron-forward" variant="secondary" onPress={() => doiTuan(congNgay(tuan, 7))} />
        </Hang>
        <Hang>
          <Button title="Tuần này" variant="secondary" onPress={tuanNay} />
          <Text style={[text.muted, { flex: 1, textAlign: 'right' }]}>{lich.length} lượt phân công</Text>
        </Hang>
        <ChonMot label="Ngày" value={iso} onChange={setNgayChon}
          options={ngay.map(d => ({ value: isoNgay(d), label: nhanNgay(d) }))} />
      </Panel>

      {loi && !dangTai ? (
        <Alert tone="danger" title="Không tải được lịch phân công"
          action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={taiLai} />}>
          {loi}
        </Alert>
      ) : dangTai ? (
        <Panel><LoadingState label="Đang tải lịch phân công…" /></Panel>
      ) : !coKhuVucVaCa ? (
        <Panel>
          <EmptyState icon="calendar-outline" title="Chưa phân công được"
            description="Cần ít nhất một khu vực và một ca đang dùng để phân công. Tạo ở tab Khu vực và Ca trực." />
        </Panel>
      ) : khuVucHienThi.map(k => {
        const trongO = lich.filter(p => p.khuVucId === k.id && p.ngay === iso);
        return (
          <The key={k.id} tat={!k.dangDung}>
            <Hang>
              <Text style={[text.strong, { flex: 1 }]}>{k.ten}{!k.dangDung ? ' (đã tắt)' : ''}</Text>
              {!chiXem && k.dangDung && <Button title="Phân công" icon="person-add-outline" variant="ghost"
                onPress={() => setO({ khuVucId: k.id, ngay: iso })} />}
            </Hang>
            {trongO.length === 0 && <Text style={text.muted}>Chưa phân công {nhanNgay(ngayChonDate)}.</Text>}
            {caHienThi.map(c => {
              const ds = trongO.filter(p => p.caTrucId === c.id);
              if (ds.length === 0) return null;
              return (
                <View key={c.id} style={s.ca}>
                  <Text style={[text.muted, !c.dangDung && { opacity: 0.6 }]}>{c.ten}{!c.dangDung && ' (đã tắt)'}</Text>
                  {ds.map(p => (
                    <Hang key={p.id}>
                      <Text style={[text.body, { flex: 1 }]}>{p.baoVeTen}</Text>
                      {!chiXem && <Button title="Bỏ" icon="close" variant="ghost" onPress={() => void boPhanCong(p, c.ten)} />}
                    </Hang>
                  ))}
                </View>
              );
            })}
          </The>
        );
      })}
    </>
  );
}

const s = StyleSheet.create({
  ca: { borderLeftWidth: 3, borderLeftColor: colors.primaryLight, paddingLeft: space.sm, gap: 2 },
});
