import { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { ApiError } from '../../api/client';
import type { ResidentProfile } from '../../api/residents';
import {
  CHANGE_FIELD_LABELS, CHANGE_STATUS_LABELS, changeFieldLabel, changeRequestsApi, formatChangeValue,
  type ChangeField, type ChangeRequest, type ChangeRequestStatus,
} from '../../api/changeRequests';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Segmented, colors, confirm, radius, space, text, toast, type Tone,
} from '../../ui';

const FIELDS = Object.keys(CHANGE_FIELD_LABELS) as ChangeField[];
const STATUS_TONE: Record<ChangeRequestStatus, Tone> = { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger' };

type Row = { field: ChangeField; value: string };

/** Lấy câu giải thích của backend (RFC 7807) thay vì "có lỗi xảy ra" (residentErrors web). */
function doiLoi(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Không kết nối được máy chủ.';
  const theoTruong = (err as ApiError & { errors?: Record<string, string> }).errors;
  if (theoTruong) return Object.entries(theoTruong).map(([k, v]) => `${k}: ${v}`).join(' · ');
  return err.detail;
}

function ValueInput({ field, value, onChange }: { field: ChangeField; value: string; onChange: (v: string) => void }) {
  const label = 'Giá trị mới *';
  switch (field) {
    case 'gender':
      return (
        <View style={{ gap: 6 }}>
          <Text style={s.label}>{label}</Text>
          <Segmented value={value} onChange={onChange} options={[{ value: 'MALE', label: 'Nam' }, { value: 'FEMALE', label: 'Nữ' }]} />
        </View>
      );
    case 'dateOfBirth':
      return <Field label={label} placeholder="YYYY-MM-DD" maxLength={10} keyboardType="numbers-and-punctuation" value={value} onChangeText={onChange} />;
    case 'phone':
      return <Field label={label} placeholder="09xxxxxxxx" keyboardType="phone-pad" maxLength={10} value={value} onChangeText={onChange} />;
    case 'email':
      return <Field label={label} placeholder="ten@vidu.vn" keyboardType="email-address" autoCapitalize="none" value={value} onChangeText={onChange} />;
    default:
      return <Field label={label} maxLength={field === 'fullName' ? 120 : 255} value={value} onChangeText={onChange} />;
  }
}

/** Bảng so sánh giá trị hiện tại và giá trị đề nghị (ChangeCompareTable web) — dạng thẻ dọc. */
function ChangeCompare({ req }: { req: ChangeRequest }) {
  return (
    <View style={{ gap: space.xs }}>
      {Object.entries(req.changes).map(([k, v]) => (
        <View key={k} style={s.cmp}>
          <Text style={s.cmpField}>{changeFieldLabel(k)}</Text>
          <Text style={text.body}>
            <Text style={{ color: colors.textMuted, textDecorationLine: 'line-through' }}>{formatChangeValue(k, req.oldValues[k])}</Text>
            <Text style={{ color: colors.textMuted }}>  →  </Text>
            <Text style={{ color: colors.success, fontWeight: '600' }}>{formatChangeValue(k, v)}</Text>
          </Text>
        </View>
      ))}
    </View>
  );
}

/** Khối "Đề nghị cập nhật thông tin" trong phần Thông tin chung của cư dân. */
export function ProfileChangeRequest({ profile }: { profile: ResidentProfile | null }) {
  const [items, setItems] = useState<ChangeRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [rows, setRows] = useState<Row[]>([{ field: 'phone', value: '' }]);
  const [reason, setReason] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState('');
  const [cancellingId, setCancellingId] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try { setItems(await changeRequestsApi.mine()); }
    catch (err) { setLoadError(doiLoi(err)); }
    finally { setLoading(false); }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const hasPending = items.some(i => i.status === 'PENDING');
  const current = (f: ChangeField): string | null => (profile ? (profile[f] as string | null) : null);
  const unused = FIELDS.filter(f => !rows.some(r => r.field === f));

  const setRow = (i: number, patch: Partial<Row>) =>
    setRows(rs => rs.map((r, idx) => idx === i ? { ...r, ...patch, ...(patch.field && { value: '' }) } : r));

  const submit = async () => {
    if (rows.some(r => !r.value.trim())) { setError('Vui lòng nhập giá trị mới cho mọi trường đã chọn.'); return; }
    const changes: Partial<Record<ChangeField, string>> = {};
    rows.forEach(r => { const v = r.value.trim(); if (v && v !== (current(r.field) ?? '')) changes[r.field] = v; });
    if (!Object.keys(changes).length) { setError('Giá trị mới đang giống thông tin hiện tại — không có gì để đề nghị.'); return; }
    if (!reason.trim()) { setError('Vui lòng nêu lý do để ban quản lý đối chiếu.'); return; }
    setSending(true);
    setError('');
    try {
      const created = await changeRequestsApi.create(changes, reason.trim());
      setItems(prev => [created, ...prev]);
      setRows([{ field: 'phone', value: '' }]);
      setReason('');
      toast('Đã gửi đề nghị. Ban quản lý sẽ xem xét và thông báo cho bạn.');
    } catch (err) {
      setError(err instanceof ApiError && err.status === 409
        ? 'Bạn đang có một đề nghị chờ duyệt. Hãy chờ ban quản lý xử lý hoặc hủy đề nghị đó trước khi gửi đề nghị mới.'
        : doiLoi(err));
    } finally { setSending(false); }
  };

  const cancel = async (req: ChangeRequest) => {
    if (!(await confirm({ title: 'Hủy đề nghị này?', message: 'Ban quản lý sẽ không xem xét đề nghị đã hủy.', confirmText: 'Hủy đề nghị', danger: true }))) return;
    setCancellingId(req.id);
    try {
      await changeRequestsApi.cancel(req.id);
      setItems(prev => prev.filter(x => x.id !== req.id));
      toast('Đã hủy đề nghị.');
    } catch (err) { toast(doiLoi(err), 'Lỗi'); }
    finally { setCancellingId(''); }
  };

  const danhSach = () => {
    if (loading && !items.length) return <LoadingState label="Đang tải đề nghị…" />;
    if (loadError) {
      return <Alert tone="danger" title="Không tải được đề nghị của bạn"
        action={<Button variant="secondary" title="Thử lại" onPress={() => void load()} />}>{loadError}</Alert>;
    }
    if (!items.length) return <EmptyState icon="document-text-outline" title="Chưa có đề nghị nào" description="Các đề nghị bạn gửi sẽ hiện ở đây kèm trạng thái xử lý." />;
    return items.map(req => (
      <View key={req.id} style={s.item}>
        <View style={s.row}>
          <Badge tone={STATUS_TONE[req.status]}>{CHANGE_STATUS_LABELS[req.status]}</Badge>
          <Text style={[text.muted, { flex: 1, fontSize: 12 }]}>Gửi {new Date(req.createdAt).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' })}</Text>
          {req.status === 'PENDING' && (
            <Button variant="ghost" icon="trash-outline" title="Hủy" disabled={cancellingId === req.id} onPress={() => void cancel(req)} />
          )}
        </View>
        <ChangeCompare req={req} />
        {req.reviewNote ? (
          <Text style={text.body}>
            <Text style={{ fontWeight: '600' }}>{req.status === 'REJECTED' ? 'Lý do từ chối' : 'Ghi chú của ban quản lý'}: </Text>{req.reviewNote}
          </Text>
        ) : null}
      </View>
    ));
  };

  return (
    <Panel title="Đề nghị cập nhật thông tin" icon="create-outline">
      <Text style={text.muted}>
        Các thông tin như họ tên, ngày sinh, quê quán cần ban quản lý đối chiếu trước khi ghi vào hồ sơ. Mỗi lần chỉ có một đề nghị chờ duyệt.
      </Text>
      {hasPending ? (
        <Alert tone="info">Bạn đang có một đề nghị chờ duyệt. Có thể hủy đề nghị đó nếu muốn gửi lại.</Alert>
      ) : (
        <View style={{ gap: space.md }}>
          {rows.map((r, i) => (
            <View key={r.field} style={s.item}>
              <View style={s.row}>
                <View style={{ flex: 1 }}>
                  <ChonMot label="Trường cần đổi" value={r.field} onChange={f => setRow(i, { field: f })}
                    options={[r.field, ...unused].map(f => ({ value: f, label: CHANGE_FIELD_LABELS[f] }))} />
                </View>
                {rows.length > 1 && (
                  <Pressable accessibilityLabel="Bỏ trường này" hitSlop={8} onPress={() => setRows(rs => rs.filter((_, idx) => idx !== i))}>
                    <Ionicons name="close" size={20} color={colors.textMuted} />
                  </Pressable>
                )}
              </View>
              <Text style={[text.muted, { fontSize: 12 }]}>Hiện tại: {formatChangeValue(r.field, current(r.field))}</Text>
              <ValueInput field={r.field} value={r.value} onChange={v => setRow(i, { value: v })} />
            </View>
          ))}
          {unused.length > 0 && (
            <Button variant="ghost" icon="add" title="Thêm trường" style={{ alignSelf: 'flex-start' }}
              onPress={() => setRows(rs => [...rs, { field: unused[0], value: '' }])} />
          )}
          <Field label="Lý do *" hint="Ví dụ: đổi số điện thoại, sai chính tả khi đăng ký…" multiline maxLength={1000}
            value={reason} onChangeText={setReason} />
          {error ? <Alert tone="danger">{error}</Alert> : null}
          <Button icon="send-outline" title={sending ? 'Đang gửi…' : 'Gửi đề nghị'} loading={sending} onPress={() => void submit()} />
        </View>
      )}
      <Text style={s.eyebrow}>Đề nghị của tôi</Text>
      {danhSach()}
    </Panel>
  );
}

const s = StyleSheet.create({
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  item: { gap: space.sm, padding: space.md, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md },
  cmp: { gap: 2 },
  cmpField: { fontSize: 12, fontWeight: '600', color: colors.textSecondary },
  eyebrow: { fontSize: 12, fontWeight: '700', color: colors.textMuted, textTransform: 'uppercase', letterSpacing: 0.5 },
});
