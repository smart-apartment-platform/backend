import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { Platform, Pressable, StyleSheet, Switch, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { router } from 'expo-router';
import { managerApi, PRIORITY_LABEL, type RequestAssignmentInput, type RequestPriority, type ManagerBooking, type ManagerBookingStatus, type ManagerNotificationInput, type ManagerOverview, type ManagerRequest, type ManagerRequestStatus, type ManagerRevenueSummary } from '../../api/manager';
import { visitorsApi, type Visitor } from '../../api/visitors';
import { ApiError } from '../../api/client';
import { useQuyen } from '../../auth/useQuyen';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, HopThoai, LoadingState, Panel, Screen, Segmented,
  colors, confirm, radius, space, text, toast, toneColors, type IconName, type Tone,
} from '../../ui';
import { DinhKemPhanAnh, DongThoiGianPhanAnh, SaoDanhGia } from './PhanAnh';
import { nhanLoai } from './phanAnhNhan';
import { LichBaoTriQuanLy } from './LichBaoTriQuanLy';
import { RejectReasonModal } from './RejectReasonModal';
import { RequestAssignModal } from './RequestAssignModal';
import { errorText } from './vanHanh';

const emptyOverview: ManagerOverview = { residentCount: 0, pendingVisitors: 0, openRequests: 0, activeFacilities: 0, generalNotifications: 0 };
const emptyRevenue: ManagerRevenueSummary = { totalInvoices: 0, paidInvoices: 0, unpaidInvoices: 0, processingInvoices: 0, overdueInvoices: 0, cancelledInvoices: 0, billedAmount: 0, collectedAmount: 0, outstandingAmount: 0 };
const initialNotification: ManagerNotificationInput = { audience: 'GENERAL', title: '', content: '', type: 'ANNOUNCEMENT' };

type VisitorFilter = 'PENDING' | 'ALL' | 'HIEU_LUC' | 'TU_CHOI' | 'DA_HUY';
type RequestFilter = 'OPEN' | 'ALL' | 'DONE' | 'CANCELLED';
type PriorityFilter = 'ALL' | RequestPriority;
type BookingFilter = 'PENDING' | 'ALL' | 'CONFIRMED' | 'CANCELLED';
type RequestAction = { status: Exclude<ManagerRequestStatus, 'NEW'>; label: string; variant: 'primary' | 'secondary' | 'danger' };

const VISITOR_FILTERS: { value: VisitorFilter; label: string }[] = [
  { value: 'PENDING', label: 'Chờ duyệt' }, { value: 'ALL', label: 'Tất cả trạng thái' }, { value: 'HIEU_LUC', label: 'Đã duyệt' },
  { value: 'TU_CHOI', label: 'Từ chối' }, { value: 'DA_HUY', label: 'Đã hủy' },
];
const REQUEST_FILTERS: { value: RequestFilter; label: string }[] = [
  { value: 'OPEN', label: 'Đang cần xử lý' }, { value: 'ALL', label: 'Tất cả trạng thái' }, { value: 'DONE', label: 'Hoàn tất' }, { value: 'CANCELLED', label: 'Đã hủy' },
];
const PRIORITY_FILTERS: { value: PriorityFilter; label: string }[] = [
  { value: 'ALL', label: 'Mọi mức ưu tiên' },
  ...(['URGENT', 'HIGH', 'NORMAL', 'LOW'] as const).map(p => ({ value: p, label: PRIORITY_LABEL[p] })),
];
const BOOKING_FILTERS: { value: BookingFilter; label: string }[] = [
  { value: 'PENDING', label: 'Chờ duyệt' }, { value: 'ALL', label: 'Tất cả trạng thái' }, { value: 'CONFIRMED', label: 'Đã duyệt' }, { value: 'CANCELLED', label: 'Đã hủy' },
];

function dateText(value: string | null) {
  return value ? new Date(`${value}T00:00:00`).toLocaleDateString('vi-VN') : 'Chưa xác định';
}

function timeText(value: string) {
  return new Date(value).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' });
}

function moneyText(value: number) {
  return `${new Intl.NumberFormat('vi-VN').format(value)} đ`;
}

/** HET_HAN không lưu ở DB mà suy ra từ `expired` (spec 2026-10-02 mục 3.1). */
function visitorStatus(visitor: Visitor): { text: string; tone: Tone } {
  if (visitor.status === 'TU_CHOI') return { text: 'Từ chối', tone: 'danger' };
  if (visitor.status === 'DA_HUY') return { text: 'Đã hủy', tone: 'neutral' };
  if (visitor.expired) return { text: 'Hết hạn', tone: 'neutral' };
  if (visitor.status === 'HIEU_LUC') return { text: 'Đã duyệt', tone: 'success' };
  return { text: visitor.createdBy === 'BAO_VE' ? 'Chờ cư dân xác nhận' : 'Chờ duyệt', tone: 'warning' };
}

/** Quản lý chỉ duyệt khách đăng ký trước; vãng lai do cư dân/bảo vệ quyết (bảng 3.1). */
function isManagerPending(visitor: Visitor) {
  return visitor.createdBy === 'CU_DAN' && visitor.status === 'CHO_DUYET';
}

function timeRangeText(visitor: Visitor) {
  return `${timeText(visitor.validFrom)} – ${timeText(visitor.validTo)}`;
}

function requestStatusText(status: ManagerRequestStatus) {
  return { NEW: 'Mới', PROCESSING: 'Đang xử lý', DONE: 'Hoàn tất', CANCELLED: 'Đã hủy' }[status];
}

const PRIORITY_TONE: Record<RequestPriority, Tone> = { URGENT: 'danger', HIGH: 'warning', NORMAL: 'neutral', LOW: 'neutral' };
const PRIORITY_RANK: Record<RequestPriority, number> = { URGENT: 3, HIGH: 2, NORMAL: 1, LOW: 0 };

/** Quá hạn lên đầu, rồi ưu tiên cao trước; cùng hạng giữ thứ tự backend trả. */
function compareRequests(a: ManagerRequest, b: ManagerRequest) {
  return Number(!!b.overdue) - Number(!!a.overdue)
    || PRIORITY_RANK[b.priority ?? 'NORMAL'] - PRIORITY_RANK[a.priority ?? 'NORMAL'];
}

function bookingStatusText(status: ManagerBookingStatus) {
  return { PENDING: 'Chờ duyệt', CONFIRMED: 'Đã duyệt', CANCELLED: 'Đã hủy' }[status];
}

function statusTone(status: ManagerRequestStatus | ManagerBookingStatus): Tone {
  if (status === 'DONE' || status === 'CONFIRMED') return 'success';
  if (status === 'NEW') return 'primary';
  if (status === 'PENDING' || status === 'PROCESSING') return 'warning';
  return 'neutral';
}

/** Trạng thái có thể đổi sang (web là `<select>`; mobile là nút cho từng trạng thái khác hiện tại). */
function bookingOptions(status: ManagerBookingStatus): ManagerBookingStatus[] {
  if (status === 'PENDING') return ['PENDING', 'CONFIRMED', 'CANCELLED'];
  if (status === 'CONFIRMED') return ['CONFIRMED', 'CANCELLED'];
  return ['CANCELLED'];
}

function requestActions(status: ManagerRequestStatus): RequestAction[] {
  if (status === 'NEW') return [
    { status: 'PROCESSING', label: 'Tiếp nhận', variant: 'primary' },
    { status: 'CANCELLED', label: 'Hủy yêu cầu', variant: 'secondary' },
  ];
  if (status === 'PROCESSING') return [
    { status: 'DONE', label: 'Hoàn tất', variant: 'primary' },
    { status: 'CANCELLED', label: 'Hủy xử lý', variant: 'secondary' },
  ];
  return [];
}

/**
 * Xác nhận đổi trạng thái yêu cầu + ghi chú cho cư dân (không bắt buộc) trong một hộp thoại.
 * Bấm Không = không đổi trạng thái.
 */
function RequestActionModal({ request, action, onClose, onConfirm }: {
  request: ManagerRequest;
  action: RequestAction;
  onClose: () => void;
  onConfirm: (note: string) => void;
}) {
  const [note, setNote] = useState('');
  const huy = action.status === 'CANCELLED';
  const title = action.status === 'DONE' ? 'Xác nhận đã xử lý xong?' : action.status === 'PROCESSING' ? 'Tiếp nhận yêu cầu?' : `${action.label}?`;
  const submit = () => {
    onConfirm(note.trim().slice(0, 1000));
    onClose();
  };
  return (
    <HopThoai title={title} onClose={onClose} footer={<>
      <Button variant="secondary" title="Không" onPress={onClose} style={{ flex: 1 }} />
      <Button variant={huy ? 'danger' : 'primary'} title={action.label} onPress={submit} style={{ flex: 1 }} />
    </>}>
      <Text style={{ color: colors.textSecondary }}>Yêu cầu <Text style={{ fontWeight: '700' }}>"{request.title}"</Text> của căn hộ {request.apartmentCode}.</Text>
      <Field label="Ghi chú cho cư dân" hint="Không bắt buộc · hiển thị trên dòng thời gian của yêu cầu."
        multiline maxLength={1000} value={note} onChangeText={setNote} />
    </HopThoai>
  );
}

/** Ô số liệu (StatCard của web); có `to` thì bấm được để mở màn đó. */
function StatCard({ label, value, icon, tone = 'primary', to }: {
  label: string; value: ReactNode; icon: IconName; tone?: Tone; to?: string;
}) {
  const c = toneColors[tone];
  return (
    <Pressable onPress={to ? () => router.push(to as never) : undefined} disabled={!to} style={({ pressed }) => [s.stat, pressed && { opacity: 0.8 }]}>
      <View style={[s.statIcon, { backgroundColor: c.bg }]}><Ionicons name={icon} size={18} color={c.fg} /></View>
      <Text style={s.statValue}>{value}</Text>
      <Text style={text.muted}>{label}</Text>
    </Pressable>
  );
}

function Metric({ label, value, tone }: { label: string; value: string; tone?: Tone }) {
  return (
    <View style={[s.metric, tone && { borderLeftColor: toneColors[tone].fg }]}>
      <Text style={text.muted}>{label}</Text>
      <Text style={s.metricValue}>{value}</Text>
    </View>
  );
}

export type OperationsSection = 'tong-quan' | 'yeu-cau' | 'khach' | 'dat-cho' | 'lich-bao-tri' | 'thong-bao';

// Tiêu đề do header (auth/nav.ts) đặt; ở đây chỉ còn dòng mô tả.
const SECTION_SUB: Record<OperationsSection, string> = {
  'tong-quan': 'Số việc đang chờ của cư dân và tình hình thu phí.',
  'yeu-cau': 'Tiếp nhận và xử lý phản ánh, yêu cầu của cư dân.',
  khach: 'Khách cư dân đăng ký trước chờ ban quản lý duyệt.',
  'dat-cho': 'Lịch đặt tiện ích của cư dân.',
  'lich-bao-tri': 'Lịch bảo trì, cắt điện nước báo trước cho cư dân.',
  'thong-bao': 'Gửi thông báo toàn khu hoặc theo căn hộ.',
};

/**
 * Trang Điều hành tách theo khu: mỗi `section` là một màn ở /operations/<muc>, chỉ tải dữ liệu
 * mình cần. `tong-quan` (/operations) giữ các ô số liệu và thu phí.
 */
export function ManagerOperations({ section }: { section: OperationsSection }) {
  const [overview, setOverview] = useState(emptyOverview);
  const [revenue, setRevenue] = useState(emptyRevenue);
  const [visitors, setVisitors] = useState<Visitor[]>([]);
  const [requests, setRequests] = useState<ManagerRequest[]>([]);
  const [bookings, setBookings] = useState<ManagerBooking[]>([]);
  const [notification, setNotification] = useState(initialNotification);
  const [visitorFilter, setVisitorFilter] = useState<VisitorFilter>('PENDING');
  const [visitorQuery, setVisitorQuery] = useState('');
  const [requestFilter, setRequestFilter] = useState<RequestFilter>('OPEN');
  const [requestQuery, setRequestQuery] = useState('');
  const [priorityFilter, setPriorityFilter] = useState<PriorityFilter>('ALL');
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [assigning, setAssigning] = useState<ManagerRequest | null>(null);
  const [bookingFilter, setBookingFilter] = useState<BookingFilter>('PENDING');
  const [loading, setLoading] = useState(true);
  const [savingId, setSavingId] = useState('');
  const [sending, setSending] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [rejecting, setRejecting] = useState<Visitor | null>(null);
  const [pendingAction, setPendingAction] = useState<{ request: ManagerRequest; action: RequestAction } | null>(null);
  // Bảo vệ được cấp REQUEST_MANAGE/NOTIFICATION_SEND chỉ vào đúng section đó; section nào chỉ tải
  // API của mình. Tổng quan chỉ tải yêu cầu (thẻ "Quá hạn xử lý") khi có REQUEST_MANAGE.
  const coYeuCau = useQuyen().co('REQUEST_MANAGE');

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const tongQuan = section === 'tong-quan';
      await Promise.all([
        tongQuan && managerApi.overview().then(setOverview),
        tongQuan && managerApi.revenue().then(setRevenue),
        (tongQuan || section === 'khach') && visitorsApi.listAll({}).then(setVisitors),
        ((tongQuan && coYeuCau) || section === 'yeu-cau') && managerApi.requests().then(setRequests),
        (tongQuan || section === 'dat-cho') && managerApi.bookings().then(setBookings),
      ]);
    } catch (err) {
      setLoadError(errorText(err));
    } finally {
      setLoading(false);
    }
  }, [section, coYeuCau]);

  useEffect(() => { void load(); }, [load]);
  const hasData = section !== 'lich-bao-tri' && section !== 'thong-bao';

  const visibleVisitors = useMemo(() => {
    const query = visitorQuery.trim().toLowerCase();
    return visitors.filter(visitor => (visitorFilter === 'ALL' || (visitorFilter === 'PENDING' ? isManagerPending(visitor) : visitor.status === visitorFilter))
      && (!query || [visitor.fullName, visitor.phone ?? '', visitor.apartmentCode, visitor.plateNumber ?? '', visitor.code].some(value => value.toLowerCase().includes(query))));
  }, [visitorFilter, visitorQuery, visitors]);

  const visibleRequests = useMemo(() => {
    const query = requestQuery.trim().toLowerCase();
    return requests.filter(request => (requestFilter === 'ALL'
      || (requestFilter === 'OPEN' && (request.status === 'NEW' || request.status === 'PROCESSING'))
      || request.status === requestFilter)
      && (priorityFilter === 'ALL' || (request.priority ?? 'NORMAL') === priorityFilter)
      && (!overdueOnly || request.overdue)
      && (!query || [request.title, request.category, request.apartmentCode, request.detail ?? '', request.assigneeName ?? ''].some(value => value.toLowerCase().includes(query))))
      .sort(compareRequests);
  }, [requestFilter, requestQuery, priorityFilter, overdueOnly, requests]);

  const visibleBookings = useMemo(() => bookings.filter(booking => bookingFilter === 'ALL' || booking.status === bookingFilter), [bookingFilter, bookings]);

  /** Từ chối cần lý do — nhập ở RejectReasonModal rồi mới gọi hàm này. */
  async function decideVisitor(visitor: Visitor, decision: 'DUYET' | 'TU_CHOI', reason?: string) {
    if (decision === 'TU_CHOI' && !reason) return;
    setSavingId(visitor.id);
    try {
      const updated = await visitorsApi.decide(visitor.id, { decision, reason });
      setVisitors(current => current.map(item => item.id === updated.id ? updated : item));
      toast(`Đã ${decision === 'DUYET' ? 'duyệt' : 'từ chối'} khách ${visitor.fullName}.`);
    } catch (err) {
      // 409: người khác vừa xử lý — tải lại để thấy trạng thái thật.
      if (err instanceof ApiError && err.status === 409) void load();
      toast(errorText(err), 'Lỗi');
    } finally {
      setSavingId('');
    }
  }

  async function updateRequest(request: ManagerRequest, status: ManagerRequestStatus, note?: string) {
    if (request.status === status) return;
    setSavingId(request.id);
    try {
      const updated = await managerApi.updateRequestStatus(request.id, status, note);
      setRequests(current => current.map(item => item.id === updated.id ? updated : item));
      const wasOpen = request.status === 'NEW' || request.status === 'PROCESSING';
      const isOpen = status === 'NEW' || status === 'PROCESSING';
      setOverview(current => ({ ...current, openRequests: Math.max(0, current.openRequests + Number(isOpen) - Number(wasOpen)) }));
      toast('Đã cập nhật trạng thái yêu cầu dịch vụ.');
    } catch (err) {
      toast(errorText(err), 'Lỗi');
    } finally {
      setSavingId('');
    }
  }

  async function assignRequest(request: ManagerRequest, input: RequestAssignmentInput) {
    setSavingId(request.id);
    try {
      const updated = await managerApi.assignRequest(request.id, input);
      setRequests(current => current.map(item => item.id === updated.id ? updated : item));
      toast(input.assigneeId ? `Đã phân công cho ${input.assigneeName ?? 'nhân viên'}.` : 'Đã cập nhật (bỏ phân công).');
      return true;
    } catch (err) {
      toast(errorText(err), 'Lỗi');
      return false;
    } finally {
      setSavingId('');
    }
  }

  async function sendNotification() {
    setSending(true);
    try {
      if (notification.audience === 'PERSONAL' && !notification.apartmentCode?.trim()) {
        throw new Error('Vui lòng nhập mã căn hộ cần nhận thông báo.');
      }
      // Thay `required` của form web.
      if (!notification.title.trim() || !notification.content.trim()) throw new Error('Vui lòng nhập tiêu đề và nội dung thông báo.');
      await managerApi.createNotification({
        ...notification,
        userId: undefined,
        apartmentCode: notification.apartmentCode?.trim() || undefined,
      });
      const wasGeneral = notification.audience === 'GENERAL';
      setNotification(initialNotification);
      setOverview(current => ({ ...current, generalNotifications: current.generalNotifications + (wasGeneral ? 1 : 0) }));
      toast(wasGeneral ? 'Đã phát hành thông báo toàn khu.' : 'Đã gửi thông báo đến căn hộ.');
    } catch (err) {
      toast(errorText(err), 'Lỗi');
    } finally {
      setSending(false);
    }
  }

  async function updateBooking(booking: ManagerBooking, status: ManagerBookingStatus) {
    if (booking.status === status) return;
    // Lịch đã hủy không đổi lại được (bookingOptions) nên hỏi lại trước khi hủy.
    if (status === 'CANCELLED' && !(await confirm({
      title: `Hủy lịch đặt ${booking.facility}?`,
      message: `Căn hộ ${booking.apartmentCode} · ${dateText(booking.date)} ${booking.startTime.slice(0, 5)}–${booking.endTime.slice(0, 5)}. Lịch đã hủy không đổi lại được.`,
      confirmText: 'Hủy lịch', danger: true,
    }))) return;
    setSavingId(booking.id);
    try {
      const updated = await managerApi.updateBookingStatus(booking.id, status);
      setBookings(current => current.map(item => item.id === updated.id ? updated : item));
      toast(`Đã ${status === 'CONFIRMED' ? 'duyệt' : 'hủy'} lịch đặt ${booking.facility}.`);
    } catch (err) {
      toast(errorText(err), 'Lỗi');
    } finally {
      setSavingId('');
    }
  }

  const dash = (value: number) => (loading ? '—' : value);
  // Lỗi tải mà chưa có dữ liệu thì chỉ hiện Alert phía trên, không hiện "trống" gây hiểu nhầm.
  const blocked = !!loadError;
  const dem = (n: number, don: string) => <Text style={[text.muted, { textAlign: 'right' }]}>{n} {don}</Text>;

  return <Screen onRefresh={hasData ? () => void load() : undefined} refreshing={false}>
    {rejecting && (
      <RejectReasonModal
        title="Từ chối khách thăm?"
        message={<Text style={{ color: colors.textSecondary }}>Khách <Text style={{ fontWeight: '700' }}>{rejecting.fullName}</Text> (căn {rejecting.apartmentCode}).</Text>}
        onClose={() => setRejecting(null)}
        onConfirm={reason => void decideVisitor(rejecting, 'TU_CHOI', reason)}
      />
    )}
    {pendingAction && (
      <RequestActionModal
        request={pendingAction.request}
        action={pendingAction.action}
        onClose={() => setPendingAction(null)}
        onConfirm={note => void updateRequest(pendingAction.request, pendingAction.action.status, note)}
      />
    )}
    {assigning && (
      <RequestAssignModal
        request={assigning}
        onClose={() => setAssigning(null)}
        onSubmit={input => assignRequest(assigning, input)}
      />
    )}

    <Text style={text.muted}>{SECTION_SUB[section]}</Text>

    {hasData && loadError ? (
      <Alert tone="danger" title="Không tải được dữ liệu điều hành"
        action={<Button variant="secondary" icon="refresh" title="Thử lại" onPress={() => void load()} />}>{loadError}</Alert>
    ) : null}

    {section === 'tong-quan' && <>
      <View style={s.grid}>
        <StatCard label="Cư dân" value={dash(overview.residentCount)} icon="people-outline" />
        <StatCard label="Khách chờ duyệt" value={dash(visitors.filter(isManagerPending).length)} icon="clipboard-outline" tone="warning" />
        <StatCard label="Yêu cầu đang mở" value={dash(overview.openRequests)} icon="construct-outline" tone="warning" />
        {coYeuCau && <StatCard label="Quá hạn xử lý" value={dash(requests.filter(request => request.overdue).length)} icon="alarm-outline" tone="danger" to="/operations/yeu-cau" />}
        <StatCard label="Lịch chờ duyệt" value={dash(bookings.filter(booking => booking.status === 'PENDING').length)} icon="calendar-outline" tone="warning" />
        <StatCard label="Tiện ích hoạt động" value={dash(overview.activeFacilities)} icon="clipboard-outline" tone="success" />
        <StatCard label="Thông báo toàn khu" value={dash(overview.generalNotifications)} icon="notifications-outline" />
      </View>

      <Panel title="Tổng quan thu phí" icon="wallet-outline"
        actions={<Text style={text.muted}>{loading ? 'Đang tải…' : `${revenue.totalInvoices} hóa đơn`}</Text>}>
        <Text style={text.muted}>Số liệu lấy trực tiếp từ hóa đơn và giao dịch đã thu thành công.</Text>
        {loading ? <LoadingState /> : <>
          <View style={s.grid}>
            <Metric label="Tổng phải thu" value={moneyText(revenue.billedAmount)} />
            <Metric label="Đã thu" value={moneyText(revenue.collectedAmount)} tone="success" />
            <Metric label="Còn phải thu" value={moneyText(revenue.outstandingAmount)} tone="warning" />
            <Metric label="Tỷ lệ thu" value={`${revenue.billedAmount ? Math.round((revenue.collectedAmount / revenue.billedAmount) * 100) : 0}%`} tone="primary" />
          </View>
          <View style={s.wrap}>
            <Badge tone="success">Đã thanh toán: {revenue.paidInvoices}</Badge>
            <Badge tone="warning">Chưa thanh toán: {revenue.unpaidInvoices}</Badge>
            <Badge tone="primary">Đang xử lý: {revenue.processingInvoices}</Badge>
            <Badge tone="danger">Quá hạn: {revenue.overdueInvoices}</Badge>
            <Badge tone="neutral">Đã hủy: {revenue.cancelledInvoices}</Badge>
          </View>
        </>}
      </Panel>
    </>}

    {section === 'khach' && <>
      <Text style={text.muted}>Chỉ xử lý khách thăm đã đăng ký. Giao hàng/shipper do bảo vệ tiếp nhận tại chốt.</Text>
      <Field label="Tìm khách thăm" value={visitorQuery} onChangeText={setVisitorQuery} placeholder="Tìm tên, căn hộ, điện thoại hoặc mã" autoCapitalize="none" />
      <ChonMot label="Lọc khách thăm" value={visitorFilter} options={VISITOR_FILTERS} onChange={setVisitorFilter} />
      {dem(visibleVisitors.length, 'bản ghi')}
      {loading ? <Panel><LoadingState /></Panel> : blocked ? null : visibleVisitors.length ? visibleVisitors.map(visitor => {
        const status = visitorStatus(visitor);
        return <Panel key={visitor.id}>
          <View style={s.head}>
            <View style={{ flex: 1, gap: 2 }}>
              <Text style={text.strong}>{visitor.fullName}</Text>
              <Text style={text.muted}>{[visitor.phone, visitor.plateNumber].filter(Boolean).join(' · ')}{visitor.quaDem && visitor.cccdKhach ? ` · CCCD ${visitor.cccdKhach}` : ''}</Text>
            </View>
            <Badge tone={status.tone}>{status.text}</Badge>
          </View>
          {visitor.quaDem && <Badge tone="primary">Qua đêm · {visitor.soDem} đêm</Badge>}
          <Text style={text.body}>Căn hộ {visitor.apartmentCode}</Text>
          <Text style={text.body}>{timeRangeText(visitor)}</Text>
          <Text style={text.muted}>{visitor.createdBy === 'CU_DAN' ? 'Đăng ký trước' : 'Vãng lai'} · <Text style={s.mono}>{visitor.code}</Text></Text>
          {visitor.status === 'TU_CHOI' && visitor.rejectReason ? <Text style={text.muted}>{visitor.rejectReason}</Text> : null}
          {isManagerPending(visitor) && <View style={s.row}>
            <Button icon="checkmark-circle-outline" title="Duyệt" disabled={savingId === visitor.id} onPress={() => void decideVisitor(visitor, 'DUYET')} style={{ flex: 1 }} />
            <Button variant="secondary" icon="close-circle-outline" title="Từ chối" disabled={savingId === visitor.id} onPress={() => setRejecting(visitor)} style={{ flex: 1 }} />
          </View>}
        </Panel>;
      }) : <Panel><EmptyState icon="people-outline" title={visitors.length ? 'Không có khách thăm phù hợp với bộ lọc' : 'Chưa có đăng ký khách thăm'}
        description={visitors.length ? 'Đổi bộ lọc trạng thái hoặc từ khóa để xem thêm.' : 'Khách do cư dân đăng ký trước sẽ hiện ở đây để ban quản lý duyệt.'} /></Panel>}
    </>}

    {section === 'dat-cho' && <>
      <Text style={text.muted}>Mặc định chỉ hiển thị lịch đang chờ để ban quản lý xử lý nhanh.</Text>
      <ChonMot label="Lọc lịch đặt tiện ích" value={bookingFilter} options={BOOKING_FILTERS} onChange={setBookingFilter} />
      {dem(visibleBookings.length, 'lịch')}
      {loading ? <Panel><LoadingState /></Panel> : blocked ? null : visibleBookings.length ? visibleBookings.map(booking => <Panel key={booking.id}>
        <View style={s.head}>
          <View style={{ flex: 1, gap: 2 }}>
            <Text style={text.strong}>{booking.facility}</Text>
            <Text style={text.muted}>{timeText(booking.createdAt)}</Text>
          </View>
          <Badge tone={statusTone(booking.status)}>{bookingStatusText(booking.status)}</Badge>
        </View>
        <Text style={text.body}>Căn hộ {booking.apartmentCode}</Text>
        <Text style={text.body}>{dateText(booking.date)} · {booking.startTime.slice(0, 5)}–{booking.endTime.slice(0, 5)}</Text>
        {booking.status !== 'CANCELLED' && <View style={s.row}>
          {bookingOptions(booking.status).filter(st => st !== booking.status).map(st => (
            <Button key={st} variant={st === 'CANCELLED' ? 'secondary' : 'primary'}
              icon={st === 'CANCELLED' ? 'close-circle-outline' : 'checkmark-circle-outline'}
              title={st === 'CANCELLED' ? 'Hủy lịch' : 'Duyệt'}
              disabled={savingId === booking.id} onPress={() => void updateBooking(booking, st)} style={{ flex: 1 }} />
          ))}
        </View>}
      </Panel>) : <Panel><EmptyState icon="calendar-outline" title={bookings.length ? 'Không có lịch đặt phù hợp với bộ lọc' : 'Chưa có lịch đặt tiện ích'}
        description={bookings.length ? 'Chọn "Tất cả trạng thái" để xem lịch đã xử lý.' : 'Lịch cư dân đặt tiện ích sẽ hiện ở đây.'} /></Panel>}
    </>}

    {section === 'lich-bao-tri' && <LichBaoTriQuanLy />}

    {section === 'yeu-cau' && <>
      <Text style={text.muted}>Luồng xử lý: <Text style={{ fontWeight: '700' }}>Mới</Text> → <Text style={{ fontWeight: '700' }}>Đang xử lý</Text> → <Text style={{ fontWeight: '700' }}>Hoàn tất</Text>. Nếu không thể xử lý, hãy hủy yêu cầu.</Text>
      <Field label="Tìm yêu cầu dịch vụ" value={requestQuery} onChangeText={setRequestQuery} placeholder="Tìm yêu cầu, căn hộ..." autoCapitalize="none" />
      <ChonMot label="Lọc yêu cầu dịch vụ" value={requestFilter} options={REQUEST_FILTERS} onChange={setRequestFilter} />
      <ChonMot label="Lọc theo mức ưu tiên" value={priorityFilter} options={PRIORITY_FILTERS} onChange={setPriorityFilter} />
      <View style={s.head}>
        <Switch value={overdueOnly} onValueChange={setOverdueOnly} />
        <Text style={[text.body, { flex: 1 }]}>Chỉ quá hạn</Text>
        {dem(visibleRequests.length, 'yêu cầu')}
      </View>
      {loading ? <Panel><LoadingState /></Panel> : blocked ? null : visibleRequests.length ? visibleRequests.map(request => {
        const actions = requestActions(request.status);
        const priority = request.priority ?? 'NORMAL';
        const open = request.status === 'NEW' || request.status === 'PROCESSING';
        return <Panel key={request.id} style={request.overdue ? { borderColor: colors.danger } : undefined}>
          <View style={s.wrap}>
            <Badge tone="primary">{nhanLoai(request.category)}</Badge>
            <Badge tone={PRIORITY_TONE[priority]}>{PRIORITY_LABEL[priority]}</Badge>
            {request.overdue && <Badge tone="danger">Quá hạn</Badge>}
            <Badge tone={statusTone(request.status)}>{requestStatusText(request.status)}</Badge>
          </View>
          <Text style={text.muted}>Căn hộ {request.apartmentCode}</Text>
          <Text style={text.h2}>{request.title}</Text>
          <Text style={text.body}>{request.detail || 'Cư dân chưa cung cấp mô tả chi tiết.'}</Text>
          <Text style={text.muted}>Gửi lúc {timeText(request.createdAt)} · Cập nhật {timeText(request.updatedAt)}</Text>
          <DinhKemPhanAnh items={request.attachments} />
          <DongThoiGianPhanAnh history={request.history} />
          {request.rating != null && <View style={s.wrap}>
            <Text style={text.body}>Cư dân đánh giá:</Text><SaoDanhGia value={request.rating} />
            {request.ratingComment ? <Text style={{ color: colors.textSecondary }}>— {request.ratingComment}</Text> : null}
          </View>}
          <View style={s.box}>
            <View style={s.kv}><Text style={text.muted}>Phụ trách</Text><Text style={request.assigneeName ? text.strong : text.muted}>{request.assigneeName ?? 'Chưa phân công'}</Text></View>
            <View style={s.kv}><Text style={text.muted}>Hạn xử lý</Text>{request.dueAt
              ? <Text style={[text.body, request.overdue && { color: colors.danger, fontWeight: '700' }]}>{timeText(request.dueAt)}</Text>
              : <Text style={text.muted}>Chưa đặt</Text>}</View>
            {open && <Button variant="secondary" icon="person-add-outline" title="Phân công" disabled={savingId === request.id} onPress={() => setAssigning(request)} />}
          </View>
          {actions.length > 0
            ? <View style={s.row}>{actions.map(action => <Button key={action.status} variant={action.variant} title={action.label}
                disabled={savingId === request.id} onPress={() => setPendingAction({ request, action })} style={{ flex: 1 }} />)}</View>
            : <Text style={text.muted}>Yêu cầu đã kết thúc</Text>}
        </Panel>;
      }) : <Panel><EmptyState icon="construct-outline" title={requests.length ? 'Không có yêu cầu phù hợp với bộ lọc' : 'Chưa có yêu cầu dịch vụ'}
        description={requests.length ? 'Đổi bộ lọc hoặc từ khóa để xem thêm.' : 'Yêu cầu cư dân gửi từ app sẽ hiện ở đây.'} /></Panel>}
    </>}

    {section === 'thong-bao' && <Panel title="Phát hành thông báo" icon="notifications-outline">
      <Text style={text.muted}>Gửi toàn khu hoặc gửi theo mã căn hộ, không cần nhớ User ID.</Text>
      <Text style={s.label}>Phạm vi</Text>
      <Segmented value={notification.audience}
        options={[{ value: 'GENERAL', label: 'Toàn khu' }, { value: 'PERSONAL', label: 'Theo căn hộ' }]}
        onChange={audience => setNotification({ ...notification, audience, apartmentCode: undefined })} />
      {notification.audience === 'PERSONAL' && (
        <Field label="Mã căn hộ *" hint="Tất cả cư dân đang liên kết với căn hộ này sẽ nhận được thông báo."
          value={notification.apartmentCode ?? ''} onChangeText={apartmentCode => setNotification({ ...notification, apartmentCode })} placeholder="Ví dụ: A-101" autoCapitalize="characters" />
      )}
      <Field label="Tiêu đề *" value={notification.title} onChangeText={title => setNotification({ ...notification, title })} placeholder="Ví dụ: Lịch bảo trì thang máy" />
      <Field label="Nội dung *" multiline value={notification.content} onChangeText={content => setNotification({ ...notification, content })} placeholder="Nội dung cư dân sẽ nhận được" />
      <Button icon="send-outline" title={sending ? 'Đang phát hành…' : 'Gửi thông báo'} loading={sending} onPress={() => void sendNotification()} />
    </Panel>}
  </Screen>;
}

const s = StyleSheet.create({
  grid: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  stat: { flexBasis: '47%', flexGrow: 1, backgroundColor: colors.surface, borderRadius: radius.lg, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 4 },
  statIcon: { width: 32, height: 32, borderRadius: 16, alignItems: 'center', justifyContent: 'center' },
  statValue: { fontSize: 22, fontWeight: '700', color: colors.text },
  metric: { flexBasis: '47%', flexGrow: 1, borderLeftWidth: 3, borderLeftColor: colors.border, paddingLeft: space.sm, paddingVertical: 4, gap: 2 },
  metricValue: { fontSize: 16, fontWeight: '700', color: colors.text },
  wrap: { flexDirection: 'row', flexWrap: 'wrap', gap: space.xs, alignItems: 'center' },
  head: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  row: { flexDirection: 'row', gap: space.sm },
  box: { backgroundColor: colors.bg, borderRadius: radius.md, padding: space.md, gap: space.sm },
  kv: { flexDirection: 'row', justifyContent: 'space-between', gap: space.md },
  mono: { fontFamily: Platform.OS === 'ios' ? 'Menlo' : 'monospace' },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
});
