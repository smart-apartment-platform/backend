import { useEffect, useState } from 'react';
import { Text } from 'react-native';
import { ApiError } from '../../api/client';
import { PRIORITY_LABEL, type ManagerRequest, type RequestAssignmentInput, type RequestPriority } from '../../api/manager';
import { staffApi, staffName, type StaffMember } from '../../api/staff';
import { Alert, Button, ChonMot, Field, HopThoai, LoadingState, colors } from '../../ui';
import { isoToLocal, parseLocalInput } from './vanHanh';

const ROLE_LABEL: Record<string, string> = { MANAGER: 'Ban quản lý', SECURITY: 'Bảo vệ', ADMIN: 'Quản trị' };
const PRIORITIES: RequestPriority[] = ['URGENT', 'HIGH', 'NORMAL', 'LOW'];

function roleText(roles: string[]) {
  return roles.map(r => ROLE_LABEL[r] ?? r).join(', ');
}

/** Phân công người phụ trách, mức ưu tiên và hạn xử lý cho một yêu cầu dịch vụ. */
export function RequestAssignModal({ request, onClose, onSubmit }: {
  request: ManagerRequest;
  onClose: () => void;
  /** Trả về true khi lưu thành công để đóng hộp thoại. */
  onSubmit: (input: RequestAssignmentInput) => Promise<boolean>;
}) {
  const [staff, setStaff] = useState<StaffMember[] | null>(null);
  const [staffError, setStaffError] = useState('');
  const [assigneeId, setAssigneeId] = useState(request.assigneeId ?? '');
  const [priority, setPriority] = useState<RequestPriority>(request.priority ?? 'NORMAL');
  const [dueLocal, setDueLocal] = useState(isoToLocal(request.dueAt));
  const [dueError, setDueError] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let active = true;
    staffApi.list()
      .then(list => { if (active) setStaff(list); })
      .catch(err => { if (active) { setStaff([]); setStaffError(err instanceof ApiError ? err.detail : 'Không tải được danh sách nhân viên.'); } });
    return () => { active = false; };
  }, []);

  // Người đang phụ trách có thể không còn trong danh sách (bị khóa, đổi vai trò) — vẫn giữ để không mất lựa chọn.
  const missingCurrent = !!request.assigneeId && !!staff && !staff.some(m => m.id === request.assigneeId);

  const submit = async () => {
    const due = dueLocal.trim() ? parseLocalInput(dueLocal) : null;
    if (dueLocal.trim() && !due) { setDueError('Nhập theo dạng YYYY-MM-DD HH:mm.'); return; }
    setDueError('');
    const member = staff?.find(m => m.id === assigneeId);
    const assigneeName = !assigneeId ? null : member ? staffName(member) : request.assigneeName;
    setSaving(true);
    const ok = await onSubmit({
      assigneeId: assigneeId || null,
      assigneeName,
      priority,
      dueAt: due ? due.toISOString() : null,
    });
    setSaving(false);
    if (ok) onClose();
  };

  const nguoi = [
    { value: '', label: 'Chưa phân công' },
    ...(missingCurrent ? [{ value: request.assigneeId!, label: `${request.assigneeName ?? 'Nhân viên hiện tại'} (không còn trong danh sách)` }] : []),
    ...(staff ?? []).map(m => ({ value: m.id, label: `${staffName(m)} · ${roleText(m.roles)}` })),
  ];

  return (
    <HopThoai title="Phân công xử lý" onClose={onClose} footer={<>
      <Button variant="secondary" title="Hủy" onPress={onClose} style={{ flex: 1 }} />
      <Button title={saving ? 'Đang lưu…' : 'Lưu phân công'} loading={saving} disabled={staff === null} onPress={() => void submit()} style={{ flex: 1 }} />
    </>}>
      <Text style={{ color: colors.textSecondary }}>Yêu cầu <Text style={{ fontWeight: '700' }}>"{request.title}"</Text> của căn hộ {request.apartmentCode}.</Text>
      {staffError ? <Alert tone="warning">{staffError}</Alert> : null}
      {staff === null
        ? <LoadingState label="Đang tải danh sách nhân viên…" />
        : <ChonMot label="Người phụ trách (chọn “Chưa phân công” để bỏ phân công)" value={assigneeId} options={nguoi} onChange={setAssigneeId} />}
      <ChonMot label="Mức ưu tiên" value={priority} options={PRIORITIES.map(p => ({ value: p, label: PRIORITY_LABEL[p] }))} onChange={setPriority} />
      <Field label="Hạn xử lý" value={dueLocal} onChangeText={setDueLocal} placeholder="YYYY-MM-DD HH:mm"
        hint="Để trống nếu không đặt hạn." error={dueError} autoCapitalize="none" />
    </HopThoai>
  );
}
