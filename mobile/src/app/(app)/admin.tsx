import { useCallback, useEffect, useMemo, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router, type Href } from 'expo-router';
import { usersApi, type Account } from '../../api/users';
import { residentsApi, type Resident } from '../../api/residents';
import { apartmentsApi, type Apartment } from '../../api/apartments';
import { managerApi, type ManagerRevenueSummary } from '../../api/manager';
import { ApiError } from '../../api/client';
import { Alert, Badge, Button, ListItem, LoadingState, Panel, Screen, colors, radius, space, text, type IconName } from '../../ui';
import { StatCard, StatGrid } from '../../features/quan-tri/StatCard';

const EMPTY_REVENUE: ManagerRevenueSummary = {
  totalInvoices: 0,
  paidInvoices: 0,
  unpaidInvoices: 0,
  processingInvoices: 0,
  overdueInvoices: 0,
  cancelledInvoices: 0,
  billedAmount: 0,
  collectedAmount: 0,
  outstandingAmount: 0,
};

type Snapshot = {
  accounts: Account[];
  residents: Resident[];
  apartments: Apartment[];
  revenue: ManagerRevenueSummary;
};

const EMPTY_SNAPSHOT: Snapshot = { accounts: [], residents: [], apartments: [], revenue: EMPTY_REVENUE };

function errorText(error: unknown) {
  return error instanceof ApiError ? error.detail : 'Không kết nối được máy chủ.';
}

function moneyText(value: number) {
  return `${new Intl.NumberFormat('vi-VN').format(value)} đ`;
}

function StatusRow({ label, value, total, color }: { label: string; value: number; total: number; color: string }) {
  const percent = total ? Math.round((value / total) * 100) : 0;
  return (
    <View style={{ gap: 4 }}>
      <View style={s.rowBetween}>
        <Text style={text.body}>{label}</Text>
        <Text style={text.strong}>{value} <Text style={text.muted}>({percent}%)</Text></Text>
      </View>
      <View style={s.track} accessibilityRole="progressbar" accessibilityLabel={label} accessibilityValue={{ min: 0, max: 100, now: percent }}>
        <View style={[s.fill, { width: `${percent}%`, backgroundColor: color }]} />
      </View>
    </View>
  );
}

function QuickLink({ to, label, detail, icon }: { to: string; label: string; detail: string; icon: IconName }) {
  return <ListItem icon={icon} title={label} subtitle={detail} chevron onPress={() => router.push(to as Href)} />;
}

/** Tổng quan hệ thống (ADMIN): số liệu trực tiếp từ tài khoản, cư dân, căn hộ và thu phí. */
export default function AdminDashboardScreen() {
  const [snapshot, setSnapshot] = useState<Snapshot>(EMPTY_SNAPSHOT);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');
  const [loadedAt, setLoadedAt] = useState<Date | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [accounts, residents, apartments, revenue] = await Promise.all([
        usersApi.list(),
        residentsApi.list(),
        apartmentsApi.list(),
        managerApi.revenue(),
      ]);
      setSnapshot({ accounts, residents, apartments, revenue });
      setLoadedAt(new Date());
    } catch (err) {
      setError(errorText(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const refresh = async () => {
    setRefreshing(true);
    await load();
    setRefreshing(false);
  };

  const { accounts, residents, apartments, revenue } = snapshot;
  const activeAccounts = accounts.filter(account => account.status === 'ACTIVE').length;
  const lockedAccounts = accounts.filter(account => account.status === 'LOCKED').length;
  const activeResidents = residents.filter(resident => resident.status === 'ACTIVE').length;
  const verifiedResidents = residents.filter(resident => resident.verificationStatus === 'VERIFIED').length;
  const occupiedApartments = apartments.filter(apartment => apartment.status === 'OCCUPIED').length;
  const vacantApartments = apartments.filter(apartment => apartment.status === 'VACANT').length;
  const maintenanceApartments = apartments.filter(apartment => apartment.status === 'MAINTENANCE').length;
  const roleCounts = useMemo(() => accounts.reduce<Record<string, number>>((counts, account) => {
    counts[account.role] = (counts[account.role] ?? 0) + 1;
    return counts;
  }, {}), [accounts]);
  const collectedPercent = revenue.billedAmount ? Math.round((revenue.collectedAmount / revenue.billedAmount) * 100) : 0;

  return (
    <Screen onRefresh={() => void refresh()} refreshing={refreshing}>
      <Text style={text.muted}>Số liệu trực tiếp từ tài khoản, cư dân, căn hộ và thu phí.</Text>

      {error ? (
        <Alert tone="danger" title="Không tải được số liệu"
          action={<Button title="Thử lại" variant="secondary" onPress={() => void refresh()} disabled={refreshing} />}>
          {error}
        </Alert>
      ) : null}

      {loading && !loadedAt ? <LoadingState label="Đang đồng bộ số liệu…" /> : <>
        <StatGrid>
          <StatCard onPress={() => router.push('/accounts' as Href)} label="Tài khoản" value={accounts.length} hint={`${activeAccounts} hoạt động · ${lockedAccounts} bị khóa`} icon="people-outline" />
          <StatCard onPress={() => router.push('/residents' as Href)} label="Cư dân đang ở" value={activeResidents} hint={`${verifiedResidents}/${residents.length} hồ sơ đã xác thực`} icon="home-outline" tone="success" />
          <StatCard onPress={() => router.push('/apartments' as Href)} label="Căn hộ đang ở" value={occupiedApartments} hint={`${vacantApartments} trống · ${maintenanceApartments} bảo trì`} icon="business-outline" tone="warning" />
          <StatCard onPress={() => router.push('/billing' as Href)} label="Còn phải thu" value={moneyText(revenue.outstandingAmount)} hint={`${revenue.totalInvoices} hóa đơn · đã thu ${collectedPercent}%`} icon="wallet-outline" tone="danger" />
        </StatGrid>

        <Panel title="Phân bổ vận hành" icon="pulse-outline">
          <StatusRow label="Căn hộ đã có người ở" value={occupiedApartments} total={apartments.length} color={colors.success} />
          <StatusRow label="Căn hộ còn trống" value={vacantApartments} total={apartments.length} color={colors.warning} />
          <StatusRow label="Cư dân đã xác thực CCCD" value={verifiedResidents} total={residents.length} color={colors.primary} />
          <View style={s.wrap}>
            {Object.entries(roleCounts).map(([role, count]) => <Badge key={role} tone="neutral">{role}: {count}</Badge>)}
            {!accounts.length && <Text style={text.muted}>Chưa có tài khoản.</Text>}
          </View>
        </Panel>

        <Panel title="Tình hình thu phí" icon="receipt-outline">
          <View style={s.wrap}>
            <View style={s.tile}><Text style={text.muted}>Đã thu</Text><Text style={[text.strong, { color: colors.success }]}>{moneyText(revenue.collectedAmount)}</Text></View>
            <View style={s.tile}><Text style={text.muted}>Chờ thu</Text><Text style={[text.strong, { color: colors.warning }]}>{moneyText(revenue.outstandingAmount)}</Text></View>
            <View style={s.tile}><Text style={text.muted}>Tổng phải thu</Text><Text style={text.strong}>{moneyText(revenue.billedAmount)}</Text></View>
          </View>
          <StatusRow label="Đã thanh toán" value={revenue.paidInvoices} total={revenue.totalInvoices} color={colors.success} />
          <StatusRow label="Chưa thanh toán" value={revenue.unpaidInvoices} total={revenue.totalInvoices} color={colors.warning} />
          <View style={s.wrap}>
            <Text style={text.muted}>Đang xử lý: {revenue.processingInvoices}</Text>
            <Text style={text.muted}>Quá hạn: {revenue.overdueInvoices}</Text>
            <Text style={text.muted}>Đã hủy: {revenue.cancelledInvoices}</Text>
          </View>
        </Panel>

        <Panel title="Truy cập nhanh" icon="shield-checkmark-outline">
          <QuickLink to="/accounts" label="Tài khoản" detail="Phân quyền và trạng thái" icon="people-outline" />
          <QuickLink to="/residents" label="Cư dân" detail="Hồ sơ và xác thực CCCD" icon="home-outline" />
          <QuickLink to="/apartments" label="Căn hộ" detail="Danh mục và tình trạng ở" icon="business-outline" />
          <QuickLink to="/billing" label="Thu phí" detail="Hóa đơn và thanh toán" icon="receipt-outline" />
        </Panel>
      </>}

      {loadedAt && <Text style={[text.muted, { textAlign: 'right' }]}>Cập nhật lúc {loadedAt.toLocaleTimeString('vi-VN')}</Text>}
    </Screen>
  );
}

const s = StyleSheet.create({
  rowBetween: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', gap: space.sm },
  track: { height: 8, borderRadius: 4, backgroundColor: '#eef1f5', overflow: 'hidden' },
  fill: { height: 8, borderRadius: 4 },
  wrap: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  tile: { flexGrow: 1, flexBasis: '30%', backgroundColor: colors.bg, borderRadius: radius.md, padding: space.sm, gap: 2 },
});
