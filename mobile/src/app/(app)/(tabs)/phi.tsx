import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import {
  phiCuaToiApi, TEN_LOAI_PHI, xoaKhoaIdempotency, moTaChiSo,
  type GiaoDich, type HoaDon, type TrangThaiHoaDon, type HoaDonCuaToi,
} from '../../../api/phiCuaToi';
import { ApiError } from '../../../api/client';
import {
  Alert, Badge, Button, EmptyState, ListItem, LoadingState, Panel, Screen, Segmented, toast,
  colors, space, text, type IconName, type Tone,
} from '../../../ui';
import { moTrangMoMo, timDonDangCho, xacNhan } from '../../../features/phi/thanhToanMoMo';

/**
 * Màn hình khoản phí CỦA RIÊNG CƯ DÂN — port từ `ResidentBillingPage` (web). Có đúng một
 * hành động là trả tiền; bản mobile bỏ nút tải PDF.
 */

const STATUS_CFG: Record<TrangThaiHoaDon, { label: string; tone: Tone }> = {
  UNPAID: { label: 'Chưa thanh toán', tone: 'warning' },
  PROCESSING: { label: 'Đang xử lý', tone: 'primary' },
  PAID: { label: 'Đã thanh toán', tone: 'success' },
  OVERDUE: { label: 'Quá hạn', tone: 'danger' },
  CANCELLED: { label: 'Đã hủy', tone: 'neutral' },
};

const TEN_TRANG_THAI_GIAO_DICH: Record<GiaoDich['status'], { label: string; tone: Tone }> = {
  PENDING: { label: 'Đang chờ', tone: 'warning' },
  SUCCEEDED: { label: 'Thành công', tone: 'success' },
  FAILED: { label: 'Thất bại', tone: 'danger' },
};

const tien = (v: number) => v.toLocaleString('vi-VN') + ' đ';

/** Chờ khi `resident_read` (đọc qua Kafka) chưa kịp có bản ghi cho tài khoản mới đăng ký. */
function DangThietLapHoSo() {
  return (
    <Panel>
      <EmptyState
        icon="sync-outline"
        title="Hồ sơ cư dân đang được thiết lập"
        description="Tài khoản của bạn vừa đăng ký và đang được đồng bộ với căn hộ. Vui lòng quay lại sau ít phút — nếu vẫn thấy thông báo này lâu, liên hệ ban quản lý."
      />
    </Panel>
  );
}

export default function PhiScreen() {
  const [tab, setTab] = useState<'phi' | 'giaoDich'>('phi');
  const [duLieu, setDuLieu] = useState<HoaDonCuaToi | null>(null);
  // null = đang tải (đặt về null ở nơi kích hoạt tải, không set trong effect).
  const [giaoDich, setGiaoDich] = useState<GiaoDich[] | null>(null);
  const [chuaCoHoSo, setChuaCoHoSo] = useState(false);
  const [loi, setLoi] = useState<string | null>(null);
  const [dangTra, setDangTra] = useState<string | null>(null);
  const [dangTaiPdf, setDangTaiPdf] = useState<string | null>(null);
  const [lanTai, setLanTai] = useState(0);
  const [keoTai, setKeoTai] = useState(false);

  useEffect(() => {
    phiCuaToiApi.danhSach()
      .then(setDuLieu)
      .catch((e: unknown) => {
        // 403 "tai khoan chua duoc gan ho so cu dan" (CuDanService) là eventual consistency
        // bình thường của resident_read, không phải cư dân thiếu quyền.
        if (e instanceof ApiError && e.status === 403) { setChuaCoHoSo(true); return; }
        setLoi(e instanceof ApiError ? e.detail : 'Không tải được khoản phí.');
      })
      .finally(() => setKeoTai(false));
  }, [lanTai]);

  useEffect(() => {
    if (tab !== 'giaoDich' || chuaCoHoSo) return;
    phiCuaToiApi.lichSu()
      .then(t => { setGiaoDich(t.items); setLoi(null); })
      .catch((e: unknown) => {
        setGiaoDich([]);
        if (e instanceof ApiError && e.status === 403) { setChuaCoHoSo(true); return; }
        setLoi(e instanceof ApiError ? e.detail : 'Không tải được lịch sử giao dịch.');
      });
  }, [tab, chuaCoHoSo, lanTai]);

  /**
   * Idempotency-Key sinh trong `phiCuaToiApi.traMoMo` và giữ trong bộ nhớ theo hóa đơn.
   * Xử lý lỗi ở đây PHẢI phân biệt theo mã trạng thái — xóa khóa vô điều kiện mỗi khi lỗi
   * sẽ khiến lần bấm lại sinh khóa MỚI ngay cả khi backend còn đang xử lý yêu cầu trước.
   */
  async function traTien(hd: HoaDon) {
    setLoi(null);
    setDangTra(hd.id);
    let payUrl: string;
    try {
      ({ payUrl } = await phiCuaToiApi.traMoMo(hd.id));
    } catch (e: unknown) {
      if (e instanceof ApiError) {
        if (e.status === 409) {
          // Cùng khóa, yêu cầu trước CHƯA xong. Giữ nguyên khóa: thử lại sẽ hội tụ về đúng
          // một kết quả thay vì tạo một đơn MoMo thứ hai.
          setLoi('Yêu cầu thanh toán trước đó của hóa đơn này đang được xử lý, vui lòng đợi giây lát rồi bấm lại.');
        } else if (e.status === 422) {
          // Cùng khóa nhưng nội dung khác — an toàn để cấp khóa mới.
          xoaKhoaIdempotency(hd.id);
          setLoi('Phiên thanh toán trước của hóa đơn này không còn hợp lệ, vui lòng bấm lại để tạo phiên mới.');
        } else {
          // Các lỗi khác xảy ra TRƯỚC khi backend chiếm khóa — chưa có gì commit, xóa khóa.
          xoaKhoaIdempotency(hd.id);
          setLoi(e.detail || 'Không tạo được đơn thanh toán.');
        }
      } else {
        // Mất kết nối — không rõ backend đã nhận yêu cầu hay chưa, nên KHÔNG xóa khóa.
        setLoi('Không kết nối được máy chủ, vui lòng thử lại.');
      }
      setDangTra(null);
      return;
    }

    // Phần tương đương BillingReturnPage của web: chờ trình duyệt đóng rồi xác nhận với MoMo.
    try {
      const orderId = (await moTrangMoMo(payUrl)) ?? (await timDonDangCho(hd.id));
      if (orderId) {
        const p = await xacNhan(orderId);
        toast(p.status === 'SUCCEEDED' ? 'Thanh toán thành công.' : 'Thanh toán chưa hoàn tất.', 'Kết quả thanh toán');
        // Dọn ĐÚNG khóa của hóa đơn vừa trả (app biết sẵn `hd.id`, không cần `hoaDonVuaTra()`).
        // Còn PENDING tức MoMo chưa có kết quả (cư dân đóng trình duyệt giữa chừng): giữ khóa
        // để lần bấm lại phát lại đúng payUrl cũ.
        if (p.status !== 'PENDING') xoaKhoaIdempotency(hd.id);
      }
    } catch {
      toast('Không xác nhận được giao dịch.', 'Kết quả thanh toán');
    } finally {
      setDangTra(null);
      setGiaoDich(null);
      setLanTai(n => n + 1);
    }
  }

  async function taiPdf(hd: HoaDon) {
    setLoi(null);
    setDangTaiPdf(hd.id);
    try {
      await phiCuaToiApi.taiPdf(hd);
    } catch (e: unknown) {
      setLoi(e instanceof ApiError ? e.detail : 'Không tải được file PDF.');
    } finally {
      setDangTaiPdf(null);
    }
  }

  function taiLai() {
    setKeoTai(true);
    setLoi(null);
    setGiaoDich(null);
    setLanTai(n => n + 1);
  }

  const header = (
    <Text style={text.muted}>
      {duLieu ? <>Căn hộ <Text style={s.maCan}>{duLieu.apartmentCode}</Text></> : 'Khoản phí và lịch sử thanh toán của căn hộ'}
    </Text>
  );

  if (chuaCoHoSo) return <Screen onRefresh={() => { setChuaCoHoSo(false); taiLai(); }} refreshing={keoTai}>{header}<DangThietLapHoSo /></Screen>;
  if (loi && !duLieu) {
    return (
      <Screen>
        {header}
        <Alert tone="danger" title="Không tải được khoản phí"
          action={<Button variant="secondary" icon="refresh" title="Thử lại" onPress={() => { setLoi(null); setLanTai(n => n + 1); }} />}>
          {loi}
        </Alert>
      </Screen>
    );
  }
  if (!duLieu) return <Screen>{header}<LoadingState label="Đang tải khoản phí…" /></Screen>;

  const conNo = duLieu.totalDue > 0;

  return (
    <Screen onRefresh={taiLai} refreshing={keoTai}>
      {header}

      {/* Số tiền còn nợ là thứ cư dân cần thấy đầu tiên */}
      <Panel>
        <View style={s.row}>
          <Ionicons name="wallet-outline" size={28} color={conNo ? colors.warning : colors.success} />
          <View style={{ flex: 1 }}>
            <Text style={text.muted}>Còn nợ</Text>
            <Text style={[s.money, { color: conNo ? colors.text : colors.success }]}>{tien(duLieu.totalDue)}</Text>
          </View>
          {!conNo && <Badge tone="success">Đã thanh toán hết</Badge>}
        </View>
      </Panel>

      {loi && (
        <Alert tone="danger" action={<Button variant="ghost" title="Đóng" onPress={() => setLoi(null)} />}>{loi}</Alert>
      )}

      <Segmented value={tab} onChange={v => { if (v === 'giaoDich' && tab !== v) setGiaoDich(null); setTab(v); }} options={[
        { value: 'phi', label: 'Khoản phí' },
        { value: 'giaoDich', label: 'Lịch sử giao dịch' },
      ]} />

      {tab === 'phi' && (
        <>
          {duLieu.page.items.length === 0 && (
            <Panel><EmptyState icon="receipt-outline" title="Chưa có khoản phí nào" description="Hóa đơn hằng tháng của căn hộ sẽ hiện ở đây." /></Panel>
          )}
          {duLieu.page.items.map(hd => {
            const cfg = STATUS_CFG[hd.status] ?? STATUS_CFG.UNPAID;
            const coTheTra = hd.status === 'UNPAID' || hd.status === 'OVERDUE';
            return (
              <Panel key={hd.id}>
                <View style={[s.row, { alignItems: 'flex-start' }]}>
                  <View style={{ flex: 1, gap: 2 }}>
                    <Text style={text.strong}>Kỳ {hd.period} — {hd.code}</Text>
                    <Text style={[text.muted, hd.status === 'OVERDUE' && { color: colors.danger }]}>Hạn thanh toán {hd.dueDate}</Text>
                  </View>
                  <View style={{ alignItems: 'flex-end', gap: space.xs }}>
                    <Text style={s.moneySm}>{tien(hd.totalAmount)}</Text>
                    <Badge tone={cfg.tone}>{cfg.label}</Badge>
                  </View>
                </View>

                <View>
                  {hd.items.map(d => (
                    <View key={d.id} style={s.dong}>
                      <View style={{ flex: 1, gap: 2 }}>
                        <Text style={s.loaiPhi}>{TEN_LOAI_PHI[d.feeTypeCode] ?? d.feeTypeCode}</Text>
                        <Text style={text.body}>{d.name}</Text>
                        {moTaChiSo(d) && <Text style={s.loaiPhi}>{moTaChiSo(d)}</Text>}
                      </View>
                      <Text style={text.body}>{tien(d.amount)}</Text>
                    </View>
                  ))}
                </View>

                {hd.note ? <Text style={text.muted}>{hd.note}</Text> : null}

                <Button
                  variant="secondary"
                  icon="download-outline"
                  loading={dangTaiPdf === hd.id}
                  title={dangTaiPdf === hd.id ? 'Đang tải…' : hd.status === 'PAID' ? 'Tải biên nhận PDF' : 'Tải PDF'}
                  onPress={() => void taiPdf(hd)}
                />
                {coTheTra && (
                  <Button
                    icon="phone-portrait-outline"
                    loading={dangTra === hd.id}
                    title={dangTra === hd.id ? 'Đang chuyển tới MoMo…' : `Thanh toán MoMo · ${tien(hd.totalAmount)}`}
                    onPress={() => traTien(hd)}
                  />
                )}
                {hd.status === 'PROCESSING' && (
                  <View style={s.row}>
                    <Ionicons name="hourglass-outline" size={16} color={colors.textMuted} />
                    <Text style={text.muted}>Đang chờ kết quả từ cổng thanh toán…</Text>
                  </View>
                )}
              </Panel>
            );
          })}
        </>
      )}

      {tab === 'giaoDich' && (
        <Panel title="Lịch sử giao dịch" icon="time-outline">
          {giaoDich === null ? <LoadingState label="Đang tải giao dịch…" />
            : giaoDich.length === 0 ? <EmptyState icon="time-outline" title="Chưa có giao dịch nào" description="Sau khi bạn thanh toán, giao dịch sẽ được ghi lại ở đây." />
            : giaoDich.map(g => {
              const st = TEN_TRANG_THAI_GIAO_DICH[g.status];
              const icon: IconName = g.method === 'MOMO' ? 'phone-portrait-outline' : 'cash-outline';
              return (
                <ListItem
                  key={g.id}
                  icon={icon}
                  title={`${g.invoiceCode ?? '—'} · ${g.method === 'MOMO' ? 'MoMo' : 'Tiền mặt'}`}
                  subtitle={
                    <View style={{ gap: 2 }}>
                      <Text style={s.loaiPhi}>{(g.paidAt ?? g.createdAt).replace('T', ' ').slice(0, 19)}</Text>
                      <Text style={s.loaiPhi} numberOfLines={1}>Mã GD: {g.providerTxnId ?? g.orderId ?? '—'}</Text>
                    </View>
                  }
                  right={
                    <View style={{ alignItems: 'flex-end', gap: space.xs }}>
                      <Text style={text.strong}>{tien(g.amount)}</Text>
                      <Badge tone={st.tone}>{st.label}</Badge>
                    </View>
                  }
                />
              );
            })}
        </Panel>
      )}
    </Screen>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: space.md },
  maCan: { fontWeight: '700', color: colors.primary },
  money: { fontSize: 26, fontWeight: '700' },
  moneySm: { fontSize: 16, fontWeight: '700', color: colors.text },
  dong: { flexDirection: 'row', gap: space.md, paddingVertical: space.sm, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
  loaiPhi: { fontSize: 12, color: colors.textMuted },
});
