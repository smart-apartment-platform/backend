import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import * as ImagePicker from 'expo-image-picker';
import { filesApi, VIDEO_TYPES } from '../../api/files';
import { residentPortalApi, type RequestAttachment, type ResidentRequest } from '../../api/residentPortal';
import { DinhKemPhanAnh, DongThoiGianPhanAnh, SaoDanhGia } from '../../features/ca-nhan/PhanAnh';
import { LOAI_PHAN_ANH, nhanLoai } from '../../features/ca-nhan/phanAnhNhan';
import {
  Alert, Badge, Button, EmptyState, Field, ListItem, LoadingState, Panel, Screen, colors, confirm, radius, space, text,
  toast, useLoader, type Tone,
} from '../../ui';

const TOI_DA_DINH_KEM = 5;
const TRANG_THAI: Record<string, string> = { NEW: 'Mới tạo', PROCESSING: 'Đang xử lý', DONE: 'Đã hoàn tất', CANCELLED: 'Đã hủy' };
const TONE: Record<string, Tone> = { NEW: 'primary', PROCESSING: 'warning', DONE: 'success', CANCELLED: 'neutral' };

type TepDaTai = RequestAttachment & { ten: string };

/** Tệp từ expo-image-picker → dạng `filesApi.upload` cần; thiếu mimeType/tên thì suy từ loại tài sản. */
function thanhTep(a: ImagePicker.ImagePickerAsset) {
  const type = a.mimeType ?? (a.type === 'video' ? 'video/mp4' : 'image/jpeg');
  const name = a.fileName ?? a.uri.split('/').pop() ?? 'tep';
  return { uri: a.uri, name, type, size: a.fileSize };
}

function FormTaoYeuCau({ onCreated }: { onCreated: (r: ResidentRequest) => void }) {
  const [form, setForm] = useState({ title: '', category: 'THIET_BI', detail: '' });
  const [tep, setTep] = useState<TepDaTai[]>([]);
  const [dangTai, setDangTai] = useState(false);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');

  async function chonTep(nguon: 'thu-vien' | 'camera') {
    setMessage('');
    const conLai = TOI_DA_DINH_KEM - tep.length;
    let kq: ImagePicker.ImagePickerResult;
    if (nguon === 'camera') {
      const quyen = await ImagePicker.requestCameraPermissionsAsync();
      if (!quyen.granted) { setMessage('Chưa được cấp quyền dùng camera.'); return; }
      kq = await ImagePicker.launchCameraAsync({ mediaTypes: ['images', 'videos'] });
    } else {
      kq = await ImagePicker.launchImageLibraryAsync({ mediaTypes: ['images', 'videos'], allowsMultipleSelection: true, selectionLimit: conLai });
    }
    if (kq.canceled || !kq.assets.length) return;
    const chon = kq.assets.slice(0, conLai);
    if (kq.assets.length > chon.length) setMessage(`Chỉ đính kèm tối đa ${TOI_DA_DINH_KEM} tệp.`);
    setDangTai(true);
    try {
      const moi: TepDaTai[] = [];
      for (const a of chon) {
        const f = thanhTep(a);
        const url = await filesApi.upload(f);
        moi.push({ url, kind: VIDEO_TYPES.includes(f.type) ? 'VIDEO' : 'IMAGE', ten: f.name });
      }
      setTep(cu => [...cu, ...moi]);
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Không tải được tệp.');
    } finally {
      setDangTai(false);
    }
  }

  async function submit() {
    if (!form.title.trim()) { setMessage('Vui lòng nhập tiêu đề.'); return; }
    setSaving(true); setMessage('');
    try {
      const created = await residentPortalApi.createRequest({ ...form, attachments: tep.map(({ url, kind }) => ({ url, kind })) });
      onCreated(created);
      setForm({ title: '', category: 'THIET_BI', detail: '' });
      setTep([]);
      toast('Đã gửi yêu cầu tới ban quản lý.');
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Không thể gửi yêu cầu.');
    } finally {
      setSaving(false);
    }
  }

  const day = dangTai || tep.length >= TOI_DA_DINH_KEM;

  return (
    <Panel title="Tạo yêu cầu mới" icon="add-circle-outline">
      <Field label="Tiêu đề" value={form.title} onChangeText={title => setForm({ ...form, title })} placeholder="Ví dụ: Vòi nước bị rò rỉ" />
      <View style={{ gap: 6 }}>
        <Text style={s.nhan}>Phân loại</Text>
        <View style={s.chips}>
          {LOAI_PHAN_ANH.map(l => (
            <Pressable key={l.ma} onPress={() => setForm({ ...form, category: l.ma })} style={[s.chip, form.category === l.ma && s.chipOn]}
              accessibilityRole="radio" accessibilityState={{ checked: form.category === l.ma }}>
              <Text style={[s.chipText, form.category === l.ma && s.chipTextOn]}>{l.nhan}</Text>
            </Pressable>
          ))}
        </View>
      </View>
      <Field label="Mô tả" multiline value={form.detail} onChangeText={detail => setForm({ ...form, detail })} />
      <View style={{ gap: 6 }}>
        <Text style={s.nhan}>Ảnh / video đính kèm ({tep.length}/{TOI_DA_DINH_KEM})</Text>
        {tep.map(t => (
          <ListItem key={t.url} title={<Text style={text.body} numberOfLines={1}>{t.kind === 'VIDEO' ? 'Video' : 'Ảnh'}: {t.ten}</Text>}
            right={<Button variant="ghost" icon="close" title="Bỏ" onPress={() => setTep(cu => cu.filter(x => x.url !== t.url))} />} />
        ))}
        <View style={s.hang}>
          <Button style={{ flex: 1 }} variant="secondary" icon="images-outline" title={dangTai ? 'Đang tải lên…' : 'Thư viện'} disabled={day} onPress={() => void chonTep('thu-vien')} />
          <Button style={{ flex: 1 }} variant="secondary" icon="camera-outline" title="Chụp" disabled={day} onPress={() => void chonTep('camera')} />
        </View>
        <Text style={text.muted}>Ảnh tối đa 10 MB, video tối đa 50 MB.</Text>
      </View>
      {message ? <Alert tone="danger">{message}</Alert> : null}
      <Button icon="send" title={saving ? 'Đang gửi…' : 'Gửi yêu cầu'} loading={saving} disabled={dangTai} onPress={() => void submit()} />
    </Panel>
  );
}

function ChiTiet({ r, onRated }: { r: ResidentRequest; onRated: (r: ResidentRequest) => void }) {
  const [sao, setSao] = useState(0);
  const [nhanXet, setNhanXet] = useState('');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState('');

  async function danhGia() {
    if (!sao) { setMessage('Vui lòng chọn số sao.'); return; }
    setSaving(true); setMessage('');
    try {
      onRated(await residentPortalApi.rateRequest(r.id, { rating: sao, comment: nhanXet.trim() || null }));
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Không thể gửi đánh giá.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <View style={{ gap: space.sm, marginTop: space.sm }}>
      <DinhKemPhanAnh items={r.attachments} />
      <DongThoiGianPhanAnh history={r.history} />
      {r.rating != null && <View><SaoDanhGia value={r.rating} />{r.ratingComment ? <Text style={{ color: colors.textSecondary }}>{r.ratingComment}</Text> : null}</View>}
      {r.status === 'DONE' && r.rating == null && (
        <View style={{ gap: space.sm }}>
          <Text style={text.body}>Đánh giá việc xử lý:</Text>
          <SaoDanhGia value={sao} onChange={setSao} />
          <Field label="Nhận xét" multiline maxLength={1000} placeholder="Nhận xét (không bắt buộc)" value={nhanXet} onChangeText={setNhanXet} error={message || null} />
          <Button title={saving ? 'Đang gửi…' : 'Gửi đánh giá'} loading={saving} onPress={() => void danhGia()} />
        </View>
      )}
    </View>
  );
}

export default function PhanAnhScreen() {
  const { data, setData, error, loading, refreshing, reload, refresh } = useLoader(residentPortalApi.requests);
  const [mo, setMo] = useState<string | null>(null);
  const requests = data ?? [];
  const setRequests = (r: ResidentRequest[]) => setData(r);

  async function cancel(r: ResidentRequest) {
    if (!(await confirm({ title: 'Hủy yêu cầu này?', message: r.title, confirmText: 'Hủy yêu cầu', danger: true }))) return;
    try {
      await residentPortalApi.cancelRequest(r.id);
      // Tải lại để dòng thời gian có mốc "Đã hủy" do máy chủ ghi.
      setRequests(await residentPortalApi.requests());
    } catch (err) {
      toast(err instanceof Error ? err.message : 'Không thể hủy yêu cầu.', 'Lỗi');
    }
  }

  const capNhat = (r: ResidentRequest) => setRequests(requests.map(x => x.id === r.id ? r : x));

  // Form gửi yêu cầu lên trước (việc hay làm nhất), danh sách theo dõi bên dưới — như bố cục điện thoại của web.
  return (
    <Screen onRefresh={refresh} refreshing={refreshing}>
      {error && <Alert tone="danger" title="Không tải được dữ liệu" action={<Button variant="secondary" icon="refresh" title="Thử lại" onPress={reload} disabled={loading} />}>{error}</Alert>}
      <FormTaoYeuCau onCreated={r => setRequests([r, ...requests])} />
      <Panel title="Theo dõi yêu cầu" icon="construct-outline">
        {loading ? <LoadingState label="Đang tải không gian cư dân…" />
          : requests.length ? requests.map(r => (
            <View key={r.id} style={s.yeuCau}>
              <View style={s.hangDau}>
                <Text style={[text.strong, { flex: 1 }]}>{r.title}</Text>
                <Badge tone={TONE[r.status] ?? 'primary'}>{TRANG_THAI[r.status] ?? r.status}</Badge>
              </View>
              <Text style={text.muted}>{nhanLoai(r.category)} · {new Date(r.createdAt).toLocaleString('vi-VN')}</Text>
              <Text style={{ color: colors.textSecondary }}>{r.detail || 'Không có mô tả.'}</Text>
              <View style={s.hang}>
                <Button variant="secondary" title={`${mo === r.id ? 'Thu gọn' : 'Xem chi tiết'}${r.attachments.length ? ` (${r.attachments.length} tệp)` : ''}`}
                  onPress={() => setMo(mo === r.id ? null : r.id)} />
                {r.status === 'NEW' && <Button variant="ghost" title="Hủy" onPress={() => void cancel(r)} />}
              </View>
              {mo === r.id && <ChiTiet r={r} onRated={capNhat} />}
            </View>
          )) : <EmptyState icon="construct-outline" title="Chưa có yêu cầu dịch vụ" description="Gặp sự cố trong căn hộ? Gửi yêu cầu ở khung “Tạo yêu cầu mới”, ban quản lý sẽ xử lý." />}
      </Panel>
    </Screen>
  );
}

const s = StyleSheet.create({
  nhan: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: space.sm },
  chip: { paddingHorizontal: space.md, paddingVertical: 7, borderRadius: 999, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface },
  chipOn: { borderColor: colors.primary, backgroundColor: colors.primaryLight },
  chipText: { fontSize: 13, color: colors.textSecondary },
  chipTextOn: { color: colors.primary, fontWeight: '700' },
  hang: { flexDirection: 'row', gap: space.sm, flexWrap: 'wrap' },
  hangDau: { flexDirection: 'row', alignItems: 'flex-start', gap: space.sm },
  yeuCau: { gap: 6, paddingVertical: space.md, borderTopWidth: 1, borderTopColor: colors.border, borderRadius: radius.sm },
});
