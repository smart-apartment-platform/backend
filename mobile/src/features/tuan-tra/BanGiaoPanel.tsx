import { useCallback, useEffect, useRef, useState } from 'react';
import { Pressable, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { patrolHandoverApi, type BanGiao } from '../../api/patrol';
import { Alert, Badge, Button, EmptyState, Field, LoadingState, colors, space, text } from '../../ui';
import { BanGiaoChiTiet } from './BanGiaoChiTiet';
import { Hang, The, gio, laNgay, loiCua } from './chung';
import { congNgay, dauTuan, isoNgay, nhanCa } from './tuan';

/** Biên bản bàn giao trong khoảng ngày: ai giao, ai nhận, còn chờ không. */
export function BanGiaoPanel({ lamMoi }: { lamMoi?: number }) {
  const dau = dauTuan(new Date());
  const [from, setFrom] = useState(isoNgay(dau));
  const [to, setTo] = useState(isoNgay(congNgay(dau, 6)));
  const [ds, setDs] = useState<BanGiao[] | null>(null);
  const [mo, setMo] = useState<string | null>(null);
  const [loi, setLoi] = useState<string | null>(null);
  const [dangTai, setDangTai] = useState(false);

  const xem = useCallback(async (f: string, t: string) => {
    setLoi(null); setDangTai(true);
    try { setDs(await patrolHandoverApi.report(f, t)); } catch (e) { setLoi(loiCua(e)); } finally { setDangTai(false); }
  }, []);
  // Chỉ tải lần đầu; sau đó người dùng bấm "Xem".
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { void xem(from, to); }, []);

  // Kéo để tải lại cả màn → chạy lại khoảng đang chọn.
  const lamMoiTruoc = useRef(lamMoi);
  useEffect(() => {
    if (lamMoiTruoc.current === lamMoi) return;
    lamMoiTruoc.current = lamMoi;
    void xem(from, to);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [lamMoi]);

  return (
    <View style={{ gap: space.md }}>
      <Hang>
        <View style={{ flex: 1 }}>
          <Field label="Từ" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10} value={from} onChangeText={setFrom} />
        </View>
        <View style={{ flex: 1 }}>
          <Field label="Đến" placeholder="YYYY-MM-DD" keyboardType="numbers-and-punctuation" maxLength={10} value={to} onChangeText={setTo} />
        </View>
      </Hang>
      <Hang>
        <Button title="Xem" icon="search" variant="secondary" onPress={() => void xem(from, to)} disabled={!laNgay(from) || !laNgay(to)} loading={dangTai} />
        {ds && <Text style={[text.muted, { flex: 1, textAlign: 'right' }]}>{ds.length} biên bản</Text>}
      </Hang>

      {loi && !dangTai ? (
        <Alert tone="danger" title="Không tải được biên bản bàn giao"
          action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={() => void xem(from, to)} />}>
          {loi}
        </Alert>
      ) : dangTai && !ds ? (
        <LoadingState label="Đang tải biên bản bàn giao…" />
      ) : ds && ds.length === 0 ? (
        <EmptyState icon="swap-horizontal-outline" title="Không có biên bản bàn giao" description="Không có biên bản nào trong khoảng ngày này. Thử chọn khoảng khác rồi bấm Xem." />
      ) : ds && ds.map(b => (
        <The key={b.id}>
          {/* Bấm thẻ để mở/đóng chi tiết. */}
          <Pressable onPress={() => setMo(mo === b.id ? null : b.id)} style={{ gap: space.xs }}
            accessibilityRole="button" accessibilityState={{ expanded: mo === b.id }} accessibilityLabel={`Chi tiết bàn giao ${b.khuVuc} ${b.ngay}`}>
            <Hang>
              <Text style={[text.strong, { flex: 1 }]}>{b.ngay} · {b.caTruc} · {b.khuVuc}</Text>
              <Ionicons name={mo === b.id ? 'chevron-down' : 'chevron-forward'} size={18} color={colors.textMuted} />
            </Hang>
            <Text style={text.muted}>Người giao: {b.nguoiGiao} · {gio(b.giaoLuc)}</Text>
            {b.nguoiNhan
              ? <Badge tone="success">{b.nguoiNhan} nhận {gio(b.nhanLuc)}</Badge>
              : <Badge tone="warning">{b.nhanCaTruc ? `Chờ ${nhanCa(b.nhanCaTruc)} nhận` : 'Không có ca sau'}</Badge>}
          </Pressable>
          {mo === b.id && <View style={{ marginTop: space.sm }}><BanGiaoChiTiet bg={b} /></View>}
        </The>
      ))}
    </View>
  );
}
