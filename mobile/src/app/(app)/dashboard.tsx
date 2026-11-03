import { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { router, type Href } from 'expo-router';
import { napSoLieu, type ChiSo, type SoLieuBangDieuKhien } from '../../api/dashboard';
import { ApiError } from '../../api/client';
import { useAuth } from '../../auth/useAuth';
import { canSee } from '../../auth/permissions';
import { quyenCua } from '../../auth/quyen';
import { Alert, Button, LoadingState, Screen, colors, space, text, type IconName } from '../../ui';
import BieuDoLapDay from '../../components/BieuDoLapDay';
import BieuDoNo from '../../components/BieuDoNo';
import BieuDoThuPhi from '../../components/BieuDoThuPhi';
import { StatCard, StatGrid } from '../../features/can-ho-ql/StatCard';

/**
 * Nhãn của một ô số liệu. Ô lấy từ dữ liệu giả mang nhãn chữ "dữ liệu giả" chứ không chỉ
 * đổi màu: người không phân biệt được màu vẫn phải biết con số nào chưa có thật.
 */
function Nhan({ nhan, that }: { nhan: string; that: boolean }) {
  return (
    <View style={s.nhan}>
      <Text style={s.nhanText}>{nhan}</Text>
      {!that && <View style={s.fakeTag}><Ionicons name="flask-outline" size={11} color={colors.warning} /><Text style={s.fakeText}>dữ liệu giả</Text></View>}
    </View>
  );
}

export default function DashboardPage() {
  const { user } = useAuth();
  const [d, setD] = useState<SoLieuBangDieuKhien | null>(null);
  const [loi, setLoi] = useState('');
  const [refreshing, setRefreshing] = useState(false);

  const tai = useCallback(async () => {
    try { setD(await napSoLieu()); setLoi(''); }
    catch (e: unknown) { setLoi(e instanceof ApiError ? e.detail : 'Không tải được số liệu'); }
  }, []);

  useEffect(() => { void tai(); }, [tai]);

  const keoTaiLai = async () => { setRefreshing(true); try { await tai(); } finally { setRefreshing(false); } };

  // Chỉ gắn link khi vai trò hiện tại vào được trang đích (ví dụ /operations chỉ cho MANAGER).
  const toi = (path: string) => (user && canSee(path, quyenCua(user)) ? () => router.push(path as Href) : undefined);

  if (loi) {
    return (
      <Screen>
        <Alert tone="danger" title="Không tải được số liệu"
          action={<Button title="Thử lại" variant="secondary" onPress={() => { setLoi(''); void tai(); }} />}>
          {loi}
        </Alert>
      </Screen>
    );
  }

  if (!d) return <Screen><LoadingState label="Đang tải số liệu…" /></Screen>;

  const o = (nhan: string, c: ChiSo, tone: 'primary' | 'success' | 'warning', icon: IconName, onPress?: () => void) =>
    <StatCard label={<Nhan nhan={nhan} that={c.that} />} value={c.giaTri.toLocaleString('vi-VN')} tone={tone} icon={icon} onPress={onPress} />;

  const oAnNinh = (nhan: string, c: ChiSo | null, icon: IconName, onPress: (() => void) | undefined, hint: string) =>
    <StatCard label={nhan} icon={icon} onPress={onPress}
      value={c ? c.giaTri.toLocaleString('vi-VN') : '—'}
      tone={!c ? 'primary' : c.giaTri > 0 ? 'danger' : 'success'}
      hint={c ? hint : 'Chưa tải được số liệu'} />;

  return (
    <Screen onRefresh={() => void keoTaiLai()} refreshing={refreshing}>
      <Text style={text.muted}>Tổng quan tình hình chung cư</Text>
      {/* Hai con số ngữ cảnh — dồn lên đầu như cạnh tiêu đề của web. */}
      <View style={s.metrics}>
        {([['Căn hộ', d.tongCanHo, 'business-outline', '/apartments'], ['Cư dân', d.tongCuDan, 'people-outline', '/residents']] as const).map(([nhan, chiSo, icon, path]) => {
          const dich = toi(path);
          return (
            <Pressable key={nhan} onPress={dich} disabled={!dich} style={s.metric}>
              <Ionicons name={icon} size={16} color={dich ? colors.primary : colors.textSecondary} />
              <Text style={s.metricSo}>{chiSo.giaTri}</Text>
              <Text style={text.muted}>{nhan}</Text>
            </Pressable>
          );
        })}
      </View>

      <BieuDoLapDay lapDay={d.lapDay} theoToa={d.theoToa} />
      <BieuDoNo ds={d.topNo} />
      <BieuDoThuPhi daThu={d.daThu.giaTri} chuaThu={d.chuaThu.giaTri} />

      <StatGrid>
        {o('Yêu cầu đang xử lý', d.yeuCauDangXuLy, 'primary', 'clipboard-outline', toi('/operations'))}
        {o('Khách đang trong chung cư', d.khachTrongChungCu, 'primary', 'person-outline')}
        {/* "Vào − ra hôm nay" KHÔNG phải số người đang trong tòa. Chỉ hiện hai con số đếm được. */}
        <StatCard label={<Nhan nhan="Thống kê ra/vào hôm nay" that={d.luotVaoHomNay.that} />}
          value={`${(d.luotVaoHomNay.giaTri + d.luotRaHomNay.giaTri).toLocaleString('vi-VN')} lượt`}
          hint={`${d.luotVaoHomNay.giaTri} vào · ${d.luotRaHomNay.giaTri} ra`}
          icon="swap-horizontal-outline" />
      </StatGrid>

      {/* An ninh: ban quản lý theo dõi, bảo vệ xử lý. Ô không tải được hiện "—" thay vì làm hỏng cả trang. */}
      <StatGrid>
        {oAnNinh('Sự cố an ninh đang mở', d.suCoDangMo, 'alert-circle-outline', toi('/security/su-co'), 'Mới và đang xử lý')}
        {oAnNinh('Cảnh báo chưa xử lý', d.canhBaoChuaXuLy, 'shield-outline', toi('/security/canh-bao'), 'Cảnh báo AI tại cổng')}
      </StatGrid>
    </Screen>
  );
}

const s = StyleSheet.create({
  nhan: { flex: 1, gap: 4 },
  nhanText: { fontSize: 13, color: colors.textSecondary },
  fakeTag: { flexDirection: 'row', alignItems: 'center', gap: 3, alignSelf: 'flex-start', backgroundColor: colors.warningLight, borderRadius: 999, paddingHorizontal: 6, paddingVertical: 1 },
  fakeText: { fontSize: 11, color: colors.warning, fontWeight: '600' },
  metrics: { flexDirection: 'row', gap: space.sm },
  metric: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: 6, backgroundColor: colors.surface, borderRadius: 10, borderWidth: 1, borderColor: colors.border, padding: space.md },
  metricSo: { fontSize: 17, fontWeight: '700', color: colors.text, fontVariant: ['tabular-nums'] },
});
