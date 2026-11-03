import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { accessApi, type CreateIncidentInput, type SecurityIncident } from '../../../api/access';
import { useQuyen } from '../../../auth/useQuyen';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen, colors, space, text } from '../../../ui';
import { errorText, notify, statusText, statusTone, timeText, useBaoVe } from '../../../features/bao-ve/shared';

const initialIncident: CreateIncidentInput = { title: '', incidentType: 'UNUSUAL_ACCESS', severity: 'MEDIUM', location: '', description: '' };
const TRANG_THAI: { value: SecurityIncident['status']; label: string }[] = [
  { value: 'OPEN', label: 'Mới' }, { value: 'INVESTIGATING', label: 'Đang xử lý' }, { value: 'RESOLVED', label: 'Đã xử lý' }, { value: 'DISMISSED', label: 'Bỏ qua' },
];

export default function SuCoTab() {
  const { refreshKey, lamMoi, ngoaiCa, banner } = useBaoVe('su-co');
  // Không có quyền INCIDENT_HANDLE (ban quản lý chưa được cấp) thì chỉ xem: bỏ biểu mẫu ghi
  // nhận, xem toàn bộ danh sách thay vì 5 dòng gần nhất. Có quyền thì làm như bảo vệ.
  const chiTheoDoi = !useQuyen().co('INCIDENT_HANDLE');
  const [incidents, setIncidents] = useState<SecurityIncident[]>([]);
  const [incidentForm, setIncidentForm] = useState(initialIncident);
  const [incidentSaving, setIncidentSaving] = useState(false);
  const [loaded, setLoaded] = useState(false);
  const [loi, setLoi] = useState('');

  const load = useCallback(async () => {
    try { setIncidents(await accessApi.incidents()); setLoi(''); }
    catch (err) { setLoi(errorText(err)); }
    finally { setLoaded(true); }
  }, []);

  useEffect(() => { void load(); }, [load, refreshKey]);

  async function createIncident() {
    const f = incidentForm;
    if (!f.title.trim() || !f.location.trim() || !f.description.trim()) { notify('Điền đủ tiêu đề, vị trí và mô tả.', 'error'); return; }
    setIncidentSaving(true);
    try {
      const created = await accessApi.createIncident(incidentForm);
      setIncidents(current => [created, ...current]); setIncidentForm(initialIncident); notify('Đã ghi nhận sự cố và đưa vào danh sách xử lý.');
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setIncidentSaving(false); }
  }

  async function changeIncidentStatus(incident: SecurityIncident, status: SecurityIncident['status']) {
    if (incident.status === status) return;
    try {
      const updated = await accessApi.updateIncident(incident.id, status);
      setIncidents(current => current.map(item => item.id === updated.id ? updated : item));
      notify('Đã cập nhật trạng thái sự cố.');
    } catch (err) { notify(errorText(err), 'error'); }
  }

  const sua = (p: Partial<CreateIncidentInput>) => setIncidentForm({ ...incidentForm, ...p });

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    {!chiTheoDoi && <Panel title="Ghi nhận sự cố" icon="warning-outline">
      <Field label="Tiêu đề *" value={incidentForm.title} onChangeText={title => sua({ title })} placeholder="Ví dụ: Cửa từ báo động" />
      <ChonMot label="Loại sự cố" value={incidentForm.incidentType} onChange={incidentType => sua({ incidentType })} options={[
        { value: 'UNUSUAL_ACCESS', label: 'Truy cập bất thường' }, { value: 'EQUIPMENT', label: 'Thiết bị' }, { value: 'FIRE', label: 'Cháy / khói' }, { value: 'OTHER', label: 'Khác' },
      ]} />
      <ChonMot label="Mức độ" value={incidentForm.severity} onChange={severity => sua({ severity })} options={[
        { value: 'LOW', label: 'Thấp' }, { value: 'MEDIUM', label: 'Trung bình' }, { value: 'HIGH', label: 'Cao' }, { value: 'CRITICAL', label: 'Nghiêm trọng' },
      ]} />
      <Field label="Vị trí *" value={incidentForm.location} onChangeText={location => sua({ location })} placeholder="Ví dụ: Sảnh tòa A" />
      <Field label="Mô tả *" multiline value={incidentForm.description} onChangeText={description => sua({ description })} placeholder="Mô tả diễn biến và xử lý ban đầu" />
      <Button title={incidentSaving ? 'Đang lưu…' : 'Tạo phiếu sự cố'} icon="warning" disabled={incidentSaving || ngoaiCa} onPress={() => void createIncident()} />
    </Panel>}

    <Panel title={chiTheoDoi ? 'Sự cố an ninh' : 'Sự cố gần đây'} icon="list-outline">
      {loi ? <Alert tone="danger" title="Không tải được danh sách sự cố" action={<Button title="Thử lại" variant="secondary" onPress={() => void load()} />}>{loi}</Alert> : null}
      {!loaded ? <LoadingState />
        : incidents.length ? (chiTheoDoi ? incidents : incidents.slice(0, 5)).map(incident => <View key={incident.id} style={s.dong}>
          <Text style={[text.body, { fontWeight: incident.status === 'OPEN' ? '700' : '500' }]}>{incident.title}</Text>
          <Text style={text.muted}>{incident.location} · {timeText(incident.createdAt)}</Text>
          {chiTheoDoi && incident.description ? <Text style={text.body}>{incident.description}</Text> : null}
          {chiTheoDoi
            ? <Badge tone={statusTone(incident.status)}>{statusText(incident.status)}</Badge>
            : <View style={{ opacity: ngoaiCa ? 0.5 : 1 }} pointerEvents={ngoaiCa ? 'none' : 'auto'}>
              <ChonMot label={`Trạng thái: ${statusText(incident.status)}`} value={incident.status} onChange={st => void changeIncidentStatus(incident, st)} options={TRANG_THAI} />
            </View>}
        </View>)
        : !loi ? <EmptyState icon="shield-checkmark-outline" title="Chưa có sự cố được ghi nhận" description={chiTheoDoi ? 'Sự cố do bảo vệ ghi nhận tại chốt sẽ hiện ở đây.' : 'Dùng biểu mẫu phía trên khi phát hiện bất thường tại chốt.'} /> : null}
    </Panel>
  </Screen>;
}

const s = StyleSheet.create({
  dong: { borderTopWidth: 1, borderTopColor: colors.border, paddingTop: space.sm, gap: space.xs },
});
