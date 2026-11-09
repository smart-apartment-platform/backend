import { useCallback, useEffect, useRef, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { patrolAdminApi, patrolReportApi, taiBaoCaoExcel, type BaoCao, type BaoCaoQuery, type CaTruc, type KhuVuc } from '../../api/patrol';
import { AnhXacThuc, Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, colors, radius, space, text, toast, toneColors, type Tone } from '../../ui';
import { Hang, The, laNgay, loiCua } from './chung';
import { congNgay, dauTuan, isoNgay } from './tuan';

const NHAN: Record<string, { text: string; tone: Tone }> = {
  OK: { text: 'OK', tone: 'success' },
  VAN_DE: { text: 'Có vấn đề', tone: 'warning' },
  CHUA_KIEM_TRA: { text: 'Chưa kiểm tra', tone: 'warning' },
};

/** Ô số liệu (thay `StatCard` của web). */
function OSo({ label, value, hint, tone = 'primary' }: { label: string; value: string | number; hint?: string; tone?: Tone }) {
  return (
    <View style={[s.oSo, { backgroundColor: toneColors[tone].bg }]}>
      <Text style={text.muted}>{label}</Text>
      <Text style={[s.soLon, { color: toneColors[tone].fg }]}>{value}</Text>
      {hint ? <Text style={text.muted}>{hint}</Text> : null}
    </View>
  );
}

/** Báo cáo tuần tra: lọc ngày (+ ca, khu vực nếu coLoc), tổng hợp/chi tiết, xuất Excel. */
export function BaoCaoPanel({ coLoc, lamMoi }: { coLoc: boolean; lamMoi?: number }) {
  const homNay = new Date();
  const [q, setQ] = useState<BaoCaoQuery>({ from: isoNgay(dauTuan(homNay)), to: isoNgay(congNgay(dauTuan(homNay), 6)) });
  const [bc, setBc] = useState<BaoCao | null>(null);
  // Truy vấn của báo cáo đang hiển thị — Xuất Excel dùng cái này, không dùng bộ lọc đang sửa dở.
  const [daXem, setDaXem] = useState<BaoCaoQuery | null>(null);
  const [khuVuc, setKhuVuc] = useState<KhuVuc[]>([]);
  const [ca, setCa] = useState<CaTruc[]>([]);
  const [loi, setLoi] = useState<string | null>(null);
  const [dangTai, setDangTai] = useState(false);
  const [dangXuat, setDangXuat] = useState(false);

  const xem = useCallback(async (truyVan: BaoCaoQuery) => {
    setLoi(null); setDangTai(true);
    try { setBc(await patrolReportApi.report(truyVan)); setDaXem(truyVan); } catch (e) { setLoi(loiCua(e)); } finally { setDangTai(false); }
  }, []);

  useEffect(() => {
    void xem(q);
    if (coLoc) {
      void Promise.all([patrolAdminApi.zones(), patrolAdminApi.shifts()])
        .then(([kv, c]) => { setKhuVuc(kv); setCa(c); })
        .catch(e => toast(`Không tải được danh sách ca/khu vực để lọc: ${loiCua(e)}`, 'Lỗi'));
    }
    // Chỉ tải lần đầu; sau đó người dùng bấm "Xem".
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // `lamMoi` đổi (không tính lần đầu) → chạy lại truy vấn đang hiển thị.
  const lamMoiTruoc = useRef(lamMoi);
  useEffect(() => {
    if (lamMoiTruoc.current === lamMoi) return;
    lamMoiTruoc.current = lamMoi;
    void xem(daXem ?? q);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [lamMoi]);

  const xuat = async () => {
    if (!daXem) return;
    setDangXuat(true);
    try { await taiBaoCaoExcel(daXem); } catch (e) { toast(loiCua(e), 'Lỗi'); } finally { setDangXuat(false); }
  };

  const coDuLieu = !!bc && bc.tongHop.length > 0;
  const locHopLe = laNgay(q.from) && laNgay(q.to);
  // Số liệu tổng của khoảng đang xem, cộng từ bảng tổng hợp.
  const tong = (bc?.tongHop ?? []).reduce(
    (a, t) => ({ diem: a.diem + t.tongDiem, daKiemTra: a.daKiemTra + t.daKiemTra, vanDe: a.vanDe + t.vanDe, chua: a.chua + t.chuaKiemTra }),
    { diem: 0, daKiemTra: 0, vanDe: 0, chua: 0 });

  return (
    <>
      <Panel>
        <Hang>
          <View style={{ flex: 1 }}>
            <Field label="Từ" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
              value={q.from} onChangeText={from => setQ({ ...q, from })} />
          </View>
          <View style={{ flex: 1 }}>
            <Field label="Đến" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
              value={q.to} onChangeText={to => setQ({ ...q, to })} />
          </View>
        </Hang>
        {coLoc && <>
          <ChonMot label="Ca" value={q.caTrucId ?? ''} onChange={v => setQ({ ...q, caTrucId: v || undefined })}
            options={[{ value: '', label: 'Mọi ca' }, ...ca.map(c => ({ value: c.id, label: c.ten }))]} />
          <ChonMot label="Khu vực" value={q.khuVucId ?? ''} onChange={v => setQ({ ...q, khuVucId: v || undefined })}
            options={[{ value: '', label: 'Mọi khu vực' }, ...khuVuc.map(k => ({ value: k.id, label: k.ten }))]} />
        </>}
        <Hang>
          <Button title="Xem" icon="search" variant="secondary" onPress={() => void xem(q)} disabled={!locHopLe} loading={dangTai} style={{ flex: 1 }} />
          <Button title={dangXuat ? 'Đang xuất…' : 'Xuất Excel'} icon="download-outline" onPress={() => void xuat()}
            disabled={!daXem || !coDuLieu} loading={dangXuat} style={{ flex: 1 }} />
        </Hang>
      </Panel>

      {loi && !dangTai ? (
        <Alert tone="danger" title="Không tải được báo cáo tuần tra"
          action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void xem(daXem ?? q)} />}>
          {loi}
        </Alert>
      ) : dangTai && !bc ? (
        <Panel><LoadingState label="Đang tải báo cáo…" /></Panel>
      ) : bc && !coDuLieu ? (
        <Panel>
          <EmptyState icon="document-text-outline" title="Không có ca trực nào trong khoảng này" description="Thử chọn khoảng ngày khác rồi bấm Xem." />
        </Panel>
      ) : bc && <>
        <View style={s.luoi}>
          <OSo label="Ca trực" value={bc.tongHop.length} hint={`${tong.diem} lượt điểm cần kiểm tra`} />
          <OSo label="Đã kiểm tra" value={`${tong.daKiemTra}/${tong.diem}`} tone="success"
            hint={tong.diem ? `${Math.round((tong.daKiemTra / tong.diem) * 100)}% hoàn thành` : undefined} />
          <OSo label="Có vấn đề" value={tong.vanDe} tone="warning" />
          <OSo label="Chưa kiểm tra" value={tong.chua} tone="danger" />
        </View>

        <Panel title="Tổng hợp theo ca" icon="clipboard-outline">
          {bc.tongHop.map(t => (
            <The key={t.phanCongId}>
              <Text style={text.strong}>{t.ngay} · {t.caTruc} · {t.khuVuc}</Text>
              <Text style={text.muted}>Bảo vệ: {t.baoVe}</Text>
              <Hang>
                <Text style={text.body}>Đã kiểm tra {t.daKiemTra}/{t.tongDiem}</Text>
                <Text style={text.body}>· OK {t.ok}</Text>
                <Text style={[text.body, t.vanDe ? { color: colors.warning, fontWeight: '600' } : null]}>· Có vấn đề {t.vanDe}</Text>
                <Text style={[text.body, t.chuaKiemTra ? { color: colors.danger, fontWeight: '600' } : null]}>· Chưa kiểm tra {t.chuaKiemTra}</Text>
              </Hang>
            </The>
          ))}
        </Panel>

        <Panel title="Chi tiết từng điểm" icon="list-outline" actions={<Badge tone="neutral">{bc.chiTiet.length} điểm</Badge>}>
          {bc.chiTiet.map((d, i) => {
            const n = NHAN[d.trangThai] ?? { text: d.trangThai, tone: 'warning' as const };
            return (
              <The key={`${d.phanCongId}-${i}`}>
                <Hang>
                  <Text style={[text.strong, { flex: 1 }]}>{d.diem}</Text>
                  <Badge tone={n.tone}>{n.text}</Badge>
                </Hang>
                <Text style={text.muted}>{d.ngay} · {d.caTruc} · {d.khuVuc} · {d.baoVe}</Text>
                <Text style={text.body}>{d.ghiChu || '—'}</Text>
                {d.anhUrl ? <AnhXacThuc src={d.anhUrl} style={s.anh} /> : null}
              </The>
            );
          })}
        </Panel>
      </>}
    </>
  );
}

const s = StyleSheet.create({
  luoi: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  oSo: { flexBasis: '48%', flexGrow: 1, borderRadius: radius.md, padding: space.md, gap: 2 },
  soLon: { fontSize: 22, fontWeight: '700' },
  anh: { width: 96, height: 96, borderRadius: radius.sm },
});
