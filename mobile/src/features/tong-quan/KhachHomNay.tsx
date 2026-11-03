import { useCallback, useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { router } from 'expo-router';
import { visitorsApi, type Visitor } from '../../api/visitors';
import { Alert, Badge, Button, EmptyState, LoadingState, Panel, colors, space, text } from '../../ui';
import { guestStatus, isGuestToday, timeRangeText } from './khachNhan';

/** Khách của căn trong hôm nay (chờ duyệt/đã duyệt). */
export function KhachHomNay({ lanTaiNgoai = 0 }: { lanTaiNgoai?: number }) {
  const [guests, setGuests] = useState<Visitor[] | null>(null);
  const [loi, setLoi] = useState('');
  const tai = useCallback(() => {
    setLoi('');
    visitorsApi.mine().then(setGuests).catch(err => setLoi(err instanceof Error ? err.message : 'Không tải được khách thăm.'));
  }, []);
  useEffect(() => { tai(); }, [tai, lanTaiNgoai]);
  const todayGuests = (guests ?? []).filter(isGuestToday);
  return (
    <Panel title="Khách hôm nay" icon="people-outline"
      actions={<Button title="Quản lý" variant="ghost" onPress={() => router.push('/khach')} />}>
      {loi ? <Alert tone="danger" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={tai} />}>{loi}</Alert>
        : guests === null ? <LoadingState />
        : todayGuests.length === 0 ? <EmptyState icon="people-outline" title="Hôm nay chưa có khách đăng ký"
            action={<Button title="Đăng ký khách" icon="person-add-outline" variant="secondary" onPress={() => router.push('/khach')} />} />
        : todayGuests.map(v => {
          const s = guestStatus(v);
          return (
            <View key={v.id} style={{ flexDirection: 'row', alignItems: 'center', gap: space.sm, paddingVertical: space.sm, borderTopWidth: 1, borderTopColor: colors.border }}>
              <View style={{ flex: 1 }}>
                <Text style={text.strong} numberOfLines={1}>{v.fullName}</Text>
                <Text style={text.muted}>{timeRangeText(v)}</Text>
              </View>
              <Badge tone={s.tone}>{s.label}</Badge>
            </View>
          );
        })}
    </Panel>
  );
}
