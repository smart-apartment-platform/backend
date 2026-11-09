import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import * as WebBrowser from 'expo-web-browser';
import { invoicesApi, type Invoice, type GenerateResult } from '../../../api/invoices';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, ListItem, LoadingState, Panel, Screen,
  colors, confirm, radius, space, text, toast, type Tone,
} from '../../../ui';
import { CON_NO, STATUS_CFG, displayStatus, doiLoi, formatPeriod, type DisplayStatus } from '../../../features/thu-phi/billingShared';
import { InvoiceFormModal } from '../../../features/thu-phi/InvoiceFormModal';
import { BulkGenerateModal } from '../../../features/thu-phi/BulkGenerateModal';
import { InvoiceDetail } from '../../../features/thu-phi/InvoiceDetail';
import { FeeTypesModal } from '../../../features/thu-phi/FeeTypesModal';
import { ReportModal } from '../../../features/thu-phi/ReportModal';
import { AutoRunPanel } from '../../../features/thu-phi/AutoRunPanel';
import { MeterImportModal } from '../../../features/can-ho-ql/MeterImportModal';

const STATUS_FILTERS: { value: '' | DisplayStatus; label: string }[] = [
  { value: '', label: 'Tất cả trạng thái' }, { value: 'PAID', label: 'Đã thu' }, { value: 'UNPAID', label: 'Chưa thu' },
  { value: 'PROCESSING', label: 'Đang xử lý' }, { value: 'OVERDUE', label: 'Quá hạn' }, { value: 'CANCELLED', label: 'Đã hủy' },
];

/** Quản lý phí & hóa đơn — port từ web BillingManagementPage. Bảng → danh sách thẻ, khung chi tiết → trang trượt. */
export default function BillingManagementScreen() {
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<'' | DisplayStatus>('');
  const [modal, setModal] = useState<'create' | 'edit' | 'bulk' | 'feeTypes' | 'report' | 'meter' | 'detail' | null>(null);
  const [selected, setSelected] = useState<Invoice | null>(null);
  const [refreshing, setRefreshing] = useState(false);
  const [loiTrang, setLoiTrang] = useState('');
  const [acting, setActing] = useState<'momo' | 'manual' | 'cancel' | null>(null);
  const [actionErr, setActionErr] = useState('');
  const [taiPdf, setTaiPdf] = useState(false);

  // Sau khi tải lại, đồng bộ `selected` theo id để phản ánh trạng thái mới nhất.
  const load = useCallback(async () => {
    setLoading(true);
    setLoiTrang('');
    try {
      const data = await invoicesApi.list();
      setInvoices(data);
      setSelected(prev => (prev ? data.find(x => x.id === prev.id) ?? null : null));
    } catch (err) {
      setLoiTrang(doiLoi(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const handleRefresh = async () => { setRefreshing(true); await load(); setRefreshing(false); };

  const filtered = invoices.filter(i =>
    (i.apartment.toLowerCase().includes(search.toLowerCase()) || i.code.toLowerCase().includes(search.toLowerCase())) &&
    (statusFilter ? displayStatus(i) === statusFilter : true)
  );

  /** Chọn hóa đơn để xem chi tiết. */
  const chon = (inv: Invoice) => {
    setSelected(inv);
    setActionErr('');
    setModal('detail');
  };

  /** Cập nhật một hóa đơn tại chỗ (từ create/edit/cancel) mà không cần tải lại cả danh sách. */
  const applyUpdated = (i: Invoice) => {
    setInvoices(prev => {
      const idx = prev.findIndex(x => x.id === i.id);
      return idx >= 0 ? prev.map(x => x.id === i.id ? i : x) : [i, ...prev];
    });
    setSelected(prev => (prev?.id === i.id || !prev) ? i : prev);
  };

  const handleSave = (i: Invoice) => {
    applyUpdated(i);
    toast(modal === 'edit' ? 'Đã cập nhật hóa đơn.' : 'Đã tạo hóa đơn mới.');
  };

  const handleBulkDone = async (r: GenerateResult) => {
    // Báo rõ từng lý do bỏ qua thay vì một con số gộp.
    const bo: string[] = [];
    if (r.alreadyInvoiced) bo.push(`${r.alreadyInvoiced} căn đã có hóa đơn kỳ này`);
    if (r.noFee) bo.push(`${r.noFee} căn chưa đặt phí quản lý`);
    if (r.notFound) bo.push(`${r.notFound} mã căn không có trong danh mục`);
    toast(`Đã tạo ${r.created} hóa đơn${bo.length ? ` — bỏ qua ${bo.join(', ')}` : ''}.`);
    await load();
  };

  /** Backend không có endpoint xóa hóa đơn — "hủy" (PATCH status=CANCELLED) là hành động thay thế duy nhất. */
  const cancelInvoice = async (inv: Invoice) => {
    const ok = await confirm({
      title: `Hủy hóa đơn căn hộ "${inv.apartment}"?`,
      message: `Kỳ ${formatPeriod(inv.period)}. Hành động này không thể hoàn tác.`,
      confirmText: 'Xác nhận hủy', danger: true,
    });
    if (!ok) return;
    setActing('cancel'); setActionErr('');
    try {
      applyUpdated(await invoicesApi.cancel(inv.id));
      toast('Đã hủy hóa đơn.');
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    } finally { setActing(null); }
  };

  /**
   * PROCESSING = đang có một đơn MoMo còn sống: mời "Thanh toán MoMo" lên trên nó là 409, còn
   * "Ghi nhận đã thu" vô hiệu đơn cư dân đang mở dở. PAID/CANCELLED thì backend chặn hẳn.
   */
  const coTheThanhToan = (i: Invoice) =>
    i.status !== 'PAID' && i.status !== 'CANCELLED' && i.status !== 'PROCESSING';

  /** Hủy thì cho cả PROCESSING — đường thoát duy nhất của một hóa đơn kẹt đơn MoMo treo. */
  const coTheHuy = (i: Invoice) => i.status !== 'PAID' && i.status !== 'CANCELLED';

  // Web chuyển cả trang sang payUrl; app mở trong phiên trình duyệt, đóng lại thì tải lại danh sách.
  const payMoMo = async () => {
    if (!selected) return;
    setActing('momo'); setActionErr('');
    try {
      const { payUrl } = await invoicesApi.payMoMo(selected.id);
      await WebBrowser.openAuthSessionAsync(payUrl);
      await load();
    } catch (err) {
      setActionErr(doiLoi(err));
    } finally {
      setActing(null);
    }
  };

  const recordManual = async () => {
    if (!selected) return;
    setActing('manual'); setActionErr('');
    try {
      await invoicesApi.recordManual(selected.id, selected.total);
      toast('Đã ghi nhận thanh toán.');
      await load();
    } catch (err) {
      setActionErr(doiLoi(err));
    } finally {
      setActing(null);
    }
  };

  const downloadPdf = async () => {
    if (!selected) return;
    setTaiPdf(true);
    try { await invoicesApi.taiPdf(selected); }
    catch (err) { toast(doiLoi(err), 'Lỗi'); }
    finally { setTaiPdf(false); }
  };

  const totalRevenue = invoices.filter(i => i.status === 'PAID').reduce((sum, i) => sum + i.total, 0);
  const totalPending = invoices
    .filter(i => CON_NO.includes(displayStatus(i)))
    .reduce((sum, i) => sum + i.total, 0);

  const danhSach = () => {
    if (loading && !invoices.length) return <LoadingState />;
    if (loiTrang && !invoices.length) return null;
    if (!filtered.length) {
      return invoices.length
        ? <EmptyState icon="receipt-outline" title="Không có hóa đơn nào phù hợp"
            description="Thử đổi từ khóa tìm kiếm hoặc bộ lọc trạng thái." />
        : <EmptyState icon="receipt-outline" title="Chưa có hóa đơn nào"
            description="Tạo hóa đơn cho từng căn hoặc tạo hàng loạt cho cả kỳ."
            action={<Button title="Tạo hàng loạt" icon="layers-outline" onPress={() => setModal('bulk')} />} />;
    }
    return (
      <Panel style={{ paddingVertical: 0, gap: 0 }}>
        {filtered.map((inv, idx) => {
          const st = STATUS_CFG[displayStatus(inv)];
          return (
            <View key={inv.id} style={idx ? s.sep : undefined}>
              <ListItem
                onPress={() => chon(inv)}
                title={<Text style={text.strong}>{inv.apartment} <Text style={text.muted}>{inv.code}</Text></Text>}
                subtitle={`Kỳ ${formatPeriod(inv.period)} · Hạn ${inv.dueDate}`}
                right={<View style={{ alignItems: 'flex-end', gap: 4 }}>
                  <Text style={text.strong}>{inv.total.toLocaleString()}k</Text>
                  <Badge tone={st.tone}>{st.label}</Badge>
                </View>}
                chevron
              />
            </View>
          );
        })}
      </Panel>
    );
  };

  return (
    <Screen onRefresh={() => void handleRefresh()} refreshing={refreshing}>
      {modal === 'create' && <InvoiceFormModal onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'edit' && selected && <InvoiceFormModal inv={selected} onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'bulk' && <BulkGenerateModal daCo={invoices} onClose={() => setModal(null)} onDone={r => void handleBulkDone(r)} />}
      {modal === 'feeTypes' && <FeeTypesModal onClose={() => setModal(null)} />}
      {modal === 'report' && <ReportModal onClose={() => setModal(null)} />}
      {modal === 'meter' && <MeterImportModal onClose={() => setModal(null)} onDone={() => void load()} />}
      {modal === 'detail' && selected && (
        <InvoiceDetail
          inv={selected}
          acting={acting}
          actionErr={actionErr}
          canPay={coTheThanhToan(selected)}
          canCancel={coTheHuy(selected)}
          onClose={() => setModal(null)}
          // iOS không mở Modal mới khi Modal cũ đang trượt xuống — đóng trước rồi mới mở form sửa.
          onEdit={() => { setModal(null); setTimeout(() => setModal('edit'), 400); }}
          onRecordManual={() => void recordManual()}
          onPayMoMo={() => void payMoMo()}
          onCancel={() => void cancelInvoice(selected)}
          downloadingPdf={taiPdf}
          onDownloadPdf={() => void downloadPdf()}
        />
      )}

      <Text style={text.muted}>Theo dõi các khoản thu phí dịch vụ chung cư hàng tháng.</Text>

      <View style={s.actions}>
        <Button title="Tạo hóa đơn" icon="add" onPress={() => setModal('create')} />
        <Button title="Tạo hàng loạt" icon="layers-outline" variant="secondary" onPress={() => setModal('bulk')} />
        <Button title="Đơn giá" icon="pricetags-outline" variant="secondary" onPress={() => setModal('feeTypes')} />
        <Button title="Xuất báo cáo" icon="document-text-outline" variant="secondary" onPress={() => setModal('report')} />
        <Button title="Nhập chỉ số điện nước" icon="speedometer-outline" variant="secondary" onPress={() => setModal('meter')} />
      </View>

      {loiTrang ? (
        <Alert tone="danger" title="Không tải được danh sách hóa đơn"
          action={<Button title="Thử lại" variant="secondary" onPress={() => void handleRefresh()} />}>
          {loiTrang}
        </Alert>
      ) : null}

      <View style={s.stats}>
        <StatCard tone="success" label="Đã thu (PAID)" value={`${totalRevenue.toLocaleString()}k`} />
        <StatCard tone="warning" label="Chưa thu" value={`${totalPending.toLocaleString()}k`} hint="Gồm chưa thanh toán, đang xử lý và quá hạn" />
        <StatCard tone="neutral" label="Tổng hóa đơn" value={String(invoices.length)} />
      </View>

      <AutoRunPanel onRan={() => void load()} />

      <Field label="Tìm kiếm" value={search} onChangeText={setSearch} placeholder="Tìm căn hộ, mã hóa đơn…" autoCapitalize="none" />
      <ChonMot label="Trạng thái" value={statusFilter} options={STATUS_FILTERS} onChange={setStatusFilter} />
      <Text style={text.muted}>{filtered.length} hóa đơn</Text>
      {danhSach()}
    </Screen>
  );
}

function StatCard({ tone, label, value, hint }: { tone: Tone; label: string; value: string; hint?: string }) {
  const fg = tone === 'neutral' ? colors.text : tone === 'success' ? colors.success : colors.warning;
  return (
    <View style={s.stat}>
      <Text style={text.muted}>{label}</Text>
      <Text style={{ fontSize: 20, fontWeight: '700', color: fg }}>{value}</Text>
      {hint ? <Text style={{ fontSize: 11, color: colors.textMuted }}>{hint}</Text> : null}
    </View>
  );
}

const s = StyleSheet.create({
  actions: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  stats: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  stat: { flexGrow: 1, flexBasis: '30%', minWidth: 100, backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radius.lg, padding: space.md, gap: 2 },
  sep: { borderTopWidth: 1, borderColor: colors.border },
});
