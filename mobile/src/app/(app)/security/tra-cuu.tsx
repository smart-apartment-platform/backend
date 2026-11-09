import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { router } from 'expo-router';
import { Ionicons } from '@expo/vector-icons';
import { accessApi, type AccessEvent, type SecurityResident, type SecurityVehicle, type VerifyAccessInput } from '../../../api/access';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen, Segmented, colors, radius, space, text } from '../../../ui';
import { Verdict } from '../../../features/bao-ve/Verdict';
import { errorText, notify, useBaoVe } from '../../../features/bao-ve/shared';

const initialVerify: VerifyAccessInput = { subjectType: 'RESIDENT', subjectName: '', identifier: '', apartmentCode: '', accessMethod: 'MANUAL', direction: 'IN', decision: 'ALLOWED', note: '' };

type LookupType = 'RESIDENT' | 'VEHICLE';
type LookupItem = {
  type: LookupType;
  id: string;
  name: string;
  identifier: string;
  apartmentCode: string;
  status: string;
  secondary: string;
  valid: boolean;
  validityLabel: string;
};

export default function TraCuuTab() {
  const { lamMoi, chiXem, banner } = useBaoVe('tra-cuu');
  const [verifyForm, setVerifyForm] = useState(initialVerify);
  const [saving, setSaving] = useState(false);
  const [lookupType, setLookupType] = useState<LookupType>('RESIDENT');
  const [lookupQuery, setLookupQuery] = useState('');
  const [lookupResults, setLookupResults] = useState<LookupItem[]>([]);
  const [lookupLoading, setLookupLoading] = useState(false);
  const [lookupError, setLookupError] = useState('');
  /** Kết quả của lần ghi nhận gần nhất (response của verify) — hiện khối lớn cho bảo vệ. */
  const [ketQua, setKetQua] = useState<AccessEvent | null>(null);

  async function lookup() {
    const query = lookupQuery.trim();
    if (query.length < 2) {
      setLookupError('Nhập ít nhất 2 ký tự để tra cứu.');
      setLookupResults([]);
      return;
    }
    setLookupLoading(true); setLookupError('');
    try {
      if (lookupType === 'RESIDENT') {
        const residents = await accessApi.residents(query);
        setLookupResults(residents.map((resident: SecurityResident) => ({
          type: 'RESIDENT', id: resident.id, name: resident.fullName, identifier: resident.idCard,
          apartmentCode: resident.apartmentCode, status: resident.status,
          secondary: `${resident.block} · CCCD ${resident.idCard}`,
          valid: resident.status === 'ACTIVE', validityLabel: resident.status === 'ACTIVE' ? 'Hợp lệ' : 'Đã chuyển đi',
        })));
      } else {
        const vehicles = await accessApi.vehicles(query);
        setLookupResults(vehicles.map((vehicle: SecurityVehicle) => ({
          type: 'VEHICLE', id: vehicle.id, name: vehicle.ownerName, identifier: vehicle.licensePlate,
          apartmentCode: vehicle.apartmentCode, status: vehicle.status,
          secondary: `${vehicle.brand || vehicle.vehicleType} · ${vehicle.color || 'Chưa có màu'} · Biển ${vehicle.licensePlateColor === 'YELLOW' ? 'vàng' : vehicle.licensePlateColor === 'BLUE' ? 'xanh' : vehicle.licensePlateColor === 'RED' ? 'đỏ' : 'trắng'}`,
          valid: vehicle.status === 'APPROVED', validityLabel: vehicle.status === 'APPROVED' ? 'Hợp lệ' : 'Chưa được duyệt',
        })));
      }
    } catch (err) {
      setLookupResults([]);
      setLookupError(errorText(err));
    } finally { setLookupLoading(false); }
  }

  function fillFromLookup(item: LookupItem) {
    const allowed = item.valid;
    setVerifyForm(current => ({
      ...current,
      subjectType: item.type,
      subjectName: item.name,
      identifier: item.identifier,
      apartmentCode: item.apartmentCode,
      accessMethod: item.type === 'RESIDENT' ? 'ID_CARD' : 'PLATE',
      decision: allowed ? 'ALLOWED' : 'DENIED',
      note: '',
    }));
    const subjectLabel = item.type === 'RESIDENT' ? 'cư dân' : 'phương tiện';
    notify(`Đã điền ${subjectLabel} vào biểu mẫu xác minh.`);
  }

  async function verify() {
    // Thay thuộc tính `required` của form web.
    if ((verifyForm.subjectType !== 'VEHICLE' && !verifyForm.subjectName.trim()) || !verifyForm.identifier.trim()
      || (verifyForm.decision === 'DENIED' && !verifyForm.note.trim())) {
      notify('Điền đủ các ô bắt buộc (*).', 'error');
      return;
    }
    setSaving(true);
    try {
      setKetQua(await accessApi.verify(verifyForm));
      setVerifyForm(initialVerify); notify('Đã ghi nhận kết quả kiểm tra ra/vào.');
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setSaving(false); }
  }

  const isAuto = verifyForm.subjectType === 'RESIDENT' || verifyForm.subjectType === 'VEHICLE';
  const sua = (p: Partial<VerifyAccessInput>) => setVerifyForm({ ...verifyForm, ...p });

  return <Screen onRefresh={lamMoi} refreshing={false}>
    {banner}
    <Panel title="Tra cứu nhanh tại chốt" icon="search-outline">
      <Text style={text.muted}>
        Tìm cư dân hoặc phương tiện bằng dữ liệu đăng ký rồi đưa thẳng vào biểu mẫu xác minh. Khách thăm quét mã ở tab{' '}
        <Text style={s.link} onPress={() => router.push('/security/khach')}>Khách thăm</Text>; hàng shipper ghi nhận ở tab{' '}
        <Text style={s.link} onPress={() => router.push('/security/giao-hang')}>Giao hàng</Text>.
      </Text>
      <Segmented value={lookupType} onChange={v => { setLookupType(v); setLookupResults([]); setLookupError(''); }}
        options={[{ value: 'RESIDENT', label: 'Cư dân' }, { value: 'VEHICLE', label: 'Phương tiện' }]} />
      <Field label="Từ khóa" value={lookupQuery} onChangeText={setLookupQuery} returnKeyType="search" onSubmitEditing={() => void lookup()}
        autoCorrect={false} placeholder={lookupType === 'RESIDENT' ? 'Họ tên, CCCD, căn hộ…' : 'Biển số, chủ xe, căn hộ…'} />
      <Button title="Tra cứu" icon="search" loading={lookupLoading} onPress={() => void lookup()} />
      {lookupError ? <Alert tone="danger">{lookupError}</Alert>
        : lookupLoading ? <LoadingState label="Đang tra cứu…" />
        : lookupResults.length > 0 ? lookupResults.map(item => <Pressable key={`${item.type}-${item.id}`} style={s.pick} onPress={() => fillFromLookup(item)}>
            <Ionicons name={item.type === 'RESIDENT' ? 'person-outline' : 'car-outline'} size={20} color={colors.primary} />
            <View style={{ flex: 1, gap: 2 }}>
              <Text style={text.strong}>{item.name}</Text>
              <Text style={text.muted}>{item.identifier} · {item.apartmentCode} · {item.secondary}</Text>
            </View>
            <Badge tone={item.valid ? 'success' : 'warning'}>{item.validityLabel}</Badge>
          </Pressable>)
        : lookupQuery.trim().length >= 2
          ? <EmptyState icon="search-outline" title="Không tìm thấy dữ liệu phù hợp" description="Kiểm tra lại chính tả, hoặc thử tìm theo căn hộ." />
          : <EmptyState icon="search-outline" title="Nhập từ khóa để tra cứu" description="Bấm vào kết quả để điền sẵn biểu mẫu xác minh bên dưới." />}
    </Panel>

    <Panel title="Ghi nhận kiểm tra tại chốt" icon="clipboard-outline">
      <Text style={text.muted}>
        Dùng cho trường hợp kiểm tra thủ công hoặc quét mã ra vào. Mã khách thăm quét ở tab{' '}
        <Text style={s.link} onPress={() => router.push('/security/khach')}>Khách thăm</Text>.
      </Text>
      {ketQua && <Verdict tone={ketQua.decision === 'ALLOWED' ? 'allow' : 'deny'}
        title={ketQua.decision === 'ALLOWED' ? (ketQua.direction === 'IN' ? 'CHO VÀO' : 'CHO RA') : 'TỪ CHỐI'}
        name={ketQua.subjectName || ketQua.identifier}
        meta={[ketQua.apartmentCode && `Căn ${ketQua.apartmentCode}`, ketQua.identifier, ketQua.note].filter(Boolean).join(' · ')} />}
      <ChonMot label="Loại đối tượng" value={verifyForm.subjectType} onChange={subjectType => sua({ subjectType })}
        options={[{ value: 'RESIDENT', label: 'Cư dân' }, { value: 'VEHICLE', label: 'Phương tiện' }, { value: 'STAFF', label: 'Nhân viên' }]} />
      <Text style={s.nhan}>Chiều</Text>
      <Segmented value={verifyForm.direction} onChange={direction => sua({ direction })} options={[{ value: 'IN', label: 'Vào' }, { value: 'OUT', label: 'Ra' }]} />
      <Field label={verifyForm.subjectType !== 'VEHICLE' ? 'Họ tên *' : 'Họ tên'} value={verifyForm.subjectName} onChangeText={subjectName => sua({ subjectName })}
        placeholder={verifyForm.subjectType === 'VEHICLE' ? 'Tự lấy từ biển số đã tra cứu' : 'Nhập họ tên cần kiểm tra'} />
      <Field label={`${verifyForm.subjectType === 'VEHICLE' ? 'Biển số xe' : verifyForm.subjectType === 'RESIDENT' ? 'Số CCCD cư dân' : 'Mã ra vào / giấy tờ'} *`}
        value={verifyForm.identifier} onChangeText={identifier => sua({ identifier })} autoCapitalize="characters" autoCorrect={false}
        placeholder={verifyForm.subjectType === 'VEHICLE' ? 'Ví dụ: 59A1-123.45' : verifyForm.subjectType === 'RESIDENT' ? 'Nhập CCCD hoặc chọn từ tra cứu' : 'Ví dụ: SRP-AB12CD34'} />
      <Field label="Căn hộ (nếu có)" value={verifyForm.apartmentCode} onChangeText={apartmentCode => sua({ apartmentCode })} autoCapitalize="characters" placeholder="Ví dụ: A-101" />
      <ChonMot label="Phương thức" value={verifyForm.accessMethod} onChange={accessMethod => sua({ accessMethod })}
        options={[{ value: 'MANUAL', label: 'Thủ công' }, { value: 'ID_CARD', label: 'CCCD' }, { value: 'PLATE', label: 'Biển số' }, { value: 'QR', label: 'QR / mã ra vào' }]} />
      {!isAuto && <>
        <Text style={s.nhan}>Kết quả</Text>
        <Segmented value={verifyForm.decision} onChange={decision => sua({ decision })} options={[{ value: 'ALLOWED', label: 'Cho phép' }, { value: 'DENIED', label: 'Từ chối' }]} />
      </>}
      {isAuto && <Alert tone="info">Hệ thống sẽ đối chiếu CCCD/biển số với dữ liệu đã đăng ký và tự quyết định cho phép hoặc từ chối.</Alert>}
      <Field label={verifyForm.decision === 'DENIED' ? 'Ghi chú *' : 'Ghi chú'} multiline value={verifyForm.note} onChangeText={note => sua({ note })} placeholder="Lý do từ chối hoặc ghi chú ca trực" />
      <Button title={saving ? 'Đang ghi nhận…' : 'Ghi nhận kết quả'} icon="clipboard" disabled={saving || chiXem} onPress={() => void verify()} />
    </Panel>
  </Screen>;
}

const s = StyleSheet.create({
  link: { color: colors.primary, fontWeight: '600' },
  nhan: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  pick: { flexDirection: 'row', alignItems: 'center', gap: space.md, padding: space.md, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md },
});
