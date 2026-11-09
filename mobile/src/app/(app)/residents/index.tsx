import { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { residentsApi, type Resident, type TemporaryResidenceReadiness } from '../../../api/residents';
import { managerApi } from '../../../api/manager';
import { excelApi } from '../../../api/excel';
import { ExcelImportModal } from '../../../components/ExcelImportModal';
import { ResidentFormModal, TemporaryResidenceModal } from '../../../features/cu-dan-ql/ResidentManagementModals';
import { doiLoi } from '../../../features/cu-dan-ql/residentErrors';
import {
  Alert, AnhXacThuc, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen, Segmented,
  colors, confirm, radius, space, text, toast,
} from '../../../ui';

const READINESS_FILTERS = [
  { key: 'COMPLETE', label: 'Đủ điều kiện', color: colors.success },
  { key: 'MISSING', label: 'Cần bổ sung', color: colors.warning },
  { key: 'REGISTERED', label: 'Đã đăng ký tạm trú', color: colors.primary },
] as const;

export default function ResidentManagementPage() {
  const [residents, setResidents] = useState<Resident[]>([]);
  const [readiness, setReadiness] = useState<TemporaryResidenceReadiness[]>([]);
  const [loading, setLoading] = useState(true);

  // Filters
  const [search, setSearch] = useState('');
  const [viewTab, setViewTab] = useState<'ALL' | 'ACTIVE' | 'MOVED_OUT'>('ALL');
  const [blockFilter, setBlockFilter] = useState('');
  const [residenceFilter, setResidenceFilter] = useState<'ALL' | 'COMPLETE' | 'MISSING' | 'REGISTERED'>('ALL');

  // Modals
  const [modal, setModal] = useState<'create' | 'edit' | 'import' | null>(null);
  const [exporting, setExporting] = useState(false);
  const [selected, setSelected] = useState<Resident | null>(null);
  const [selectedForResidence, setSelectedForResidence] = useState<TemporaryResidenceReadiness | null>(null);
  const [registeringResidence, setRegisteringResidence] = useState(false);
  const [notifyingResidentId, setNotifyingResidentId] = useState<string | null>(null);
  const [notifiedResidentIds, setNotifiedResidentIds] = useState<Set<string>>(() => new Set());

  const [loiTrang, setLoiTrang] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setLoiTrang('');
    try {
      const [residentData, readinessData] = await Promise.all([
        residentsApi.list(),
        residentsApi.temporaryResidenceReadiness(),
      ]);
      setResidents(residentData);
      setReadiness(readinessData);
    } catch (err) {
      setLoiTrang(doiLoi(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const xuatExcel = async () => {
    setExporting(true);
    try {
      await excelApi.tai('/residence/residents/export.xlsx', `cu-dan_${new Date().toISOString().slice(0, 10)}.xlsx`);
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    } finally {
      setExporting(false);
    }
  };

  const handleSave = (r: Resident) => {
    setResidents(prev => {
      const idx = prev.findIndex(x => x.id === r.id);
      return idx >= 0 ? prev.map(x => x.id === r.id ? r : x) : [r, ...prev];
    });
    void residentsApi.temporaryResidenceReadiness().then(setReadiness).catch(err => toast(doiLoi(err), 'Lỗi'));
    toast(modal === 'edit' ? 'Đã cập nhật hồ sơ.' : 'Đã thêm cư dân mới.');
  };

  const handleDelete = async (r: Resident) => {
    const ok = await confirm({
      title: 'Xóa hồ sơ cư dân?',
      message: `Hồ sơ của ${r.name} sẽ bị xóa vĩnh viễn khỏi hệ thống.`,
      confirmText: 'Xóa hồ sơ',
      danger: true,
    });
    if (!ok) return;
    try {
      await residentsApi.remove(r.id);
      setResidents(prev => prev.filter(x => x.id !== r.id));
      setReadiness(prev => prev.filter(x => x.residentId !== r.id));
      toast('Đã xóa cư dân.');
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    }
  };

  const handleRegisterTemporaryResidence = async (moveInDate: string) => {
    if (!selectedForResidence) return;
    setRegisteringResidence(true);
    try {
      const result = await residentsApi.registerTemporaryResidence(selectedForResidence.residentId, moveInDate);
      setReadiness(prev => prev.map(item => item.residentId === selectedForResidence.residentId
        ? { ...item, registered: true, householdId: result.householdId }
        : item));
      setSelectedForResidence(null);
      toast(result.message);
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    } finally {
      setRegisteringResidence(false);
    }
  };

  const handleNotifyIncompleteProfile = async (item: TemporaryResidenceReadiness) => {
    if (item.profileComplete || item.registered || notifyingResidentId) return;
    setNotifyingResidentId(item.residentId);
    try {
      await managerApi.createNotification({
        audience: 'PERSONAL',
        ...(item.userId ? { userId: item.userId } : { apartmentCode: item.apartment }),
        title: 'Vui lòng bổ sung hồ sơ cư trú',
        content: `Hồ sơ cư trú tại Tòa ${item.block} · Căn ${item.apartment} đang thiếu: ${item.missingFields.join(', ')}. Vui lòng cập nhật thông tin trên ứng dụng để ban quản lý hoàn tất đăng ký tạm trú.`,
        type: 'PROFILE_COMPLETION',
      });
      setNotifiedResidentIds(previous => new Set(previous).add(item.residentId));
      toast(item.userId
        ? 'Đã gửi thông báo trực tiếp đến tài khoản cư dân.'
        : 'Đã gửi thông báo theo căn hộ vì hồ sơ chưa liên kết tài khoản.');
    } catch (err) {
      toast(doiLoi(err), 'Lỗi');
    } finally {
      setNotifyingResidentId(null);
    }
  };

  const filtered = residents.filter(r => {
    return (
      (r.name.toLowerCase().includes(search.toLowerCase()) || r.apartment.toLowerCase().includes(search.toLowerCase()) || r.phone.includes(search)) &&
      (viewTab === 'ALL' ? true : r.status === viewTab) &&
      (blockFilter ? r.block === blockFilter : true)
    );
  });

  const availableBlocks = Array.from(new Set(residents.map(r => r.block))).filter(Boolean).sort();
  const counts = {
    COMPLETE: readiness.filter(item => item.profileComplete).length,
    MISSING: readiness.filter(item => !item.profileComplete).length,
    REGISTERED: readiness.filter(item => item.registered).length,
  };
  const filteredReadiness = readiness.filter(item => {
    const resident = residents.find(r => r.id === item.residentId);
    const matchesSearch = item.residentName.toLowerCase().includes(search.toLowerCase())
      || item.apartment.toLowerCase().includes(search.toLowerCase());
    const matchesBlock = blockFilter ? item.block === blockFilter : true;
    const matchesStatus = viewTab === 'ALL' || resident?.status === viewTab;
    const matchesResidency = residenceFilter === 'ALL'
      || (residenceFilter === 'COMPLETE' && item.profileComplete && !item.registered)
      || (residenceFilter === 'MISSING' && !item.profileComplete)
      || (residenceFilter === 'REGISTERED' && item.registered);
    return matchesSearch && matchesBlock && matchesStatus && matchesResidency;
  });

  const openCreate = () => { setSelected(null); setModal('create'); };

  return (
    <Screen onRefresh={() => void load()} refreshing={loading && residents.length > 0}>
      {modal === 'create' && <ResidentFormModal onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'edit' && selected && <ResidentFormModal resident={selected} onClose={() => setModal(null)} onSave={handleSave} />}
      {modal === 'import' && (
        <ExcelImportModal title="Nhập cư dân từ Excel"
          importPath="/residence/residents/import" templatePath="/residence/residents/import-template.xlsx" templateFileName="mau-nhap-cu-dan.xlsx"
          description="Khớp theo Số CCCD (nếu có), sau đó theo Họ tên + Mã căn hộ: đã có thì cập nhật, chưa có thì tạo mới. Ngày ghi dd/MM/yyyy."
          onClose={() => setModal(null)} onDone={() => void load()} />
      )}
      {selectedForResidence && (
        <TemporaryResidenceModal
          resident={selectedForResidence}
          onClose={() => { if (!registeringResidence) setSelectedForResidence(null); }}
          onSubmit={handleRegisterTemporaryResidence}
          saving={registeringResidence}
        />
      )}

      {/* Không cần kiểm tra vai trò ở nút tạo: route chỉ cho ADMIN và MANAGER vào,
          mà cả hai đều có quyền ghi (xem auth/permissions.ts). */}
      <Text style={text.muted}>Hồ sơ cư dân theo tòa, căn hộ và tình trạng đăng ký tạm trú.</Text>
      <Button title="Tạo hồ sơ mới" icon="add" onPress={openCreate} />
      <View style={s.row}>
        <Button title="Xuất Excel" variant="secondary" icon="download-outline" style={{ flex: 1 }}
          loading={exporting} onPress={() => void xuatExcel()} />
        <Button title="Nhập Excel" variant="secondary" icon="cloud-upload-outline" style={{ flex: 1 }}
          onPress={() => setModal('import')} />
      </View>

      {/* Lọc chung cho cả khối tạm trú và danh sách cư dân */}
      <Field label="Tìm kiếm" placeholder="Tìm tên, căn hộ, số điện thoại…" value={search} onChangeText={setSearch} autoCorrect={false} />
      <Segmented value={viewTab} onChange={setViewTab} options={[
        { value: 'ALL', label: `Tất cả (${residents.length})` },
        { value: 'ACTIVE', label: `Đang cư trú (${residents.filter(r => r.status === 'ACTIVE').length})` },
        { value: 'MOVED_OUT', label: `Chuyển đi (${residents.filter(r => r.status === 'MOVED_OUT').length})` },
      ]} />
      {availableBlocks.length > 0 && (
        <ChonMot label="Tòa" value={blockFilter} onChange={setBlockFilter}
          options={[{ value: '', label: 'Tất cả các tòa' }, ...availableBlocks.map(b => ({ value: b, label: `Tòa ${b}` }))]} />
      )}

      {loiTrang && !loading ? (
        <Alert tone="danger" title="Không tải được danh sách cư dân"
          action={<Button title="Thử lại" variant="secondary" icon="refresh" onPress={() => void load()} />}>
          {loiTrang}
        </Alert>
      ) : (
        <>
          {/* Hồ sơ phục vụ đăng ký tạm trú */}
          <Panel title="Kiểm tra hồ sơ đăng ký tạm trú" icon="clipboard-outline"
            actions={<Badge tone="neutral">{readiness.length} hồ sơ</Badge>}>
            <Text style={text.muted}>
              Chỉ hồ sơ đã xác thực CCCD và đủ thông tin cư trú mới được ghi nhận vào sổ tạm trú nội bộ.
            </Text>
            <View style={s.row}>
              {READINESS_FILTERS.map(item => {
                const on = residenceFilter === item.key;
                return (
                  <Pressable key={item.key} style={[s.filterCard, on && { borderColor: item.color, backgroundColor: colors.primaryLight }]}
                    onPress={() => setResidenceFilter(on ? 'ALL' : item.key)}>
                    <Text style={[text.muted, { fontSize: 12 }]}>{item.label}</Text>
                    <Text style={[s.filterValue, { color: item.color }]}>{counts[item.key]}</Text>
                  </Pressable>
                );
              })}
            </View>

            {loading ? (
              <LoadingState />
            ) : filteredReadiness.length === 0 ? (
              <EmptyState icon="clipboard-outline" title="Không có hồ sơ phù hợp" description="Không có hồ sơ phù hợp với bộ lọc hiện tại. Thử bỏ bớt bộ lọc phía trên." />
            ) : (
              filteredReadiness.map((item, i) => {
                const notifying = notifyingResidentId === item.residentId;
                const canRegister = item.profileComplete && !item.registered;
                return (
                  <View key={item.residentId} style={[s.readyRow, i > 0 && s.divider]}>
                    <View style={s.rowCenter}>
                      <Text style={text.strong}>{item.residentName}</Text>
                      {item.registered && <Badge tone="success">Đã ghi nhận</Badge>}
                    </View>
                    <Text style={text.muted}>Tòa {item.block} · Căn {item.apartment}</Text>
                    {!item.profileComplete && <Text style={{ fontSize: 13, color: colors.warning }}>Thiếu: {item.missingFields.join(' · ')}</Text>}
                    {canRegister && <Text style={{ fontSize: 13, color: colors.success }}>Đã đủ thông tin để đăng ký.</Text>}
                    <View style={s.row}>
                      {!item.profileComplete && !item.registered && (
                        <Button
                          title={notifying ? 'Đang gửi...' : notifiedResidentIds.has(item.residentId) ? 'Gửi lại nhắc' : 'Thông báo bổ sung'}
                          variant="secondary" icon="send-outline" style={{ flex: 1 }}
                          loading={notifying} disabled={!!notifyingResidentId}
                          onPress={() => void handleNotifyIncompleteProfile(item)}
                        />
                      )}
                      <Button
                        title={item.registered ? 'Đã đăng ký' : item.profileComplete ? 'Đăng ký tạm trú' : 'Chưa đủ hồ sơ'}
                        variant={canRegister ? 'primary' : 'secondary'}
                        icon={item.registered ? 'checkmark-circle-outline' : item.profileComplete ? 'clipboard-outline' : undefined}
                        style={{ flex: 1 }}
                        disabled={!canRegister}
                        onPress={() => setSelectedForResidence(item)}
                      />
                    </View>
                  </View>
                );
              })
            )}
          </Panel>

          {/* Danh sách cư dân */}
          <Text style={text.muted}>{filtered.length} cư dân</Text>
          {loading ? (
            <Panel><LoadingState label="Đang tải danh sách cư dân…" /></Panel>
          ) : filtered.length === 0 ? (
            <Panel>
              {residents.length === 0
                ? <EmptyState icon="people-outline" title="Chưa có cư dân" description="Tạo hồ sơ cư dân đầu tiên để bắt đầu quản lý danh bạ." action={<Button title="Tạo hồ sơ mới" icon="add" onPress={openCreate} />} />
                : <EmptyState icon="people-outline" title="Không tìm thấy cư dân" description="Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc." />}
            </Panel>
          ) : (
            filtered.map(r => (
              <Panel key={r.id}>
                <View style={s.rowCenter}>
                  {r.avatar
                    ? <View style={s.avatar}><AnhXacThuc src={r.avatar} style={s.avatarImg} /></View>
                    : <View style={s.avatar}><Text style={s.avatarChu}>{r.name.charAt(0)}</Text></View>}
                  <View style={{ flex: 1 }}>
                    <Text style={text.strong} numberOfLines={1}>{r.name}</Text>
                    <Text style={text.muted}>{r.gender === 'FEMALE' ? 'Nữ' : 'Nam'} · Căn {r.apartment} · Tòa {r.block}</Text>
                  </View>
                  {r.status === 'ACTIVE' ? <Badge tone="success">Đang cư trú</Badge> : <Badge tone="neutral">Chuyển đi</Badge>}
                </View>
                <View style={{ gap: 2 }}>
                  <Text style={text.body}>{r.phone}{r.email ? ` · ${r.email}` : ''}</Text>
                  <Text style={text.muted}>
                    CCCD {r.idCard} ·{' '}
                    <Text style={r.verificationStatus === 'VERIFIED' ? { color: colors.success } : undefined}>
                      {r.verificationStatus === 'VERIFIED' ? 'Đã xác thực' : r.verificationStatus === 'NOT_VERIFIED' ? 'Chưa xác thực' : 'Đang xử lý'}
                    </Text>
                  </Text>
                  <Text style={text.muted}>Ngày vào: {r.joinDate}</Text>
                </View>
                <View style={s.row}>
                  <Button title="Sửa" variant="secondary" icon="create-outline" style={{ flex: 1 }}
                    onPress={() => { setSelected(r); setModal('edit'); }} />
                  <Button title="Xóa" variant="danger" icon="trash-outline" style={{ flex: 1 }}
                    onPress={() => void handleDelete(r)} />
                </View>
              </Panel>
            ))
          )}
        </>
      )}
    </Screen>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', gap: space.sm },
  rowCenter: { flexDirection: 'row', alignItems: 'center', gap: space.sm, flexWrap: 'wrap' },
  filterCard: { flex: 1, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.sm, gap: 2, backgroundColor: colors.surface },
  filterValue: { fontSize: 20, fontWeight: '700' },
  readyRow: { gap: 4, paddingVertical: space.sm },
  divider: { borderTopWidth: 1, borderTopColor: colors.border },
  avatar: { width: 40, height: 40, borderRadius: 20, backgroundColor: colors.primaryLight, alignItems: 'center', justifyContent: 'center', overflow: 'hidden' },
  avatarImg: { width: 40, height: 40 },
  avatarChu: { color: colors.primary, fontWeight: '700', fontSize: 16 },
});
