import { useEffect, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import {
  invoicesApi, coChiSo, tienTheoChiSo, LOAI_PHI_CHI_SO,
  type Invoice, type InvoiceItemInput, type FeeType,
} from '../../api/invoices';
import { apartmentsApi, type Apartment } from '../../api/apartments';
import { TEN_LOAI_PHI } from '../../api/phiCuaToi';
import { Alert, Button, ChonMot, Field, HopThoai, colors, radius, space, text } from '../../ui';
import { currentMonth, doiLoi, formatPeriod, monthToPeriod } from './billingShared';

/** Sáu loại phí của `billing.fee_type` (V4__fee_type.sql). Mã là thứ backend nhận. */
const LUA_CHON_LOAI_PHI = Object.keys(TEN_LOAI_PHI).map(ma => ({ value: ma, label: TEN_LOAI_PHI[ma] }));

/** Ô số để trống -> undefined (khác 0). */
const soHoacTrong = (v: string) => (v.trim() === '' ? undefined : Number(v.replace(',', '.')));

/** Bỏ dấu tiếng Việt khi so khớp để gõ "ha" vẫn ra "Phạm Thu Hà". */
const boDau = (v: string) =>
  v.normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/g, 'd').replace(/Đ/g, 'D').toLowerCase();

export function InvoiceFormModal({ inv, onClose, onSave }: { inv?: Invoice; onClose: () => void; onSave: (i: Invoice) => void }) {
  const isEdit = !!inv;
  // Backend chỉ cho sửa dueDate/items khi hóa đơn còn UNPAID (chặn 409 nếu không).
  const canEditFull = !isEdit || inv!.status === 'UNPAID';

  const [form, setForm] = useState({
    apartment: inv?.apartment ?? '',
    month: inv ? formatPeriod(inv.period) : currentMonth(),
    dueDate: inv?.dueDate ?? new Date(Date.now() + 15 * 86400000).toISOString().split('T')[0],
    note: inv?.note ?? '',
  });
  /** Từng dòng khoản phí mang theo `feeTypeCode` — bắt buộc ở backend. */
  const [dongPhi, setDongPhi] = useState<InvoiceItemInput[]>(
    inv?.items.length
      ? inv.items.map(i => ({
          feeTypeCode: i.feeTypeCode, amount: i.amount,
          chiSoCu: i.chiSoCu, chiSoMoi: i.chiSoMoi, donGia: i.donGia,
        }))
      : [{ feeTypeCode: 'MANAGEMENT', amount: 0 }],
  );
  // Đơn giá gợi ý cho dòng điện/nước. Không nạp được thì vẫn nhập tay được.
  const [loaiPhi, setLoaiPhi] = useState<FeeType[]>([]);
  useEffect(() => {
    let huy = false;
    invoicesApi.feeTypes().then(ds => { if (!huy) setLoaiPhi(ds); }).catch(() => {});
    return () => { huy = true; };
  }, []);
  const giaMacDinh = (ma: string) => loaiPhi.find(f => f.code === ma)?.unitPrice ?? 0;
  const donVi = (ma: string) => loaiPhi.find(f => f.code === ma)?.unit ?? (ma === 'ELECTRIC' ? 'kWh' : 'm3');
  const [saving, setSaving] = useState(false);
  const [loi, setLoi] = useState('');

  /**
   * Danh mục căn hộ để chọn thay vì gõ tay: mã căn phải khớp CHÍNH XÁC bản ghi ở residence.
   * `canHoLoi` quay về ô gõ tay khi không nạp được danh mục.
   */
  const [danhSachCanHo, setDanhSachCanHo] = useState<Apartment[]>([]);
  const [canHoLoi, setCanHoLoi] = useState(false);
  const [tuKhoaCanHo, setTuKhoaCanHo] = useState(inv?.apartment ?? '');
  const [moCanHo, setMoCanHo] = useState(false);
  useEffect(() => {
    let huy = false;
    apartmentsApi.list()
      .then(ds => { if (!huy) setDanhSachCanHo([...ds].sort((a, b) => a.number.localeCompare(b.number))); })
      .catch(() => { if (!huy) setCanHoLoi(true); });
    return () => { huy = true; };
  }, []);

  // Lọc theo cả mã căn VÀ tên cư dân. Gõ đúng mã đang chọn thì coi như chưa lọc.
  const tuKhoa = tuKhoaCanHo.trim() === form.apartment ? '' : boDau(tuKhoaCanHo.trim());
  const canHoLoc = tuKhoa
    ? danhSachCanHo.filter(a => boDau(`${a.number} ${a.residentName ?? ''}`).includes(tuKhoa))
    : danhSachCanHo;
  const canHoDangChon = danhSachCanHo.find(a => a.number === form.apartment);

  const set = (k: keyof typeof form, v: string) => setForm(f => ({ ...f, [k]: v }));

  const chonCanHo = (a: Apartment) => {
    set('apartment', a.number);
    setTuKhoaCanHo(a.number);
    setMoCanHo(false);
  };

  const suaDong = (idx: number, thayDoi: Partial<InvoiceItemInput>) =>
    setDongPhi(ds => ds.map((d, i) => (i === idx ? { ...d, ...thayDoi } : d)));
  const themDong = () => setDongPhi(ds => [...ds, { feeTypeCode: 'OTHER', amount: 0 }]);
  const xoaDong = (idx: number) => setDongPhi(ds => ds.filter((_, i) => i !== idx));

  const handleSubmit = async () => {
    setSaving(true);
    setLoi('');
    try {
      const dongChiSo = dongPhi.filter(coChiSo);
      if (dongChiSo.some(d => d.chiSoCu == null || d.chiSoMoi == null)) {
        setLoi('Dòng điện/nước cần nhập đủ chỉ số cũ và chỉ số mới (hoặc để trống cả hai để nhập số tiền).');
        return;
      }
      if (dongChiSo.some(d => d.chiSoMoi! < d.chiSoCu!)) {
        setLoi('Chỉ số mới phải lớn hơn hoặc bằng chỉ số cũ.');
        return;
      }
      const items: InvoiceItemInput[] = dongPhi
        .map(d => (coChiSo(d) ? d : { feeTypeCode: d.feeTypeCode, amount: Number(d.amount) || 0 }))
        .filter(d => coChiSo(d) || d.amount > 0);
      if (items.length === 0) {
        setLoi('Hóa đơn phải có ít nhất một khoản phí lớn hơn 0.');
        return;
      }
      if (!isEdit && !form.apartment) {
        setLoi('Chưa chọn căn hộ — gõ để tìm rồi chọn một căn trong danh sách.');
        return;
      }

      const result = isEdit
        ? await invoicesApi.update(inv!.id, canEditFull
            ? { dueDate: form.dueDate, note: form.note, items }
            : { note: form.note })
        : await invoicesApi.create(form.apartment, monthToPeriod(form.month), form.dueDate, items, form.note);

      onSave(result);
      onClose();
    } catch (err) {
      setLoi(doiLoi(err));   // căn hộ không tồn tại, trùng kỳ, hóa đơn không còn UNPAID...
    } finally { setSaving(false); }
  };

  const footer = <>
    <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
    <Button title={saving ? 'Đang lưu...' : isEdit ? 'Lưu thay đổi' : 'Tạo hóa đơn'} icon="save-outline"
      loading={saving} onPress={() => void handleSubmit()} style={{ flex: 1 }} />
  </>;

  return (
    <HopThoai title={isEdit ? 'Chỉnh sửa hóa đơn' : 'Tạo hóa đơn mới'} onClose={onClose} footer={footer}>
      <Text style={s.section}>THÔNG TIN CHUNG</Text>

      {canHoLoi || isEdit ? (
        <Field label="Căn hộ *" placeholder="A1-101" value={form.apartment} autoCapitalize="characters"
          onChangeText={v => set('apartment', v)} editable={!isEdit} />
      ) : (
        <View style={{ gap: 6 }}>
          <Field label="Căn hộ *" value={tuKhoaCanHo}
            placeholder={danhSachCanHo.length ? 'Gõ mã căn hoặc tên cư dân…' : 'Đang tải danh mục…'}
            hint={canHoDangChon && !moCanHo ? (canHoDangChon.residentName ?? 'Chưa có cư dân') : undefined}
            onFocus={() => setMoCanHo(true)}
            onChangeText={v => { setTuKhoaCanHo(v); set('apartment', ''); setMoCanHo(true); }} />
          {moCanHo && !!danhSachCanHo.length && (
            <ScrollView style={s.combo} nestedScrollEnabled keyboardShouldPersistTaps="handled">
              {canHoLoc.length ? canHoLoc.map(a => (
                <Pressable key={a.id} onPress={() => chonCanHo(a)}
                  style={[s.comboOption, a.number === form.apartment && { backgroundColor: colors.primaryLight }]}>
                  <Text style={text.strong}>{a.number}</Text>
                  <Text style={[text.muted, { flex: 1 }]} numberOfLines={1}>{a.residentName ?? 'chưa có cư dân'}</Text>
                </Pressable>
              )) : (
                <Text style={[text.muted, { padding: space.md }]}>Không có căn nào khớp “{tuKhoaCanHo.trim()}”</Text>
              )}
            </ScrollView>
          )}
        </View>
      )}

      <Field label="Tháng (MM/YYYY) *" placeholder="10/2023" value={form.month}
        onChangeText={v => set('month', v)} editable={!isEdit} />
      <Field label="Hạn thanh toán (YYYY-MM-DD) *" placeholder="2026-08-25" value={form.dueDate}
        onChangeText={v => set('dueDate', v)} editable={canEditFull} />

      <Text style={s.section}>
        CHI TIẾT CÁC KHOẢN PHÍ (NGHÌN VNĐ){!canEditFull && ' — chỉ sửa được khi hóa đơn còn "Chưa thanh toán"'}
      </Text>

      {dongPhi.map((d, idx) => {
        const tuTinh = coChiSo(d);
        const tien = tuTinh ? tienTheoChiSo(d, giaMacDinh(d.feeTypeCode)) : null;
        const am = d.chiSoCu != null && d.chiSoMoi != null && d.chiSoMoi < d.chiSoCu;
        return (
          <View key={idx} style={s.feeRow} pointerEvents={canEditFull ? 'auto' : 'none'}>
            <View style={{ flexDirection: 'row', alignItems: 'center' }}>
              <Text style={[text.strong, { flex: 1 }]}>Khoản phí {idx + 1}</Text>
              <Pressable onPress={() => xoaDong(idx)} disabled={!canEditFull || dongPhi.length === 1} hitSlop={8}
                accessibilityLabel={`Xóa khoản phí dòng ${idx + 1}`}
                style={{ opacity: !canEditFull || dongPhi.length === 1 ? 0.3 : 1 }}>
                <Ionicons name="trash-outline" size={20} color={colors.danger} />
              </Pressable>
            </View>
            <ChonMot label="Loại phí *" value={d.feeTypeCode} options={LUA_CHON_LOAI_PHI}
              onChange={v => suaDong(idx, { feeTypeCode: v })} />
            {tuTinh ? (
              <Field label="Số tiền (tự tính từ chỉ số × đơn giá)" editable={false}
                value={tien == null ? '—' : (tien / 1000).toLocaleString('vi-VN')} />
            ) : (
              <Field label="Số tiền" keyboardType="numeric" placeholder="0" value={String(d.amount)}
                onChangeText={v => suaDong(idx, { amount: Number(v.replace(/[^\d.]/g, '')) || 0 })} editable={canEditFull} />
            )}
            {LOAI_PHI_CHI_SO.includes(d.feeTypeCode) && (
              <>
                <View style={{ flexDirection: 'row', gap: space.sm }}>
                  <View style={{ flex: 1 }}>
                    <Field label="Chỉ số cũ" keyboardType="decimal-pad" value={d.chiSoCu != null ? String(d.chiSoCu) : ''}
                      onChangeText={v => suaDong(idx, { chiSoCu: soHoacTrong(v) })} editable={canEditFull} />
                  </View>
                  <View style={{ flex: 1 }}>
                    <Field label="Chỉ số mới" keyboardType="decimal-pad" value={d.chiSoMoi != null ? String(d.chiSoMoi) : ''}
                      onChangeText={v => suaDong(idx, { chiSoMoi: soHoacTrong(v) })} editable={canEditFull} />
                  </View>
                </View>
                <Field label={`Đơn giá (đ/${donVi(d.feeTypeCode)})`} keyboardType="numeric" value={d.donGia != null ? String(d.donGia) : ''}
                  placeholder={giaMacDinh(d.feeTypeCode) > 0 ? String(giaMacDinh(d.feeTypeCode)) : 'Nhập đơn giá'}
                  onChangeText={v => suaDong(idx, { donGia: soHoacTrong(v) })} editable={canEditFull} />
                {tuTinh && d.chiSoCu != null && d.chiSoMoi != null && (
                  <Text style={{ fontSize: 12, color: am ? colors.danger : colors.textMuted }}>
                    {am
                      ? 'Chỉ số mới nhỏ hơn chỉ số cũ'
                      : `${(d.chiSoMoi - d.chiSoCu).toLocaleString('vi-VN')} ${donVi(d.feeTypeCode)} × ${(d.donGia ?? giaMacDinh(d.feeTypeCode)).toLocaleString('vi-VN')} đ — số tiền do hệ thống tính khi lưu`}
                  </Text>
                )}
              </>
            )}
          </View>
        );
      })}
      <Button title="Thêm khoản phí" icon="add" variant="secondary" onPress={themDong} disabled={!canEditFull} />

      <Field label="Ghi chú thêm" placeholder="Nhập ghi chú cho hóa đơn này..." value={form.note}
        onChangeText={v => set('note', v)} multiline />

      {loi ? <Alert tone="danger">{loi}</Alert> : null}
    </HopThoai>
  );
}

const s = StyleSheet.create({
  section: { fontSize: 12, fontWeight: '700', color: colors.textMuted, letterSpacing: 0.5 },
  combo: { maxHeight: 240, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, backgroundColor: colors.surface },
  comboOption: { flexDirection: 'row', alignItems: 'center', gap: space.md, paddingHorizontal: space.md, paddingVertical: 10, borderBottomWidth: 1, borderColor: colors.border },
  feeRow: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, padding: space.md, gap: space.sm },
});
