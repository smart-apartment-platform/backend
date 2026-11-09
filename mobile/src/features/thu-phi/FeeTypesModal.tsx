import { useEffect, useState } from 'react';
import { StyleSheet, Switch, Text, View } from 'react-native';
import { feeTypesApi, type FeeType, type FeeTypeInput } from '../../api/feeTypes';
import { Alert, Button, EmptyState, Field, HopThoai, LoadingState, colors, radius, space, text, toast } from '../../ui';
import { doiLoi } from './billingShared';

/** Bản nháp một dòng: đơn giá giữ dạng chuỗi để ô nhập trống được trong lúc gõ. */
type Nhap = { name: string; unit: string; unitPrice: string; active: boolean };

const thanhNhap = (f: FeeType): Nhap =>
  ({ name: f.name, unit: f.unit, unitPrice: String(f.unitPrice), active: f.active !== false });

/** Lỗi nhập của một dòng (khớp ràng buộc backend), rỗng = hợp lệ. */
function kiemTra(n: Nhap): string {
  if (!n.name.trim()) return 'Tên không được trống';
  if (n.name.trim().length > 100) return 'Tên tối đa 100 ký tự';
  if (!n.unit.trim()) return 'Đơn vị không được trống';
  if (n.unit.trim().length > 20) return 'Đơn vị tối đa 20 ký tự';
  if (!/^\d+$/.test(n.unitPrice.trim())) return 'Đơn giá là số nguyên ≥ 0';
  return '';
}

/**
 * Đơn giá loại phí (PUT /billing/fee-types/{code}). Sửa và lưu TỪNG dòng: mỗi loại phí là một
 * bản ghi độc lập. Đơn giá mới chỉ áp cho hóa đơn tạo sau.
 */
export function FeeTypesModal({ onClose }: { onClose: () => void }) {
  const [ds, setDs] = useState<FeeType[] | null>(null);
  const [nhap, setNhap] = useState<Record<string, Nhap>>({});
  const [napLoi, setNapLoi] = useState('');
  const [dangLuu, setDangLuu] = useState<string | null>(null);
  const [loiDong, setLoiDong] = useState<Record<string, string>>({});

  useEffect(() => {
    let huy = false;
    feeTypesApi.list()
      .then(r => {
        if (huy) return;
        setDs(r);
        setNhap(Object.fromEntries(r.map(f => [f.code, thanhNhap(f)])));
      })
      .catch(e => { if (!huy) setNapLoi(doiLoi(e)); });
    return () => { huy = true; };
  }, []);

  const doi = (code: string, patch: Partial<Nhap>) => {
    setNhap(cur => ({ ...cur, [code]: { ...cur[code], ...patch } }));
    setLoiDong(cur => ({ ...cur, [code]: '' }));
  };

  const daSua = (f: FeeType) => {
    const n = nhap[f.code];
    if (!n) return false;
    const goc = thanhNhap(f);
    return n.name !== goc.name || n.unit !== goc.unit || n.unitPrice.trim() !== goc.unitPrice || n.active !== goc.active;
  };

  const luu = async (f: FeeType) => {
    const n = nhap[f.code];
    const loi = kiemTra(n);
    if (loi) { setLoiDong(cur => ({ ...cur, [f.code]: loi })); return; }
    const input: FeeTypeInput = { name: n.name.trim(), unit: n.unit.trim(), unitPrice: Number(n.unitPrice.trim()), active: n.active };
    setDangLuu(f.code);
    try {
      const moi = await feeTypesApi.update(f.code, input);
      setDs(cur => cur?.map(x => x.code === f.code ? moi : x) ?? cur);
      setNhap(cur => ({ ...cur, [f.code]: thanhNhap(moi) }));
      toast(`Đã cập nhật "${moi.name}".`);
    } catch (e) {
      setLoiDong(cur => ({ ...cur, [f.code]: doiLoi(e) }));
    } finally { setDangLuu(null); }
  };

  const noiDung = () => {
    if (napLoi) return <Alert tone="danger" title="Không tải được danh mục loại phí">{napLoi}</Alert>;
    if (!ds) return <LoadingState />;
    if (!ds.length) return <EmptyState icon="pricetags-outline" title="Chưa có loại phí nào" />;
    return ds.map(f => {
      const n = nhap[f.code];
      if (!n) return null;
      return (
        <View key={f.code} style={s.card}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.sm }}>
            <Text style={[text.strong, { flex: 1, fontFamily: 'Menlo' }]}>{f.code}</Text>
            <Text style={text.muted}>Đang dùng</Text>
            <Switch value={n.active} onValueChange={v => doi(f.code, { active: v })} />
          </View>
          <Field label="Tên loại phí" maxLength={100} value={n.name} onChangeText={v => doi(f.code, { name: v })}
            error={loiDong[f.code] || undefined} />
          <View style={{ flexDirection: 'row', gap: space.sm }}>
            <View style={{ flex: 1 }}>
              <Field label="Đơn vị" maxLength={20} value={n.unit} onChangeText={v => doi(f.code, { unit: v })} />
            </View>
            <View style={{ flex: 1 }}>
              <Field label="Đơn giá (đ)" keyboardType="number-pad" value={n.unitPrice}
                onChangeText={v => doi(f.code, { unitPrice: v })} />
            </View>
          </View>
          <Button title="Lưu" icon="save-outline" loading={dangLuu === f.code}
            disabled={!daSua(f) || dangLuu !== null} onPress={() => void luu(f)} />
        </View>
      );
    });
  };

  return (
    <HopThoai title="Đơn giá loại phí" onClose={onClose}
      footer={<Button title="Đóng" variant="secondary" onPress={onClose} style={{ flex: 1 }} />}>
      <Text style={text.muted}>
        Đơn giá áp dụng cho hóa đơn tạo sau khi lưu; hóa đơn đã phát hành giữ nguyên số tiền.
        Điện, nước tính theo chỉ số × đơn giá. Tắt "Đang dùng" để ẩn loại phí khỏi form hóa đơn.
      </Text>
      {noiDung()}
    </HopThoai>
  );
}

const s = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.md, gap: space.sm },
});
