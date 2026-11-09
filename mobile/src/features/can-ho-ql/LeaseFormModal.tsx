import { useState } from 'react';
import { Text } from 'react-native';
import { ApiError } from '../../api/client';
import type { Apartment } from '../../api/apartments';
import type { Resident } from '../../api/residents';
import { leasesApi, type Lease, type LeaseInput } from '../../api/leases';
import { Alert, Button, Field, HopThoai, text } from '../../ui';
import { ChonCoTim } from './ChonCoTim';
import { doiLoi, homNay, ngayHopLe, ngayVN, vnd } from './leaseShared';

/** 409 khi tạo/sửa = căn hộ đã có hợp đồng đang hiệu lực chồng thời gian. */
function loiLuu(err: unknown, apartmentCode: string): string {
  if (err instanceof ApiError && err.status === 409) {
    return `Căn hộ ${apartmentCode} đã có hợp đồng đang hiệu lực trùng khoảng thời gian này. Hãy chấm dứt hợp đồng cũ hoặc chọn thời hạn khác.`;
  }
  return doiLoi(err);
}

type FormState = {
  apartmentCode: string;
  tenantResidentId: string;
  tenantName: string;
  tenantPhone: string;
  startDate: string;
  endDate: string;
  monthlyRent: string;
  deposit: string;
  note: string;
};

export function LeaseFormModal({ lease, apartments, residents, onClose, onSaved }: {
  lease?: Lease;
  apartments: Apartment[];
  residents: Resident[];
  onClose: () => void;
  onSaved: (l: Lease, created: boolean) => void;
}) {
  const isEdit = !!lease;
  const [form, setForm] = useState<FormState>({
    apartmentCode: lease?.apartmentCode ?? '',
    tenantResidentId: lease?.tenantResidentId ?? '',
    tenantName: lease?.tenantName ?? '',
    tenantPhone: lease?.tenantPhone ?? '',
    startDate: lease?.startDate ?? homNay(),
    endDate: lease?.endDate ?? '',
    monthlyRent: lease ? String(lease.monthlyRent) : '',
    deposit: lease ? String(lease.deposit) : '',
    note: lease?.note ?? '',
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const set = <K extends keyof FormState>(k: K, v: FormState[K]) => setForm(f => ({ ...f, [k]: v }));

  // Cư dân của căn đã chọn lên đầu; chưa chọn căn thì hiện tất cả cư dân đang ở.
  const residentOptions = residents
    .filter(r => r.status === 'ACTIVE' || r.id === form.tenantResidentId)
    .filter(r => !form.apartmentCode || r.apartment === form.apartmentCode || r.id === form.tenantResidentId);

  const chonCuDan = (id: string) => {
    const r = residents.find(x => x.id === id);
    setForm(f => ({
      ...f,
      tenantResidentId: id,
      ...(r && { tenantName: r.name, tenantPhone: r.phone }),
    }));
  };

  const rent = Number(form.monthlyRent);
  const deposit = form.deposit === '' ? 0 : Number(form.deposit);

  const submit = async () => {
    if (!form.apartmentCode) { setError('Vui lòng chọn căn hộ.'); return; }
    if (!form.tenantName.trim()) { setError('Vui lòng nhập tên bên thuê.'); return; }
    // Thay `required` + ô ngày của web: ô chữ YYYY-MM-DD phải là ngày có thật.
    if (!ngayHopLe(form.startDate)) { setError('Ngày bắt đầu không hợp lệ (YYYY-MM-DD).'); return; }
    if (!form.endDate || !ngayHopLe(form.endDate) || form.endDate < form.startDate) { setError('Ngày kết thúc phải từ ngày bắt đầu trở đi.'); return; }
    if (form.monthlyRent === '' || !Number.isFinite(rent) || rent < 0) { setError('Tiền thuê/tháng không hợp lệ.'); return; }
    if (!Number.isFinite(deposit) || deposit < 0) { setError('Tiền cọc không hợp lệ.'); return; }
    const input: LeaseInput = {
      apartmentCode: form.apartmentCode,
      tenantResidentId: form.tenantResidentId || null,
      tenantName: form.tenantName.trim(),
      tenantPhone: form.tenantPhone.trim() || null,
      startDate: form.startDate,
      endDate: form.endDate,
      monthlyRent: Math.round(rent),
      deposit: Math.round(deposit),
      note: form.note.trim() || null,
    };
    setSaving(true);
    setError('');
    try {
      const saved = isEdit ? await leasesApi.update(lease!.id, input) : await leasesApi.create(input);
      onSaved(saved, !isEdit);
      onClose();
    } catch (err) { setError(loiLuu(err, form.apartmentCode)); }
    finally { setSaving(false); }
  };

  const footer = <>
    <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
    <Button title={saving ? 'Đang lưu…' : isEdit ? 'Lưu thay đổi' : 'Tạo hợp đồng'} icon="save-outline"
      loading={saving} onPress={() => void submit()} style={{ flex: 1 }} />
  </>;

  return (
    <HopThoai title={isEdit ? `Sửa hợp đồng căn ${lease!.apartmentCode}` : 'Tạo hợp đồng thuê'} onClose={onClose} footer={footer}>
      <ChonCoTim label="Căn hộ *" value={form.apartmentCode} onChange={v => set('apartmentCode', v)}
        options={apartments.map(a => ({ value: a.number, label: `${a.number} · Tòa ${a.block}` }))} />
      <ChonCoTim label="Liên kết cư dân" value={form.tenantResidentId} onChange={chonCuDan}
        hint="Tùy chọn — chọn để tự điền tên và số điện thoại."
        options={[{ value: '', label: 'Không liên kết' }, ...residentOptions.map(r => ({ value: r.id, label: `${r.name} · Căn ${r.apartment}` }))]} />
      <Field label="Tên bên thuê *" maxLength={120} value={form.tenantName} onChangeText={v => set('tenantName', v)} />
      <Field label="Số điện thoại" keyboardType="phone-pad" maxLength={20} placeholder="09xxxxxxxx"
        value={form.tenantPhone} onChangeText={v => set('tenantPhone', v)} />
      <Field label="Ngày bắt đầu *" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
        value={form.startDate} onChangeText={v => set('startDate', v)} />
      <Field label="Ngày kết thúc *" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
        value={form.endDate} onChangeText={v => set('endDate', v)} />
      <Field label="Tiền thuê/tháng (VND) *" keyboardType="number-pad" value={form.monthlyRent}
        onChangeText={v => set('monthlyRent', v)} hint={form.monthlyRent && Number.isFinite(rent) ? vnd(rent) : undefined} />
      <Field label="Tiền cọc (VND)" keyboardType="number-pad" placeholder="0" value={form.deposit}
        onChangeText={v => set('deposit', v)} hint={form.deposit && Number.isFinite(deposit) ? vnd(deposit) : undefined} />
      <Field label="Ghi chú" multiline value={form.note} onChangeText={v => set('note', v)} />
      {error ? <Alert tone="danger">{error}</Alert> : null}
    </HopThoai>
  );
}

export function LeaseTerminateModal({ lease, onClose, onDone }: { lease: Lease; onClose: () => void; onDone: (l: Lease) => void }) {
  const [date, setDate] = useState(homNay());
  const [note, setNote] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const submit = async () => {
    if (!date || !note.trim()) return;
    // Thay `min={lease.startDate}` của ô ngày web.
    if (!ngayHopLe(date) || date < lease.startDate) { setError(`Ngày chấm dứt phải là ngày hợp lệ (YYYY-MM-DD), từ ${ngayVN(lease.startDate)} trở đi.`); return; }
    setSaving(true);
    setError('');
    try {
      onDone(await leasesApi.terminate(lease.id, date, note.trim()));
      onClose();
    } catch (err) { setError(doiLoi(err)); }
    finally { setSaving(false); }
  };

  return (
    <HopThoai title="Chấm dứt hợp đồng" onClose={onClose} footer={<>
      <Button title="Hủy" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
      <Button title={saving ? 'Đang lưu…' : 'Chấm dứt'} variant="danger" icon="stop-circle-outline" loading={saving}
        disabled={!note.trim() || !date} onPress={() => void submit()} style={{ flex: 1 }} />
    </>}>
      <Text style={text.body}>
        Hợp đồng căn <Text style={text.strong}>{lease.apartmentCode}</Text> của <Text style={text.strong}>{lease.tenantName}</Text> ({ngayVN(lease.startDate)} – {ngayVN(lease.endDate)}).
      </Text>
      <Field label="Ngày chấm dứt *" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10}
        value={date} onChangeText={setDate} />
      <Field label="Lý do *" multiline value={note} onChangeText={setNote} />
      {error ? <Alert tone="danger">{error}</Alert> : null}
    </HopThoai>
  );
}
