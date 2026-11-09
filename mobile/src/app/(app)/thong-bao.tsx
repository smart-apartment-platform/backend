import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { residentPortalApi, type ResidentNotification } from '../../api/residentPortal';
import { Alert, Button, EmptyState, LoadingState, Panel, Screen, colors, space, text } from '../../ui';
import { LichSapToi } from '../../features/tong-quan/LichSapToi';
import { LoiChao } from '../../features/tong-quan/LoiChao';
import { useCongCuDan } from '../../features/tong-quan/useCongCuDan';
import { dateTimeText } from '../../features/tong-quan/dinhDang';

/** Thông báo của cư dân — port từ web ResidentNotificationPage. */
export default function ThongBaoScreen() {
  const { profile, data, setData, loading, refreshing, error, reload, refresh } = useCongCuDan(residentPortalApi.notifications);
  const [lanTai, setLanTai] = useState(0);

  return (
    <Screen refreshing={refreshing} onRefresh={() => { setLanTai(n => n + 1); void refresh(); }}>
      <LoiChao profile={profile} />
      {error ? <Alert tone="danger" title="Không tải được dữ liệu"
        action={<Button title="Thử lại" icon="refresh" variant="secondary" loading={loading} onPress={() => void reload()} />}>{error}</Alert> : null}
      {loading ? <LoadingState label="Đang tải không gian cư dân…" />
        : <NotificationPage notifications={data ?? []} setNotifications={setData} lanTai={lanTai} />}
    </Screen>
  );
}

function NotificationPage({ notifications, setNotifications, lanTai }: {
  notifications: ResidentNotification[]; setNotifications: (n: ResidentNotification[]) => void; lanTai: number;
}) {
  const [markingAll, setMarkingAll] = useState(false);
  const unreadCount = notifications.filter(n => !n.read).length;
  async function markRead(id: string) { const item = notifications.find(n => n.id === id); if (!item || item.read) return; try { await residentPortalApi.markNotificationRead(id); setNotifications(notifications.map(n => n.id === id ? { ...n, read: true } : n)); } catch { /* giữ chưa đọc để thử lại */ } }
  async function markAllRead() { setMarkingAll(true); try { await residentPortalApi.markAllNotificationsRead(); setNotifications(notifications.map(n => ({ ...n, read: true }))); } catch { /* giữ nguyên để thử lại */ } finally { setMarkingAll(false); } }

  return (
    <>
      <LichSapToi lanTaiNgoai={lanTai} />
      <Panel title="Thông báo mới nhất" icon="notifications-outline"
        actions={unreadCount > 0 ? <Button title={markingAll ? 'Đang đánh dấu…' : 'Đọc tất cả'} icon="checkmark-done-outline" variant="secondary"
          disabled={markingAll} onPress={() => void markAllRead()} style={{ minHeight: 34, paddingHorizontal: space.md }} /> : null}>
        {unreadCount > 0 && <Text style={text.muted}>{unreadCount} thông báo chưa đọc · chạm vào thông báo để đánh dấu đã đọc</Text>}
        {notifications.length ? notifications.map(n => (
          // Chỉ thông báo chưa đọc mới bấm được (đánh dấu đã đọc); đã đọc thì là dòng tĩnh.
          <Pressable key={n.id} disabled={n.read} onPress={() => void markRead(n.id)}
            style={({ pressed }) => [s.notice, !n.read && s.unread, pressed && { opacity: 0.7 }]}>
            <View style={s.dot}><Ionicons name="notifications-outline" size={16} color={colors.primary} /></View>
            <View style={{ flex: 1, gap: 2 }}>
              <View style={{ flexDirection: 'row', gap: space.sm }}>
                <Text style={[text.body, { flex: 1, fontWeight: n.read ? '500' : '700' }]}>{n.title}</Text>
                <Text style={s.xs}>{dateTimeText(n.createdAt)}</Text>
              </View>
              <Text style={[text.body, { color: colors.textSecondary }]}>{n.text}</Text>
              <Text style={[s.xs, { color: colors.primary }]}>{n.type}{!n.read && ' · Chưa đọc'}</Text>
            </View>
          </Pressable>
        )) : <EmptyState icon="notifications-outline" title="Chưa có thông báo" description="Thông báo từ ban quản lý sẽ hiện ở đây." />}
      </Panel>
    </>
  );
}

const s = StyleSheet.create({
  notice: { flexDirection: 'row', gap: space.md, paddingVertical: space.md, paddingLeft: space.sm, borderLeftWidth: 3, borderLeftColor: 'transparent', borderTopWidth: 1, borderTopColor: colors.border },
  unread: { borderLeftColor: colors.primary, backgroundColor: colors.primaryLight },
  dot: { width: 30, height: 30, borderRadius: 15, alignItems: 'center', justifyContent: 'center', backgroundColor: colors.primaryLight },
  xs: { fontSize: 12, color: colors.textMuted },
});
