import { useCallback } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router, useFocusEffect } from 'expo-router';
import { hoGiaDinhApi } from '../../../api/hoGiaDinh';
import { Alert, Badge, Button, EmptyState, ListItem, LoadingState, Panel, Screen, colors, text, useLoader } from '../../../ui';
import { ngay, quanHe } from '../../../features/ho-gia-dinh/hoGiaDinhNhan';

/** Danh sách sổ hộ: mỗi người một dòng, bấm vào để xem và thao tác ở trang chi tiết. */
export default function ResidentHouseholdPage() {
  const { data: ho, error: loiTai, refreshing, reload, refresh } = useLoader(hoGiaDinhApi.xem);

  // Tải lại mỗi lần quay về (sau khi thêm/xóa thành viên), như web điều hướng lại trang danh sách.
  useFocusEffect(useCallback(() => { void reload(); }, []));

  return (
    <Screen onRefresh={refresh} refreshing={refreshing}>
      {ho && <Text style={text.muted}>Căn hộ {ho.apartmentCode} · {ho.members.length} người</Text>}
      {ho?.laChuHo && <Button title="Thêm thành viên" icon="add" onPress={() => router.push('/ho-gia-dinh/them')} />}
      {loiTai && <Alert tone="danger" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={reload} />}>{loiTai}</Alert>}
      <Panel>
        {!ho && !loiTai && <LoadingState label="Đang tải sổ hộ…" />}
        {ho && !ho.members.length && <EmptyState icon="people-outline" title="Chưa có thành viên hộ gia đình"
          action={ho.laChuHo && <Button title="Thêm thành viên" icon="add" onPress={() => router.push('/ho-gia-dinh/them')} />} />}
        {ho?.members.map(m => (
          <ListItem
            key={m.memberId}
            chevron
            onPress={() => router.push({ pathname: '/ho-gia-dinh/[memberId]', params: { memberId: m.memberId } })}
            title={<View style={s.row}>
              <View style={s.dot}><Text style={s.dotText}>{m.fullName.charAt(0)}</Text></View>
              <Text style={[text.strong, { flexShrink: 1 }]}>{m.fullName}{m.laToi && <Text style={text.muted}> (tôi)</Text>}</Text>
            </View>}
            subtitle={<View style={{ gap: 4 }}>
              <View style={[s.row, { flexWrap: 'wrap', gap: 4 }]}>
                {m.isHead && <Badge tone="primary">Chủ hộ</Badge>}
                {m.coTaiKhoan && <Badge tone="success">Có tài khoản</Badge>}
                <Badge tone={m.soAnhKhuonMat > 0 ? 'success' : 'warning'}>{m.soAnhKhuonMat > 0 ? `${m.soAnhKhuonMat} ảnh khuôn mặt` : 'Chưa có khuôn mặt'}</Badge>
              </View>
              <Text style={text.muted}>{quanHe(m)} · {ngay(m.dob)}</Text>
            </View>}
          />
        ))}
      </Panel>
    </Screen>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  dot: { width: 28, height: 28, borderRadius: 14, backgroundColor: colors.primaryLight, alignItems: 'center', justifyContent: 'center' },
  dotText: { color: colors.primary, fontWeight: '700' },
});
