import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { invoicesApi, type GenerateResult, type Invoice } from '../../api/invoices';
import { apartmentsApi, type Apartment } from '../../api/apartments';
import { Alert, Button, ChonMot, Field, HopThoai, colors, radius, space, text } from '../../ui';
import { currentMonth, doiLoi, monthToPeriod } from './billingShared';

/**
 * Tạo hàng loạt. Bộ lọc tòa/tầng/trạng thái áp ở ĐÂY chứ không gửi xuống backend: khung xem
 * trước chính là danh sách mã căn được gửi đi — không thể lệch giữa cái nhìn thấy và cái xảy ra.
 */
export function BulkGenerateModal({ daCo, onClose, onDone }: {
  daCo: Invoice[];
  onClose: () => void;
  onDone: (r: GenerateResult) => void;
}) {
  const [canHo, setCanHo] = useState<Apartment[]>([]);
  const [napLoi, setNapLoi] = useState('');
  const [month, setMonth] = useState(currentMonth());
  /** Hạn mặc định bám theo KỲ chứ không theo hôm nay; `hanTuSua` để lần tự chỉnh không bị ghi đè. */
  const hanTheoKy = (mmYyyy: string) => {
    const m = /^(\d{2})\/(\d{4})$/.exec(mmYyyy.trim());
    if (!m) return new Date(Date.now() + 15 * 86400000).toISOString().split('T')[0];
    return `${m[2]}-${m[1]}-25`;
  };
  const [dueDate, setDueDate] = useState(() => hanTheoKy(currentMonth()));
  const [hanTuSua, setHanTuSua] = useState(false);
  const [toa, setToa] = useState('');
  const [tang, setTang] = useState('');
  const [trangThai, setTrangThai] = useState('OCCUPIED');
  const [dangChay, setDangChay] = useState(false);
  const [loi, setLoi] = useState('');

  useEffect(() => {
    let huy = false;
    apartmentsApi.list()
      .then(ds => { if (!huy) setCanHo([...ds].sort((a, b) => a.number.localeCompare(b.number))); })
      .catch(e => { if (!huy) setNapLoi(doiLoi(e)); });
    return () => { huy = true; };
  }, []);

  const dsToa = [...new Set(canHo.map(a => a.block))].sort();
  const dsTang = [...new Set(canHo.map(a => a.floor))].sort((a, b) => a - b);
  const period = monthToPeriod(month);

  const khop = canHo.filter(a =>
    (!toa || a.block === toa) && (!tang || String(a.floor) === tang) && (!trangThai || a.status === trangThai));
  const daCoKy = new Set(daCo.filter(i => i.period === period).map(i => i.apartment));
  const seTao = khop.filter(a => a.monthlyFee > 0 && !daCoKy.has(a.number));
  const boQuaDaCo = khop.filter(a => daCoKy.has(a.number));
  const boQuaKhongPhi = khop.filter(a => a.monthlyFee <= 0 && !daCoKy.has(a.number));
  const tong = seTao.reduce((s, a) => s + a.monthlyFee * 1000, 0);

  const chay = async () => {
    setDangChay(true); setLoi('');
    try {
      onDone(await invoicesApi.generate(period, dueDate, seTao.map(a => a.number)));
      onClose();
    } catch (e) { setLoi(doiLoi(e)); } finally { setDangChay(false); }
  };

  const footer = <>
    <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
    <Button title={dangChay ? 'Đang tạo…' : `Tạo ${seTao.length} hóa đơn`} icon="save-outline"
      loading={dangChay} disabled={!seTao.length} onPress={() => void chay()} style={{ flex: 1 }} />
  </>;

  return (
    <HopThoai title="Tạo hóa đơn hàng loạt" onClose={onClose} footer={napLoi ? undefined : footer}>
      {napLoi ? <Alert tone="danger">{napLoi}</Alert> : (
        <>
          <Field label="Kỳ (MM/YYYY) *" value={month} placeholder="10/2026"
            onChangeText={v => { setMonth(v); if (!hanTuSua) setDueDate(hanTheoKy(v)); }} />
          <Field label="Hạn thanh toán (YYYY-MM-DD) *" value={dueDate}
            onChangeText={v => { setDueDate(v); setHanTuSua(true); }} />

          <ChonMot label="Tòa" value={toa} onChange={setToa}
            options={[{ value: '', label: 'Tất cả' }, ...dsToa.map(b => ({ value: b, label: b }))]} />
          <ChonMot label="Tầng" value={tang} onChange={setTang}
            options={[{ value: '', label: 'Tất cả' }, ...dsTang.map(f => ({ value: String(f), label: `Tầng ${f}` }))]} />
          <ChonMot label="Trạng thái" value={trangThai} onChange={setTrangThai}
            options={[{ value: 'OCCUPIED', label: 'Đang ở' }, { value: 'VACANT', label: 'Trống' },
              { value: 'MAINTENANCE', label: 'Bảo trì' }, { value: '', label: 'Tất cả' }]} />

          <View style={s.preview}>
            <View style={s.head}>
              <Text style={text.strong}>{canHo.length ? `Sẽ tạo ${seTao.length} hóa đơn` : 'Đang tải danh mục…'}</Text>
              {!!seTao.length && <Text style={text.body}>{tong.toLocaleString('vi-VN')} đ</Text>}
            </View>
            {seTao.map(a => (
              <View key={a.id} style={s.row}>
                <Text style={text.strong}>{a.number}</Text>
                <Text style={[text.muted, { flex: 1 }]} numberOfLines={1}>{a.residentName ?? 'chưa có cư dân'}</Text>
                <Text style={text.body}>{(a.monthlyFee * 1000).toLocaleString('vi-VN')} đ</Text>
              </View>
            ))}
            {canHo.length > 0 && seTao.length === 0 && (
              <Text style={[text.muted, s.row]}>Không có căn nào để tạo với bộ lọc này.</Text>
            )}
            {(boQuaDaCo.length > 0 || boQuaKhongPhi.length > 0) && (
              <View style={[s.row, { flexDirection: 'column', alignItems: 'flex-start' }]}>
                {boQuaDaCo.length > 0 && <Text style={text.muted}>Bỏ qua {boQuaDaCo.length} căn đã có hóa đơn kỳ {month}: {boQuaDaCo.map(a => a.number).join(', ')}</Text>}
                {boQuaKhongPhi.length > 0 && <Text style={text.muted}>Bỏ qua {boQuaKhongPhi.length} căn chưa đặt phí quản lý: {boQuaKhongPhi.map(a => a.number).join(', ')}</Text>}
              </View>
            )}
          </View>

          {loi ? <Alert tone="danger">{loi}</Alert> : null}
        </>
      )}
    </HopThoai>
  );
}

const s = StyleSheet.create({
  preview: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md },
  head: { flexDirection: 'row', justifyContent: 'space-between', padding: space.md, backgroundColor: '#eef1f5' },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.md, paddingHorizontal: space.md, paddingVertical: 8, borderTopWidth: 1, borderColor: colors.border },
});
