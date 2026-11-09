import { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useLocalSearchParams, router } from 'expo-router';
import { usersApi, type Account } from '../../../api/users';
import { luuFile } from '../../../api/luuFile';
import { DANH_MUC_QUYEN } from '../../../auth/quyen';
import {
  Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen, Segmented,
  colors, confirm, space, text, toast, type IconName,
} from '../../../ui';
import { CreateModal, DetailModal, EditModal, RoleBadge, StatusBadge } from '../../../features/quan-tri/AccountModals';
import { PermissionModal } from '../../../features/quan-tri/AccountPermissionModal';
import { AiQuotaModal } from '../../../features/quan-tri/AccountAiQuotaModal';
import { StatCard, StatGrid } from '../../../features/quan-tri/StatCard';
import { doiLoi } from '../../../features/quan-tri/accountUtils';

type ModalState =
  | { type: 'view'; account: Account }
  | { type: 'edit'; account: Account }
  | { type: 'perm'; account: Account }
  | { type: 'quota'; account: Account }
  | { type: 'create' }
  | null;

type TabId = 'nhan-vien' | 'cu-dan';
const TABS: { id: TabId; label: string }[] = [
  { id: 'nhan-vien', label: 'Tài khoản nhân viên' },
  { id: 'cu-dan', label: 'Tài khoản cư dân' },
];
const VAI_TRO_NHAN_VIEN = ['ADMIN', 'MANAGER', 'SECURITY'] as const;
const thuocTab = (a: Account, tab: TabId) => (tab === 'cu-dan') === (a.role === 'RESIDENT');
const tenQuyen = (ma: string) => DANH_MUC_QUYEN.find(q => q.ma === ma)?.ten ?? ma;

/** Quản lý tài khoản (ADMIN): tab nhân viên/cư dân, khóa/mở, phân quyền, hạn mức AI. */
export default function AccountManagementScreen() {
  const params = useLocalSearchParams<{ tab?: string }>();
  const tab: TabId = params.tab === 'cu-dan' ? 'cu-dan' : 'nhan-vien';
  const laNhanVien = tab === 'nhan-vien';
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [refreshing, setRefreshing] = useState(false);
  const [modal, setModal] = useState<ModalState>(null);
  const [loiTrang, setLoiTrang] = useState('');

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    setLoiTrang('');
    try {
      setAccounts(await usersApi.list());
    } catch (err) {
      setLoiTrang(doiLoi(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void loadAccounts(); }, [loadAccounts]);

  const doiTab = (t: TabId) => {
    if (t === tab) return;
    router.setParams({ tab: t });
    setRoleFilter('');
  };

  const handleRefresh = async () => {
    setRefreshing(true);
    await loadAccounts();
    setRefreshing(false);
  };

  const handleToggleStatus = async (acc: Account) => {
    const truoc = accounts.find(a => a.id === acc.id);
    if (!truoc) return;
    const sau = truoc.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE';
    if (sau === 'LOCKED' && !(await confirm({
      title: `Khóa tài khoản "${truoc.username}"?`,
      message: 'Người dùng sẽ không đăng nhập được cho tới khi được mở khóa.',
      confirmText: 'Khóa tài khoản',
      danger: true,
    }))) return;

    // Đổi giao diện trước cho mượt, nhưng PHẢI hoàn tác nếu máy chủ từ chối — backend
    // chặn việc tự khóa mình hoặc khóa quản trị viên cuối cùng.
    setAccounts(prev => prev.map(a => a.id === acc.id ? { ...a, status: sau } : a));
    try {
      await usersApi.update(acc.id, { status: sau });
      toast(sau === 'LOCKED' ? 'Đã khóa tài khoản.' : 'Đã mở khóa tài khoản.');
    } catch (err) {
      setAccounts(prev => prev.map(a => a.id === acc.id ? truoc : a));
      toast(doiLoi(err), 'Lỗi');
    }
  };

  /** Khóa/mở trợ lý AI của một tài khoản; cập nhật dòng theo phản hồi của máy chủ. */
  const handleToggleAi = async (acc: Account) => {
    const bat = acc.aiAgentEnabled === false;
    if (!bat && !(await confirm({
      title: `Khóa trợ lý AI của "${acc.username}"?`,
      message: 'Người dùng vẫn đăng nhập bình thường nhưng không dùng được trợ lý AI.',
      confirmText: 'Khóa trợ lý AI',
      danger: true,
    }))) return;
    try {
      await (bat ? usersApi.unlockAi(acc.id) : usersApi.lockAi(acc.id));
      setAccounts(prev => prev.map(a => a.id === acc.id ? { ...a, aiAgentEnabled: bat } : a));
      toast(bat ? 'Đã mở trợ lý AI.' : 'Đã khóa trợ lý AI.');
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    }
  };

  /** Gỡ khóa tạm do đăng nhập sai: gửi lại enabled = true, backend xóa locked_until và bộ đếm. */
  const handleClearLock = async (acc: Account) => {
    try {
      const sau = await usersApi.update(acc.id, { status: 'ACTIVE' });
      setAccounts(prev => prev.map(a => a.id === acc.id ? sau : a));
      toast('Đã gỡ tạm khóa đăng nhập.');
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    }
  };

  const handleDelete = async (acc: Account) => {
    if (!(await confirm({
      title: `Xóa tài khoản "${acc.username}"?`,
      message: `Hành động này không thể hoàn tác. Mọi dữ liệu liên quan đến tài khoản này sẽ bị xóa vĩnh viễn.\nVai trò: ${acc.role} · ID: ${acc.id}`,
      confirmText: 'Xác nhận xóa',
      danger: true,
    }))) return;
    try {
      await usersApi.remove(acc.id);
      setAccounts(prev => prev.filter(a => a.id !== acc.id));
      toast('Đã xóa tài khoản thành công.');
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    }
  };

  const tabAccounts = accounts.filter(a => thuocTab(a, tab));
  const filteredAccounts = tabAccounts.filter(a => {
    const tu = searchTerm.trim().toLowerCase();
    const khop = !tu
      || a.username.toLowerCase().includes(tu)
      || a.fullName.toLowerCase().includes(tu)
      || a.email.toLowerCase().includes(tu);
    return khop && (roleFilter ? a.role === roleFilter : true);
  });

  /** Xuất đúng những dòng đang hiển thị sau tìm kiếm/lọc, không phải toàn bộ danh sách. */
  const xuatCsv = async () => {
    const oCsv = (v: string) => `"${v.replace(/"/g, '""')}"`;  // bọc để dấu phẩy trong tên không tách cột
    const dong = [
      ['Tên đăng nhập', 'Họ và tên', 'Email', 'Vai trò', 'Trạng thái', 'Ngày tạo'],
      ...filteredAccounts.map(a => [a.username, a.fullName, a.email, a.role, a.status, a.createdAt]),
    ];
    // ﻿ (BOM) để Excel hiểu đúng UTF-8, thiếu nó thì tiếng Việt hiển thị sai.
    const blob = new Blob(['﻿' + dong.map(r => r.map(oCsv).join(',')).join('\n')], { type: 'text/csv;charset=utf-8' });
    try {
      await luuFile(blob, `tai-khoan-${tab}-${new Date().toISOString().slice(0, 10)}.csv`);
    } catch (err) {
      toast(err instanceof Error ? err.message : 'Không xuất được tệp.', 'Lỗi');
    }
  };

  const totalActive = tabAccounts.filter(a => a.status === 'ACTIVE').length;
  const totalLocked = tabAccounts.filter(a => a.status === 'LOCKED').length;
  const dangLoc = !!searchTerm.trim() || !!roleFilter;

  const oQuyenBoSung = (acc: Account) => {
    if (acc.role === 'ADMIN') return <Badge tone="primary">Toàn quyền</Badge>;
    const ds = acc.permissions ?? [];
    if (ds.length === 0) return null;
    const ten = ds.map(tenQuyen);
    return <Badge tone="success">{ds.length === 1 ? ten[0] : `${ds.length} quyền: ${ten.join(', ')}`}</Badge>;
  };

  const the = (acc: Account) => {
    const khoa = acc.status === 'ACTIVE';
    return (
      <View key={acc.id} style={s.card}>
        <Pressable onPress={() => setModal({ type: 'view', account: acc })} style={{ gap: 6 }}>
          <View style={s.cardHead}>
            <Ionicons name="person-circle-outline" size={32} color={colors.textSecondary} />
            <View style={{ flex: 1 }}>
              <Text style={text.strong} numberOfLines={1}>{acc.username}</Text>
              <Text style={text.muted} numberOfLines={1}>{acc.fullName}</Text>
            </View>
            <RoleBadge role={acc.role} />
          </View>
          <View style={s.badges}>
            <StatusBadge status={acc.status} lockedUntil={acc.lockedUntil} />
            {acc.aiAgentEnabled === false && <Badge tone="warning">AI: tắt</Badge>}
            {(acc.aiDailyMessageLimit != null || acc.aiDailyTokenLimit != null) && <Badge tone="primary">AI: hạn mức riêng</Badge>}
            {laNhanVien && oQuyenBoSung(acc)}
          </View>
          <Text style={text.muted}>Ngày tạo: {acc.createdAt}</Text>
        </Pressable>
        <View style={s.actions}>
          <NutIcon icon="eye-outline" label={`Xem chi tiết ${acc.username}`} onPress={() => setModal({ type: 'view', account: acc })} />
          <NutIcon icon="create-outline" label={`Chỉnh sửa ${acc.username}`} onPress={() => setModal({ type: 'edit', account: acc })} />
          {(acc.role === 'MANAGER' || acc.role === 'SECURITY') && (
            <NutIcon icon="shield-checkmark-outline" label={`Phân quyền ${acc.username}`} onPress={() => setModal({ type: 'perm', account: acc })} />
          )}
          {khoa && acc.lockedUntil && (
            <NutIcon icon="lock-open-outline" color={colors.success} label={`Gỡ tạm khóa đăng nhập ${acc.username}`} onPress={() => void handleClearLock(acc)} />
          )}
          <NutIcon icon={khoa ? 'lock-closed-outline' : 'lock-open-outline'} color={khoa ? colors.warning : colors.success}
            label={`${khoa ? 'Khóa' : 'Mở khóa'} tài khoản ${acc.username}`} onPress={() => void handleToggleStatus(acc)} />
          <NutIcon icon={acc.aiAgentEnabled === false ? 'sparkles-outline' : 'remove-circle-outline'}
            color={acc.aiAgentEnabled === false ? colors.success : colors.warning}
            label={`${acc.aiAgentEnabled === false ? 'Mở' : 'Khóa'} trợ lý AI của ${acc.username}`} onPress={() => void handleToggleAi(acc)} />
          <NutIcon icon="speedometer-outline" label={`Hạn mức AI của ${acc.username}`} onPress={() => setModal({ type: 'quota', account: acc })} />
          <NutIcon icon="trash-outline" color={colors.danger} label={`Xóa tài khoản ${acc.username}`} onPress={() => void handleDelete(acc)} />
        </View>
      </View>
    );
  };

  return (
    <Screen onRefresh={() => void handleRefresh()} refreshing={refreshing}>
      {modal?.type === 'view' && <DetailModal account={modal.account} onClose={() => setModal(null)} onEdit={() => setModal({ type: 'edit', account: modal.account })} />}
      {modal?.type === 'edit' && (
        <EditModal account={modal.account} onClose={() => setModal(null)}
          onSave={updated => {
            setAccounts(prev => prev.map(a => a.id === updated.id ? updated : a));
            toast('Đã cập nhật tài khoản thành công.');
          }} />
      )}
      {modal?.type === 'perm' && (
        <PermissionModal account={modal.account} onClose={() => setModal(null)}
          onSaved={permissions => {
            const id = modal.account.id;
            setAccounts(prev => prev.map(a => a.id === id ? { ...a, permissions } : a));
          }} />
      )}
      {modal?.type === 'quota' && (
        <AiQuotaModal account={modal.account} onClose={() => setModal(null)}
          onSaved={sau => setAccounts(prev => prev.map(a => a.id === sau.id
            ? { ...a, aiDailyMessageLimit: sau.aiDailyMessageLimit, aiDailyTokenLimit: sau.aiDailyTokenLimit } : a))} />
      )}
      {modal?.type === 'create' && (
        <CreateModal defaultRole={laNhanVien ? 'SECURITY' : 'RESIDENT'} onClose={() => setModal(null)}
          onCreate={acc => {
            setAccounts(prev => [acc, ...prev]);
            toast('Tạo tài khoản thành công.');
          }} />
      )}

      <Text style={text.muted}>Theo dõi tài khoản và phân quyền chi tiết cho nhân viên</Text>
      <View style={{ flexDirection: 'row', gap: space.sm }}>
        <Button title="Thêm tài khoản" icon="add" onPress={() => setModal({ type: 'create' })} style={{ flex: 1 }} />
        <Button title="Xuất dữ liệu" icon="download-outline" variant="secondary" onPress={() => void xuatCsv()}
          disabled={filteredAccounts.length === 0} style={{ flex: 1 }} />
      </View>

      {/* Lỗi tải danh sách. Lỗi khóa/mở khóa/xóa báo bằng toast. */}
      {loiTrang ? (
        <Alert tone="danger" title="Không tải được danh sách tài khoản"
          action={<Button title="Thử lại" variant="secondary" onPress={() => void loadAccounts()} />}>
          {loiTrang}
        </Alert>
      ) : null}

      <Segmented value={tab} onChange={doiTab}
        options={TABS.map(t => ({ value: t.id, label: loading ? t.label : `${t.label} (${accounts.filter(a => thuocTab(a, t.id)).length})` }))} />

      <StatGrid>
        <StatCard label={laNhanVien ? 'Tài khoản nhân viên' : 'Tài khoản cư dân'} value={loading ? '—' : tabAccounts.length} icon="people-outline" />
        <StatCard label="Hoạt động" value={loading ? '—' : totalActive} tone="success" icon="checkmark-circle-outline" />
        <StatCard label="Bị khóa" value={loading ? '—' : totalLocked} tone="danger" icon="alert-circle-outline" />
      </StatGrid>

      <Panel>
        <Field label="Tìm kiếm tài khoản" value={searchTerm} onChangeText={setSearchTerm}
          placeholder="Tìm theo tên đăng nhập, họ tên, email…" autoCapitalize="none" autoCorrect={false} />
        {laNhanVien && (
          <ChonMot label="Vai trò" value={roleFilter} onChange={setRoleFilter}
            options={[{ value: '', label: 'Tất cả vai trò' }, ...VAI_TRO_NHAN_VIEN.map(r => ({ value: r, label: r }))]} />
        )}
        <Text style={text.muted}>Hiển thị {filteredAccounts.length} / {tabAccounts.length} tài khoản</Text>
      </Panel>

      {loading ? <LoadingState />
        : filteredAccounts.length === 0 ? (
          dangLoc ? (
            <EmptyState icon="search-outline" title="Không tìm thấy tài khoản nào phù hợp"
              description="Thử từ khóa khác hoặc bỏ bộ lọc vai trò."
              action={<Button title="Xóa bộ lọc" variant="secondary" onPress={() => { setSearchTerm(''); setRoleFilter(''); }} />} />
          ) : (
            <EmptyState icon="people-outline" title="Chưa có tài khoản nào"
              description={laNhanVien ? 'Tạo tài khoản nhân viên đầu tiên để cấp quyền truy cập hệ thống.' : 'Chưa có cư dân nào được cấp tài khoản.'}
              action={<Button title="Thêm tài khoản" icon="add" onPress={() => setModal({ type: 'create' })} />} />
          )
        ) : filteredAccounts.map(the)}
    </Screen>
  );
}

function NutIcon({ icon, label, onPress, color = colors.primary }: { icon: IconName; label: string; onPress: () => void; color?: string }) {
  return (
    <Pressable onPress={onPress} accessibilityLabel={label} hitSlop={6} style={({ pressed }) => [s.iconBtn, pressed && { opacity: 0.6 }]}>
      <Ionicons name={icon} size={20} color={color} />
    </Pressable>
  );
}

const s = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: space.sm },
  cardHead: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  badges: { flexDirection: 'row', flexWrap: 'wrap', gap: 6 },
  actions: { flexDirection: 'row', flexWrap: 'wrap', gap: space.xs, borderTopWidth: 1, borderTopColor: colors.border, paddingTop: space.sm },
  iconBtn: { width: 38, height: 38, borderRadius: 19, alignItems: 'center', justifyContent: 'center', backgroundColor: '#f5f7fa' },
});
