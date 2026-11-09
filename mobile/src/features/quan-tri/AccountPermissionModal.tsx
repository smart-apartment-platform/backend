import { useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import type { Account } from '../../api/users';
import { permissionsApi, type MucQuyen } from '../../api/permissions';
import { ApiError } from '../../api/client';
import { DANH_MUC_QUYEN } from '../../auth/quyen';
import { Alert, Button, HopThoai, LoadingState, colors, text, toast } from '../../ui';
import { OChon } from './OChon';
import { doiLoi } from './accountUtils';

/** Chức năng cơ bản mà vai trò đã có, không phụ thuộc quyền bổ sung. */
const CHUC_NANG_CO_BAN: Record<string, string> = {
  MANAGER: 'Căn hộ, cư dân, phí & hóa đơn, yêu cầu dịch vụ, thông báo, báo cáo; xem nhật ký ra vào, cảnh báo và sự cố (chỉ xem).',
  SECURITY: 'Giám sát ra vào, mở cửa, camera, cảnh báo & sự cố, khách đến và đơn hàng, tuần tra theo ca được phân công.',
};

const TEN_VAI_TRO: Record<string, string> = { MANAGER: 'Ban quản lý', SECURITY: 'Bảo vệ', ADMIN: 'Quản trị viên', RESIDENT: 'Cư dân' };

export function PermissionModal({ account, onClose, onSaved }: {
  account: Account;
  onClose: () => void;
  onSaved: (permissions: string[]) => void;
}) {
  const [catalog, setCatalog] = useState<MucQuyen[]>([]);
  const [chon, setChon] = useState<Set<string>>(new Set());
  const [loading, setLoading] = useState(true);
  const [loiTai, setLoiTai] = useState('');
  const [saving, setSaving] = useState(false);
  const [loiLuu, setLoiLuu] = useState('');
  const [daLuu, setDaLuu] = useState(false);

  useEffect(() => {
    let huy = false;
    Promise.all([permissionsApi.catalog(), permissionsApi.ofUser(account.id)])
      .then(([ds, cua]) => {
        if (huy) return;
        setCatalog(ds);
        setChon(new Set(cua.permissions));
      })
      .catch(err => { if (!huy) setLoiTai(doiLoi(err)); })
      .finally(() => { if (!huy) setLoading(false); });
    return () => { huy = true; };
  }, [account.id]);

  const sanCo = DANH_MUC_QUYEN.filter(q => q.macDinh.includes(account.role));
  const capDuoc = catalog.filter(q => q.capCho.includes(account.role));

  const doi = (ma: string) => {
    setDaLuu(false);
    setChon(prev => {
      const next = new Set(prev);
      if (next.has(ma)) next.delete(ma); else next.add(ma);
      return next;
    });
  };

  const luu = async () => {
    setSaving(true);
    setLoiLuu('');
    try {
      // Chỉ gửi quyền cấp được cho vai trò hiện tại; mã cũ không còn hợp lệ sẽ bị bỏ.
      const gui = capDuoc.map(q => q.ma).filter(ma => chon.has(ma));
      const kq = await permissionsApi.setForUser(account.id, gui);
      setChon(new Set(kq.permissions));
      onSaved(kq.permissions);
      setDaLuu(true);
      toast('Đã lưu phân quyền.');
    } catch (err) {
      setLoiLuu(err instanceof ApiError && err.status === 400
        ? `Quyền không hợp lệ cho vai trò này: ${err.detail}`
        : doiLoi(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <HopThoai title={`Phân quyền — ${account.fullName || account.username} (${TEN_VAI_TRO[account.role] ?? account.role})`} onClose={onClose}
      footer={<>
        <Button title="Đóng" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title={saving ? 'Đang lưu...' : 'Lưu'} icon="save-outline" loading={saving} disabled={loading || !!loiTai}
          onPress={() => void luu()} style={{ flex: 1 }} />
      </>}>
      <View style={{ gap: 4 }}>
        <Text style={s.eyebrow}>Quyền sẵn có của vai trò</Text>
        {CHUC_NANG_CO_BAN[account.role] && (
          <Text style={text.muted}>Chức năng cơ bản: {CHUC_NANG_CO_BAN[account.role]}</Text>
        )}
        {sanCo.map(q => <OChon key={q.ma} checked disabled label={q.ten} moTa={q.moTa} />)}
      </View>

      <View style={{ gap: 4 }}>
        <Text style={s.eyebrow}>Quyền bổ sung</Text>
        {loading ? <LoadingState />
          : loiTai ? <Alert tone="danger" title="Không tải được quyền của tài khoản">{loiTai}</Alert>
          : capDuoc.length === 0 ? <Text style={text.muted}>Không có quyền nào cấp thêm được cho vai trò này.</Text>
          : capDuoc.map(q => <OChon key={q.ma} checked={chon.has(q.ma)} onChange={() => doi(q.ma)} label={q.ten} moTa={q.moTa} />)}
      </View>

      {loiLuu ? <Alert tone="danger">{loiLuu}</Alert> : null}
      {daLuu && <Alert tone="info">Có hiệu lực khi người dùng đăng nhập lại hoặc sau tối đa 15 phút.</Alert>}
    </HopThoai>
  );
}

const s = { eyebrow: { fontSize: 12, fontWeight: '700' as const, color: colors.textSecondary, textTransform: 'uppercase' as const } };
