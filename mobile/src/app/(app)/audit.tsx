import { useEffect, useState } from 'react';
import { Platform, StyleSheet, Text, View } from 'react-native';
import { auditApi, type AuditEntry, type AuditFilter, type AuditPage } from '../../api/audit';
import { ApiError } from '../../api/client';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, LoadingState, Panel, Screen, Segmented, colors, space, text } from '../../ui';
import { parseLocalInput } from '../../features/quan-tri/ngayGio';
import { PhanTrang } from '../../features/quan-tri/PhanTrang';

const PAGE_SIZE = 50;

/** "YYYY-MM-DD HH:mm" (giờ máy) → ISO; rỗng/sai → undefined. */
const toIso = (v: string) => parseLocalInput(v)?.toISOString();
const saiNgay = (v: string) => !!v.trim() && !parseLocalInput(v);

const thoiGian = (iso: string) =>
  new Date(iso).toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit' });

function KetQua({ status }: { status: number }) {
  const tone = status < 400 ? 'success' : status === 401 || status === 403 || status === 423 ? 'warning' : 'danger';
  return <Badge tone={tone}>{status < 400 ? 'Thành công' : 'Lỗi'} · {status}</Badge>;
}

/** Nhật ký thao tác (ADMIN): mọi thao tác ghi và truy cập nhạy cảm đi qua gateway. */
export default function AuditLogScreen() {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [username, setUsername] = useState('');
  const [action, setAction] = useState('');
  const [status, setStatus] = useState<'' | 'success' | 'error'>('');
  const [q, setQ] = useState('');
  // Ô gõ chữ đợi người dùng ngừng gõ mới gọi API (ô ngày cũng vậy, và chỉ lấy khi hợp lệ).
  const [goTre, setGoTre] = useState({ username: '', q: '', from: '', to: '' });
  const [page, setPage] = useState(0);
  const [data, setData] = useState<AuditPage | null>(null);
  const [actions, setActions] = useState<string[]>([]);
  const [loading, setLoading] = useState(true);
  const [loi, setLoi] = useState('');
  const [lanTai, setLanTai] = useState(0);
  const [moLoc, setMoLoc] = useState(false);

  useEffect(() => {
    const t = setTimeout(() => setGoTre({ username: username.trim(), q: q.trim(), from: saiNgay(from) ? '' : from, to: saiNgay(to) ? '' : to }), 400);
    return () => clearTimeout(t);
  }, [username, q, from, to]);

  useEffect(() => { auditApi.actions().then(setActions).catch(() => setActions([])); }, []);

  // Đổi bộ lọc thì về trang đầu.
  useEffect(() => { setPage(0); }, [goTre.from, goTre.to, action, status, goTre.username, goTre.q]);

  useEffect(() => {
    let huy = false;
    const filter: AuditFilter = {
      from: toIso(goTre.from), to: toIso(goTre.to), username: goTre.username || undefined,
      action: action || undefined, status: status || undefined, q: goTre.q || undefined,
    };
    setLoading(true);
    setLoi('');
    auditApi.list(filter, page, PAGE_SIZE)
      .then(d => { if (!huy) setData(d); })
      .catch((err: unknown) => { if (!huy) setLoi(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.'); })
      .finally(() => { if (!huy) setLoading(false); });
    return () => { huy = true; };
  }, [goTre.from, goTre.to, action, status, goTre.username, goTre.q, page, lanTai]);

  const total = data?.total ?? 0;
  const dangLoc = !!(from || to || username || action || status || q);
  const xoaLoc = () => { setFrom(''); setTo(''); setUsername(''); setAction(''); setStatus(''); setQ(''); };

  const the = (e: AuditEntry, i: number) => (
    <View key={e.id ?? `${e.at}-${i}`} style={s.card}>
      <View style={s.rowBetween}>
        <Text style={text.strong}>{e.username ?? '—'}</Text>
        <KetQua status={e.status} />
      </View>
      {e.roles && e.roles.length > 0 && <Text style={text.muted}>{e.roles.join(', ')}</Text>}
      <Text style={text.body}>{e.action}</Text>
      <Text style={s.mono} numberOfLines={2}><Text style={{ fontWeight: '700' }}>{e.method}</Text> {e.path}</Text>
      <Text style={text.muted}>{thoiGian(e.at)} · {e.durationMs} ms · IP {e.ip ?? '—'}</Text>
    </View>
  );

  return (
    <Screen onRefresh={() => setLanTai(n => n + 1)} refreshing={false}>
      <Text style={text.muted}>Các thao tác thay đổi dữ liệu, đăng nhập và truy cập dữ liệu nhạy cảm — lưu 180 ngày</Text>

      {loi ? (
        <Alert tone="danger" title="Không tải được nhật ký"
          action={<Button title="Thử lại" variant="secondary" onPress={() => setLanTai(n => n + 1)} />}>
          {loi}
        </Alert>
      ) : null}

      <Panel>
        <Field label="Tìm trong nhật ký" value={q} onChangeText={setQ} placeholder="Tìm theo đường dẫn, IP, hành động…"
          autoCapitalize="none" autoCorrect={false} />
        <Segmented value={status} onChange={setStatus}
          options={[{ value: '', label: 'Mọi kết quả' }, { value: 'success', label: 'Thành công' }, { value: 'error', label: 'Lỗi' }]} />
        <Button title={moLoc ? 'Ẩn bớt bộ lọc' : 'Thêm bộ lọc'} variant="ghost" icon="options-outline" onPress={() => setMoLoc(v => !v)} />
        {moLoc && <>
          <Field label="Tên đăng nhập" value={username} onChangeText={setUsername} placeholder="Tên đăng nhập"
            autoCapitalize="none" autoCorrect={false} />
          {actions.length > 0 && (
            <ChonMot label="Hành động" value={action} onChange={setAction}
              options={[{ value: '', label: 'Tất cả hành động' }, ...actions.map(a => ({ value: a, label: a }))]} />
          )}
          <Field label="Từ thời điểm" value={from} onChangeText={setFrom} placeholder="YYYY-MM-DD HH:mm"
            error={saiNgay(from) ? 'Nhập dạng YYYY-MM-DD HH:mm.' : undefined} autoCapitalize="none" />
          <Field label="Đến thời điểm" value={to} onChangeText={setTo} placeholder="YYYY-MM-DD HH:mm"
            error={saiNgay(to) ? 'Nhập dạng YYYY-MM-DD HH:mm.' : undefined} autoCapitalize="none" />
        </>}
        {dangLoc && <Button title="Xóa bộ lọc" variant="secondary" onPress={xoaLoc} />}
        <PhanTrang page={page} size={PAGE_SIZE} total={total} donVi="bản ghi" loading={loading} onChange={setPage} />
      </Panel>

      {loading && !data ? <LoadingState />
        : data && data.items.length > 0 ? data.items.map(the)
        : !loi && (
          <EmptyState icon="search-outline"
            title={dangLoc ? 'Không có bản ghi nào khớp bộ lọc' : 'Chưa có bản ghi nào'}
            description={dangLoc ? 'Thử nới khoảng thời gian hoặc bỏ bớt điều kiện lọc.' : undefined}
            action={dangLoc ? <Button title="Xóa bộ lọc" variant="secondary" onPress={xoaLoc} /> : undefined} />
        )}

      {data && data.items.length > 0 && <PhanTrang page={page} size={PAGE_SIZE} total={total} donVi="bản ghi" loading={loading} onChange={setPage} />}
    </Screen>
  );
}

const s = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 4 },
  rowBetween: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', gap: space.sm },
  mono: { fontFamily: Platform.select({ ios: 'Menlo', default: 'monospace' }), fontSize: 12, color: colors.textSecondary },
});
