import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { accessApi, type AccessEvent } from '../../../api/access';
import { luuFile } from '../../../api/luuFile';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen, colors, space, text } from '../../../ui';
import { decisionText, errorText, notify, subjectTypeText, timeText, useBaoVe } from '../../../features/bao-ve/shared';

export default function LichSuTab() {
  const { refreshKey, lamMoi, banner } = useBaoVe('lich-su');
  const [events, setEvents] = useState<AccessEvent[]>([]);
  const [query, setQuery] = useState('');
  const [eventTypeFilter, setEventTypeFilter] = useState('');
  const [eventDirectionFilter, setEventDirectionFilter] = useState('');
  const [eventDecisionFilter, setEventDecisionFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [loi, setLoi] = useState('');

  const filteredEvents = events.filter(event =>
    (!eventTypeFilter || event.subjectType === eventTypeFilter)
    && (!eventDirectionFilter || event.direction === eventDirectionFilter)
    && (!eventDecisionFilter || event.decision === eventDecisionFilter)
  );

  const load = useCallback(async (search = '') => {
    setLoading(true);
    try { setEvents(await accessApi.events(search)); setLoi(''); }
    catch (err) { setLoi(errorText(err)); }
    finally { setLoading(false); }
  }, []);

  // eslint-disable-next-line react-hooks/exhaustive-deps -- nạp lại theo refreshKey
  useEffect(() => { void load(query); }, [refreshKey]);

  async function exportEvents() {
    if (!filteredEvents.length) return;
    const header = ['Đối tượng', 'Loại', 'Mã định danh', 'Căn hộ', 'Chiều', 'Kết quả', 'Thời gian', 'Ghi chú'];
    const rows = filteredEvents.map(event => [
      event.subjectName,
      subjectTypeText(event.subjectType),
      event.identifier,
      event.apartmentCode || '',
      event.direction === 'IN' ? 'Vào' : 'Ra',
      decisionText(event.decision),
      timeText(event.occurredAt),
      event.note || '',
    ]);
    const csv = [header, ...rows].map(row => row.map(value => `"${String(value).replaceAll('"', '""')}"`).join(',')).join('\r\n');
    try {
      await luuFile(new Blob([`﻿${csv}`], { type: 'text/csv;charset=utf-8' }), `nhat-ky-ra-vao-${new Date().toISOString().slice(0, 10)}.csv`);
    } catch (err) { notify(err instanceof Error ? err.message : 'Không xuất được tệp.', 'error'); }
  }

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    <Panel title="Lịch sử ra/vào" icon="person-outline" actions={<Text style={text.muted}>{filteredEvents.length}/{events.length}</Text>}>
      <Field label="Tìm" accessibilityLabel="Tìm tên, mã, căn hộ" value={query} onChangeText={setQuery} placeholder="Tìm tên, mã, căn hộ"
        returnKeyType="search" onSubmitEditing={() => void load(query)} autoCorrect={false} />
      <View style={s.hang}>
        <Button style={{ flex: 1 }} variant="secondary" icon="search" title="Tìm" onPress={() => void load(query)} />
        <Button style={{ flex: 1 }} variant="secondary" icon="download" title="Xuất CSV" disabled={!filteredEvents.length} onPress={() => void exportEvents()} />
      </View>
      <ChonMot label="Loại đối tượng" value={eventTypeFilter} onChange={setEventTypeFilter} options={[
        { value: '', label: 'Tất cả loại' }, { value: 'RESIDENT', label: 'Cư dân' }, { value: 'VEHICLE', label: 'Phương tiện' },
        { value: 'VISITOR', label: 'Khách' }, { value: 'SHIPPER', label: 'Shipper' }, { value: 'STAFF', label: 'Nhân viên' },
      ]} />
      <ChonMot label="Chiều" value={eventDirectionFilter} onChange={setEventDirectionFilter} options={[
        { value: '', label: 'Tất cả chiều' }, { value: 'IN', label: 'Vào' }, { value: 'OUT', label: 'Ra' },
      ]} />
      <ChonMot label="Kết quả" value={eventDecisionFilter} onChange={setEventDecisionFilter} options={[
        { value: '', label: 'Tất cả kết quả' }, { value: 'ALLOWED', label: 'Được phép' }, { value: 'DENIED', label: 'Từ chối' },
      ]} />
      {loi ? <Alert tone="danger" title="Không tải được lịch sử" action={<Button title="Thử lại" variant="secondary" onPress={() => void load(query)} />}>{loi}</Alert> : null}
      {loading && !events.length ? <LoadingState />
        : filteredEvents.length ? filteredEvents.map(event => <View key={event.id} style={s.dong}>
          <View style={s.hang}>
            <Text style={[text.strong, { flex: 1 }]}>{event.subjectName}</Text>
            <Badge tone={event.decision === 'ALLOWED' ? 'success' : 'danger'}>{decisionText(event.decision)}</Badge>
          </View>
          <Text style={text.muted}>{subjectTypeText(event.subjectType)} · {event.accessMethod}</Text>
          <Text style={text.body}>{event.identifier} · {event.apartmentCode || '—'}</Text>
          <View style={s.hang}>
            <Ionicons name={event.direction === 'IN' ? 'arrow-down' : 'arrow-up'} size={16} color={event.direction === 'IN' ? colors.success : colors.primary} />
            <Text style={[text.body, { color: event.direction === 'IN' ? colors.success : colors.primary }]}>{event.direction === 'IN' ? 'Vào' : 'Ra'}</Text>
            <Text style={text.muted}>· {timeText(event.occurredAt)}</Text>
          </View>
          <Text style={text.muted}>{event.note || 'Không có ghi chú'}</Text>
        </View>)
        : !loi ? <EmptyState icon="time-outline"
          title={events.length ? 'Không có bản ghi khớp bộ lọc' : 'Chưa có lịch sử ra/vào'}
          description={events.length ? 'Thử bỏ bớt bộ lọc hoặc đổi từ khóa tìm.' : 'Lượt quét mặt, quét mã và kiểm tra tay sẽ được ghi ở đây.'} /> : null}
    </Panel>
  </Screen>;
}

const s = StyleSheet.create({
  hang: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  dong: { borderTopWidth: 1, borderTopColor: colors.border, paddingTop: space.sm, gap: 2 },
});
