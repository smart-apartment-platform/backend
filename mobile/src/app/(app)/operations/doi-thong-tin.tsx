import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import {
  CHANGE_STATUS_LABELS, changeRequestsApi,
  type ChangeRequest, type ChangeRequestStatus,
} from '../../../api/changeRequests';
import { Alert, Badge, Button, ChonMot, EmptyState, LoadingState, Panel, Screen, colors, confirm, radius, space, text, toast, type Tone } from '../../../ui';
import { ChangeCompareTable } from '../../../features/van-hanh/ChangeCompareTable';
import { RejectReasonModal } from '../../../features/van-hanh/RejectReasonModal';
import { doiLoi } from '../../../features/van-hanh/vanHanh';

const STATUS_TONE: Record<ChangeRequestStatus, Tone> = { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' };
type Loc = ChangeRequestStatus | 'ALL';
const LOC: { value: Loc; label: string }[] = [
  { value: 'PENDING', label: 'Chờ duyệt' }, { value: 'APPROVED', label: 'Đã duyệt' }, { value: 'REJECTED', label: 'Từ chối' }, { value: 'ALL', label: 'Tất cả trạng thái' },
];

function thoiDiem(iso: string | null) {
  return iso ? new Date(iso).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }) : '—';
}

/** Ban quản lý duyệt đề nghị đổi thông tin hồ sơ của cư dân. */
export default function ChangeRequestReviewPage() {
  const [loc, setLoc] = useState<Loc>('PENDING');
  const status = loc === 'ALL' ? '' : loc;
  const [items, setItems] = useState<ChangeRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [busyId, setBusyId] = useState('');
  const [rejecting, setRejecting] = useState<ChangeRequest | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try { setItems(await changeRequestsApi.list(status || undefined)); }
    catch (err) { setError(doiLoi(err)); }
    finally { setLoading(false); }
  }, [status]);

  useEffect(() => { void load(); }, [load]);

  /** Thay bản ghi đã xử lý; đang lọc "Chờ duyệt" thì bỏ khỏi danh sách. */
  const applied = (updated: ChangeRequest) => {
    setItems(prev => status && updated.status !== status
      ? prev.filter(x => x.id !== updated.id)
      : prev.map(x => x.id === updated.id ? updated : x));
  };

  const approve = async (req: ChangeRequest) => {
    const ok = await confirm({
      title: `Duyệt đề nghị của ${req.residentName}?`,
      message: 'Thông tin mới sẽ được ghi vào hồ sơ cư dân và cư dân nhận được thông báo.',
      confirmText: 'Duyệt',
    });
    if (!ok) return;
    setBusyId(req.id);
    try {
      applied(await changeRequestsApi.approve(req.id));
      toast('Đã duyệt và cập nhật hồ sơ cư dân.');
    } catch (err) { toast(doiLoi(err), 'Lỗi'); }
    finally { setBusyId(''); }
  };

  const reject = async (req: ChangeRequest, note: string) => {
    setBusyId(req.id);
    try {
      applied(await changeRequestsApi.reject(req.id, note));
      toast('Đã từ chối đề nghị.');
    } catch (err) { toast(doiLoi(err), 'Lỗi'); }
    finally { setBusyId(''); }
  };

  const danhSach = () => {
    if (loading && !items.length) return <Panel><LoadingState /></Panel>;
    if (error && !items.length) return null;
    if (!items.length) {
      return (
        <Panel>
          <EmptyState icon="person-outline"
            title={status === 'PENDING' ? 'Không còn đề nghị nào chờ duyệt' : 'Không có đề nghị nào'}
            description={status ? 'Chọn "Tất cả trạng thái" để xem các đề nghị đã xử lý.' : 'Cư dân gửi đề nghị từ trang Hồ sơ của tôi.'} />
        </Panel>
      );
    }
    return items.map(req => {
      const busy = busyId === req.id;
      return (
        <Panel key={req.id}
          title={<View style={{ flex: 1 }}><Text style={text.h2}>{req.residentName}</Text>{req.apartmentCode ? <Text style={text.muted}>Căn {req.apartmentCode}</Text> : null}</View>}
          actions={<Badge tone={STATUS_TONE[req.status]}>{CHANGE_STATUS_LABELS[req.status]}</Badge>}>
          <Text style={text.muted}>Gửi lúc {thoiDiem(req.createdAt)}{req.reviewedAt ? ` · Xử lý lúc ${thoiDiem(req.reviewedAt)}` : ''}</Text>
          <ChangeCompareTable req={req} />
          {req.reason ? <View style={s.note}><Text style={s.noteLabel}>Lý do của cư dân</Text><Text style={text.body}>{req.reason}</Text></View> : null}
          {req.reviewNote ? <View style={s.note}><Text style={s.noteLabel}>Ghi chú xử lý</Text><Text style={text.body}>{req.reviewNote}</Text></View> : null}
          {req.status === 'PENDING' && (
            <View style={s.actions}>
              <Button variant="secondary" icon="close-circle-outline" title="Từ chối" disabled={busy} onPress={() => setRejecting(req)} style={{ flex: 1 }} />
              <Button icon="checkmark-circle-outline" title="Duyệt" loading={busy} onPress={() => void approve(req)} style={{ flex: 1 }} />
            </View>
          )}
        </Panel>
      );
    });
  };

  return (
    <Screen onRefresh={() => void load()} refreshing={loading && items.length > 0}>
      {rejecting && (
        <RejectReasonModal
          title="Từ chối đề nghị đổi thông tin?"
          message={<Text style={{ color: colors.textSecondary }}>Đề nghị của <Text style={{ fontWeight: '700' }}>{rejecting.residentName}</Text>{rejecting.apartmentCode ? ` (căn ${rejecting.apartmentCode})` : ''}.</Text>}
          hint="Cư dân sẽ nhận được thông báo kèm lý do này."
          onClose={() => setRejecting(null)}
          onConfirm={note => void reject(rejecting, note)}
        />
      )}

      <Text style={text.muted}>Cư dân đề nghị cập nhật hồ sơ; ban quản lý đối chiếu rồi duyệt hoặc từ chối.</Text>

      {error ? (
        <Alert tone="danger" title="Không tải được danh sách đề nghị"
          action={<Button variant="secondary" title="Thử lại" onPress={() => void load()} />}>
          {error}
        </Alert>
      ) : null}
      <ChonMot label="Lọc theo trạng thái" value={loc} options={LOC} onChange={setLoc} />
      <Text style={[text.muted, { textAlign: 'right' }]}>{items.length} đề nghị</Text>
      {danhSach()}
    </Screen>
  );
}

const s = StyleSheet.create({
  note: { backgroundColor: colors.bg, borderRadius: radius.md, padding: space.md, gap: 2 },
  noteLabel: { fontSize: 12, fontWeight: '600', color: colors.textMuted },
  actions: { flexDirection: 'row', gap: space.sm },
});
