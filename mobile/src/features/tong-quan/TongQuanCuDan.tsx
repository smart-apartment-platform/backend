import { useEffect, useState, type ReactNode } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { router, type Href } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import {
  napSoLieuCuDan, type CanHoCuaToi, type PhiCanThanhToan,
  type LoaiThongBao, type ThongBao, type TrangThaiYeuCau, type YeuCau,
} from '../../api/bangDieuKhienCuDan';
import { useAuth } from '../../auth/useAuth';
import {
  Alert, Badge, Button, EmptyState, LoadingState, Panel, Screen, colors, radius, space, text, useLoader,
  type IconName, type Tone,
} from '../../ui';
import { LichSapToi } from './LichSapToi';
import { KhachHomNay } from './KhachHomNay';
import { ResidentSosPanel } from './ResidentSosPanel';
import { ngay, tien } from './dinhDang';

/**
 * Bảng điều khiển của CƯ DÂN — port từ web ResidentDashboardPage.
 * Cư dân chỉ quan tâm căn của mình và số tiền mình phải trả.
 */

const xemTatCa = (to: Href) => <Button title="Xem tất cả" variant="ghost" onPress={() => router.push(to)} style={s.xemTatCa} />;

/** Bốn việc cư dân hay làm nhất: ô lớn, dễ bấm bằng ngón tay. */
const THAO_TAC: { to: Href; nhan: string; icon: IconName; chinh?: boolean }[] = [
  { to: '/phi', nhan: 'Thanh toán phí', icon: 'wallet-outline', chinh: true },
  { to: '/khach', nhan: 'Đăng ký khách', icon: 'person-add-outline' },
  { to: '/phan-anh', nhan: 'Gửi yêu cầu', icon: 'send-outline' },
  { to: '/tien-ich', nhan: 'Đặt tiện ích', icon: 'calendar-outline' },
];

function ThaoTacNhanh() {
  return (
    <View style={s.quick} accessibilityLabel="Thao tác nhanh">
      {THAO_TAC.map(t => (
        <Pressable key={t.nhan} onPress={() => router.push(t.to)}
          style={({ pressed }) => [s.quickItem, t.chinh && s.quickPay, pressed && { opacity: 0.8 }]}>
          <View style={[s.quickIcon, t.chinh && { backgroundColor: 'rgba(255,255,255,0.2)' }]}>
            <Ionicons name={t.icon} size={20} color={t.chinh ? '#fff' : colors.primary} />
          </View>
          <Text style={[s.quickText, t.chinh && { color: '#fff' }]}>{t.nhan}</Text>
        </Pressable>
      ))}
    </View>
  );
}

function DongThuocTinh({ icon, nhan, giaTri }: { icon: IconName; nhan: string; giaTri: string }) {
  return (
    <View style={s.row}>
      <Ionicons name={icon} size={16} color={colors.textMuted} />
      <Text style={text.muted}>{nhan}</Text>
      <Text style={[text.strong, { marginLeft: 'auto' }]}>{giaTri}</Text>
    </View>
  );
}

function TheCanHo({ c }: { c: CanHoCuaToi | null }) {
  if (!c) {
    return (
      <Panel title="Căn hộ của tôi" icon="home-outline">
        <EmptyState icon="home-outline" title="Chưa gắn căn hộ"
          description="Hồ sơ của bạn chưa gắn với căn hộ nào. Liên hệ ban quản lý để được cập nhật." />
      </Panel>
    );
  }

  // Thiếu dữ liệu danh mục thì nói thẳng thay vì hiện "0 m²" — số 0 trông như một sự thật.
  const soHoacTrong = (v: number | null, don: string) => (v == null ? '—' : `${v} ${don}`.trim());

  return (
    <Panel title="Căn hộ của tôi" icon="home-outline" actions={xemTatCa('/can-ho')}>
      <View>
        <Text style={s.bigCode}>{c.maCanHo}</Text>
        <Text style={text.muted}>Tòa {c.toa}{c.tang != null && ` · Tầng ${c.tang}`}</Text>
      </View>
      <View>
        <DongThuocTinh icon="resize-outline" nhan="Diện tích" giaTri={soHoacTrong(c.dienTich, 'm²')} />
        <DongThuocTinh icon="bed-outline" nhan="Phòng ngủ" giaTri={soHoacTrong(c.phongNgu, '')} />
        <DongThuocTinh icon="water-outline" nhan="Phòng tắm" giaTri={soHoacTrong(c.phongTam, '')} />
        <DongThuocTinh icon="receipt-outline" nhan="Phí hàng tháng" giaTri={c.phiThang == null ? '—' : tien(c.phiThang * 1000)} />
      </View>
      {c.nguoiO.length > 0 && (
        <View style={{ gap: space.sm }}>
          <Text style={s.eyebrow}>Đang cư trú ({c.nguoiO.length})</Text>
          <View style={s.chips}>{c.nguoiO.map(t => <Text key={t} style={s.chip}>{t}</Text>)}</View>
        </View>
      )}
    </Panel>
  );
}

function ThePhi({ p }: { p: PhiCanThanhToan }) {
  const sach = p.tongConNo <= 0;

  return (
    <Panel title="Phí cần thanh toán" icon="wallet-outline">
      <View>
        <Text style={[s.money, sach && { color: colors.success }]}>{tien(p.tongConNo)}</Text>
        <Text style={text.muted}>{sach ? 'Bạn không còn khoản nào phải trả' : `${p.soHoaDon} hóa đơn chưa thanh toán`}</Text>
      </View>

      {!sach && p.hanGanNhat && (
        <Badge tone={p.coQuaHan ? 'danger' : 'warning'}>
          {p.coQuaHan ? `Đã quá hạn ${ngay(p.hanGanNhat)}` : `Hạn gần nhất ${ngay(p.hanGanNhat)}`}
        </Badge>
      )}

      {p.sapDenHan.length > 0 && (
        <View>
          {p.sapDenHan.map(h => (
            <View key={h.id} style={s.row}>
              <Text style={text.strong}>Kỳ {h.ky}</Text>
              <Text style={[s.xs, h.quaHan && { color: colors.danger }]}>{h.quaHan ? 'quá hạn' : 'hạn'} {ngay(h.hanTra)}</Text>
              <Text style={[text.strong, { marginLeft: 'auto' }]}>{tien(h.soTien)}</Text>
            </View>
          ))}
          {p.soHoaDon > p.sapDenHan.length && (
            <Text style={[s.xs, { marginTop: space.sm }]}>và {p.soHoaDon - p.sapDenHan.length} hóa đơn khác</Text>
          )}
        </View>
      )}

      {sach && p.kyDaTraGanNhat && (
        <View style={[s.row, { flexWrap: 'wrap' }]}>
          <Ionicons name="checkmark-circle" size={16} color={colors.success} />
          <Text style={text.muted}>Kỳ gần nhất đã thanh toán: <Text style={{ fontWeight: '700', color: colors.primary }}>{p.kyDaTraGanNhat}</Text></Text>
        </View>
      )}

      <Button title={sach ? 'Xem lịch sử giao dịch' : 'Thanh toán ngay'} variant={sach ? 'secondary' : 'primary'}
        icon="arrow-forward" onPress={() => router.push('/phi')} />
    </Panel>
  );
}

const LOAI_THONG_BAO: Record<LoaiThongBao, { nhan: string; tone: Tone }> = {
  YEU_CAU: { nhan: 'Yêu cầu', tone: 'primary' },
  TIEN_ICH: { nhan: 'Tiện ích', tone: 'success' },
  PHUONG_TIEN: { nhan: 'Phương tiện', tone: 'warning' },
  CHUNG: { nhan: 'Chung', tone: 'neutral' },
};

function TheThongBao({ ds }: { ds: ThongBao[] }) {
  const chuaDoc = ds.filter(t => !t.daDoc).length;

  return (
    <Panel
      title={<View style={[s.row, { paddingVertical: 0 }]}><Text style={s.panelTitle}>Thông báo mới</Text>{chuaDoc > 0 && <Badge tone="danger">{chuaDoc} chưa đọc</Badge>}</View>}
      icon="notifications-outline"
      actions={xemTatCa('/thong-bao')}
    >
      {ds.length === 0 ? (
        <EmptyState icon="notifications-outline" title="Không có thông báo nào" description="Tin từ ban quản lý sẽ hiện ở đây." />
      ) : (
        <View>
          {ds.map(t => {
            const m = LOAI_THONG_BAO[t.loai];
            // Thanh dọc đánh dấu chưa đọc — kèm chữ đậm để không phụ thuộc riêng vào màu.
            return (
              <View key={t.id} style={[s.notice, !t.daDoc && s.noticeUnread]}>
                <View style={[s.row, { paddingVertical: 0 }]}>
                  <Badge tone={m.tone}>{m.nhan}</Badge>
                  <Text style={[text.body, { flex: 1, fontWeight: t.daDoc ? '400' : '700' }]} numberOfLines={1}>{t.tieuDe}</Text>
                  <Text style={s.xs}>{ngay(t.ngay)}</Text>
                </View>
                <Text style={text.muted}>{t.noiDung}</Text>
              </View>
            );
          })}
        </View>
      )}
    </Panel>
  );
}

const TRANG_THAI_YEU_CAU: Record<TrangThaiYeuCau, { nhan: string; tone: Tone }> = {
  NEW: { nhan: 'Mới gửi', tone: 'warning' },
  PROCESSING: { nhan: 'Đang xử lý', tone: 'primary' },
};

function TheYeuCau({ ds }: { ds: YeuCau[] }) {
  return (
    <Panel title="Yêu cầu đang xử lý" icon="clipboard-outline" actions={xemTatCa('/phan-anh')}>
      {ds.length === 0 ? (
        <EmptyState icon="construct-outline" title="Không có yêu cầu nào đang chờ xử lý"
          action={<Button title="Gửi yêu cầu mới" icon="send-outline" variant="secondary" onPress={() => router.push('/phan-anh')} />} />
      ) : (
        <View>
          {ds.map(y => {
            const m = TRANG_THAI_YEU_CAU[y.trangThai];
            return (
              <View key={y.id} style={s.row}>
                <Ionicons name="construct-outline" size={16} color={colors.textMuted} />
                <View style={{ flex: 1 }}>
                  <Text style={text.strong} numberOfLines={1}>{y.tieuDe}</Text>
                  <Text style={s.xs}>Gửi ngày {ngay(y.ngayGui)}</Text>
                </View>
                <Badge tone={m.tone}>{m.nhan}</Badge>
              </View>
            );
          })}
        </View>
      )}
    </Panel>
  );
}

const choTai = (title: string, icon: IconName): ReactNode => <Panel title={title} icon={icon}><LoadingState /></Panel>;

export default function TongQuanScreen() {
  const { user } = useAuth();
  const { data: d, error: loi, loading, refreshing, reload, refresh } = useLoader(napSoLieuCuDan);
  // Kéo để tải lại cũng làm mới hai thẻ tự tải riêng (khách hôm nay, lịch).
  const [lanTai, setLanTai] = useState(0);

  useEffect(() => { void reload(); }, []); // eslint-disable-line react-hooks/exhaustive-deps

  const ten = user?.fullName || user?.username || 'Cư dân';
  const maCan = d?.canHo.duLieu?.maCanHo;
  const choSoLieu = !d && !loi;

  return (
    <Screen refreshing={refreshing} onRefresh={() => { setLanTai(n => n + 1); void refresh(); }}>
      <Text style={text.muted}>Xin chào <Text style={{ fontWeight: '700', color: colors.primary }}>{ten}</Text>{maCan && ` · Căn hộ ${maCan}`}</Text>

      {/* Nút SOS đứng ngoài trạng thái tải: số liệu lỗi hay đang tải vẫn gọi cứu hộ được. */}
      <ResidentSosPanel />

      <ThaoTacNhanh />

      {loi && (
        <Alert tone="danger" title="Không tải được số liệu tổng quan"
          action={<Button title="Thử lại" icon="refresh" variant="secondary" loading={loading} onPress={() => void reload()} />}>
          {loi}
        </Alert>
      )}

      {/* Khách hôm nay và lịch tải riêng nên vẫn hiện khi số liệu tổng quan lỗi. */}
      {/* Web chia hai cột; mobile xếp một cột theo đúng thứ tự cột chính rồi cột phụ. */}
      {d ? <ThePhi p={d.phi.duLieu} /> : choSoLieu && choTai('Phí cần thanh toán', 'wallet-outline')}
      {d ? <TheThongBao ds={d.thongBao.duLieu} /> : choSoLieu && choTai('Thông báo mới', 'notifications-outline')}
      <LichSapToi lanTaiNgoai={lanTai} />
      <KhachHomNay lanTaiNgoai={lanTai} />
      {d ? <TheYeuCau ds={d.yeuCau.duLieu} /> : choSoLieu && choTai('Yêu cầu đang xử lý', 'clipboard-outline')}
      {d ? <TheCanHo c={d.canHo.duLieu} /> : choSoLieu && choTai('Căn hộ của tôi', 'home-outline')}
    </Screen>
  );
}

const s = StyleSheet.create({
  quick: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  quickItem: {
    width: '48%', flexGrow: 1, flexDirection: 'row', alignItems: 'center', gap: space.sm, minHeight: 56,
    padding: space.md, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface,
  },
  quickPay: { backgroundColor: colors.primary, borderColor: colors.primary },
  quickIcon: { width: 36, height: 36, borderRadius: 18, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.primaryLight },
  quickText: { flex: 1, fontSize: 14, fontWeight: '600', color: colors.text },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm, paddingVertical: 6 },
  xs: { fontSize: 12, color: colors.textMuted },
  bigCode: { fontSize: 26, fontWeight: '800', color: colors.primary },
  money: { fontSize: 26, fontWeight: '800', color: colors.text },
  eyebrow: { fontSize: 12, fontWeight: '700', color: colors.textMuted, textTransform: 'uppercase' },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: space.xs },
  chip: { fontSize: 13, color: colors.text, backgroundColor: '#eef1f5', paddingHorizontal: 10, paddingVertical: 4, borderRadius: 999 },
  panelTitle: { fontSize: 16, fontWeight: '600', color: colors.text },
  notice: { gap: 4, paddingVertical: space.sm, paddingLeft: space.md, borderLeftWidth: 3, borderLeftColor: 'transparent' },
  noticeUnread: { borderLeftColor: colors.primary },
  xemTatCa: { minHeight: 32, paddingHorizontal: space.sm },
});
