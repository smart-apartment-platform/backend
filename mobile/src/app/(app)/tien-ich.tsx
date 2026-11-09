import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { residentPortalApi, type ResidentBooking, type ResidentFacility } from '../../api/residentPortal';
import { Alert, Badge, Button, EmptyState, Field, LoadingState, Panel, Screen, colors, confirm, radius, space, text, toast } from '../../ui';
import { AnhXacThuc } from '../../ui';
import { HopThoai } from '../../ui';
import { isDateText, isTimeText, todayText } from '../../features/dich-vu/ngayGio';

function dateText(value: string) {
  return new Date(`${value}T00:00:00`).toLocaleDateString('vi-VN');
}

function statusLabel(status: string) {
  return ({ PENDING: 'Chờ duyệt', CONFIRMED: 'Đã xác nhận', CANCELLED: 'Đã hủy' } as Record<string, string>)[status] ?? status;
}

const bookingTone = (s: ResidentBooking['status']) => s === 'CONFIRMED' ? 'success' : s === 'CANCELLED' ? 'neutral' : 'warning';
const hm = (t: string) => t.slice(0, 5);

/** Tiện ích cư dân — port `ResidentFacilityPage` của web. */
export default function TienIchScreen() {
  const [facilities, setFacilities] = useState<ResidentFacility[]>([]);
  const [bookings, setBookings] = useState<ResidentBooking[]>([]);
  const [selected, setSelected] = useState<ResidentFacility | null>(null);
  const [form, setForm] = useState({ date: todayText(), startTime: '', endTime: '' });
  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [formError, setFormError] = useState('');

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    Promise.all([residentPortalApi.facilities(), residentPortalApi.bookings()])
      .then(([items, history]) => { setFacilities(items); setBookings(history); })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Không thể tải tiện ích.'))
      .finally(() => setLoading(false));
  }, []);
  useEffect(() => { load(); }, [load]);

  function openBooking(facility: ResidentFacility) {
    setSelected(facility);
    setFormError('');
    setForm({ date: todayText(), startTime: facility.openTime.slice(0, 5), endTime: facility.closeTime.slice(0, 5) });
  }

  // Thay ràng buộc required/min/max của ô date/time trên web.
  function validate(f: ResidentFacility) {
    if (!isDateText(form.date)) return 'Ngày đặt chưa đúng định dạng YYYY-MM-DD.';
    if (form.date < todayText()) return 'Không thể đặt ngày đã qua.';
    if (!isTimeText(form.startTime) || !isTimeText(form.endTime)) return 'Giờ chưa đúng định dạng HH:mm.';
    const open = hm(f.openTime), close = hm(f.closeTime);
    if (form.startTime < open || form.startTime > close || form.endTime < open || form.endTime > close) return `Giờ phải nằm trong giờ hoạt động ${open}–${close}.`;
    return '';
  }

  async function submit() {
    if (!selected) return;
    const invalid = validate(selected);
    if (invalid) { setFormError(invalid); return; }
    setSaving(true);
    setFormError('');
    try {
      const created = await residentPortalApi.createBooking(selected.id, form);
      setBookings((current) => [created, ...current]);
      setSelected(null);
      toast('Đặt tiện ích thành công. Lịch đang chờ ban quản lý xác nhận.');
    } catch (reason) {
      setFormError(reason instanceof Error ? reason.message : 'Không thể đặt tiện ích.');
    } finally {
      setSaving(false);
    }
  }

  async function cancel(booking: ResidentBooking) {
    if (!(await confirm({ title: 'Hủy lịch đặt này?', message: `${booking.facility} · ${dateText(booking.date)} ${hm(booking.startTime)}–${hm(booking.endTime)}`, confirmText: 'Hủy lịch', danger: true }))) return;
    const id = booking.id;
    try {
      await residentPortalApi.cancelBooking(id);
      setBookings((current) => current.map((b) => b.id === id ? { ...b, status: 'CANCELLED' } : b));
    } catch (reason) {
      toast(reason instanceof Error ? reason.message : 'Không thể hủy lịch đặt.', 'Lỗi');
    }
  }

  if (loading && !facilities.length && !bookings.length) return <Screen><LoadingState label="Đang tải tiện ích…" /></Screen>;

  return (
    <Screen onRefresh={load} refreshing={loading}>
      <Text style={text.muted}>Xem giờ hoạt động, chọn ngày và gửi lịch đặt trực tiếp.</Text>
      {error ? <Alert tone="danger" title="Không tải được tiện ích" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={load} />}>{error}</Alert> : null}
      {facilities.length ? facilities.map((facility) => <Panel key={facility.id}>
        {facility.imageUrl ? <AnhXacThuc src={facility.imageUrl} style={s.img} /> : <View style={[s.img, s.imgEmpty]}><Ionicons name="calendar-outline" size={32} color={colors.textMuted} /></View>}
        <Text style={text.h2}>{facility.name}</Text>
        <View style={s.meta}>
          <Ionicons name="location-outline" size={14} color={colors.textMuted} /><Text style={text.muted}>{facility.location || 'Chưa cập nhật địa điểm'}</Text>
          <Ionicons name="time-outline" size={14} color={colors.textMuted} /><Text style={text.muted}>{hm(facility.openTime)}–{hm(facility.closeTime)}</Text>
        </View>
        <Text style={s.desc}>{facility.description || 'Chưa có mô tả.'}</Text>
        {facility.bookingRequired && <Button title="Đặt lịch" icon="calendar-outline" onPress={() => openBooking(facility)} />}
      </Panel>) : !error && <Panel><EmptyState icon="calendar-outline" title="Chưa có tiện ích" description="Ban quản lý chưa công bố tiện ích nào. Quay lại sau nhé." /></Panel>}

      <Panel title="Lịch sử đặt tiện ích" icon="calendar-outline">
        {bookings.length ? bookings.map((booking) => <View key={booking.id} style={s.row}>
          <View style={{ flex: 1, gap: 2 }}>
            <Text style={text.strong}>{booking.facility}</Text>
            <Text style={text.muted}>{dateText(booking.date)} · {hm(booking.startTime)}–{hm(booking.endTime)}</Text>
          </View>
          <Badge tone={bookingTone(booking.status)}>{statusLabel(booking.status)}</Badge>
          {booking.status !== 'CANCELLED' && <Button title="Hủy" variant="ghost" onPress={() => void cancel(booking)} />}
        </View>) : <EmptyState icon="calendar-outline" title="Chưa có lịch đặt tiện ích" description="Chọn một tiện ích ở trên và bấm “Đặt lịch”." />}
      </Panel>

      {selected && <HopThoai title={`Đặt lịch: ${selected.name}`} onClose={() => setSelected(null)}
        footer={<>
          <Button title="Đóng" variant="secondary" style={{ flex: 1 }} onPress={() => setSelected(null)} />
          <Button title={saving ? 'Đang gửi…' : 'Xác nhận đặt'} style={{ flex: 1 }} disabled={saving} onPress={() => void submit()} />
        </>}>
        <Field label="Ngày đặt *" value={form.date} onChangeText={(date) => setForm({ ...form, date })} placeholder="YYYY-MM-DD" hint="Định dạng YYYY-MM-DD"
          error={form.date && !isDateText(form.date) ? 'Sai định dạng, ví dụ 2026-11-03' : null} />
        <View style={s.times}>
          <View style={{ flex: 1 }}><Field label="Bắt đầu *" value={form.startTime} onChangeText={(startTime) => setForm({ ...form, startTime })} placeholder="HH:mm" keyboardType="numbers-and-punctuation"
            error={form.startTime && !isTimeText(form.startTime) ? 'Dạng HH:mm' : null} /></View>
          <View style={{ flex: 1 }}><Field label="Kết thúc *" value={form.endTime} onChangeText={(endTime) => setForm({ ...form, endTime })} placeholder="HH:mm" keyboardType="numbers-and-punctuation"
            error={form.endTime && !isTimeText(form.endTime) ? 'Dạng HH:mm' : null} /></View>
        </View>
        <Text style={text.muted}>Giờ hoạt động: {hm(selected.openTime)}–{hm(selected.closeTime)}. Không thể đặt trùng lịch đã có.</Text>
        {formError ? <Alert tone="danger">{formError}</Alert> : null}
      </HopThoai>}
    </Screen>
  );
}

const s = StyleSheet.create({
  img: { width: '100%', height: 160, borderRadius: radius.md, backgroundColor: '#eef1f5' },
  imgEmpty: { alignItems: 'center', justifyContent: 'center' },
  meta: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: space.xs },
  desc: { fontSize: 14, color: colors.textSecondary },
  times: { flexDirection: 'row', gap: space.sm },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm, paddingVertical: space.sm, borderTopWidth: StyleSheet.hairlineWidth, borderTopColor: colors.border },
});
