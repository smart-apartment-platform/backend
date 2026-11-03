import { useCallback, useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { lichBaoTriApi, type LichBaoTri } from '../../api/manager';
import { Alert, Badge, Button, EmptyState, LoadingState, Panel, colors, space, text } from '../../ui';
import { dangDienRa, khoangGioText, nhanLoaiLich, phamViText } from './lichBaoTriNhan';

/** Thẻ "Lịch sắp tới" của cư dân: bảo trì / cắt điện / cắt nước thuộc phạm vi của mình. */
export function LichSapToi({ lanTaiNgoai = 0 }: { lanTaiNgoai?: number }) {
  const [ds, setDs] = useState<LichBaoTri[] | null>(null);
  const [loi, setLoi] = useState(false);
  const [lanTai, setLanTai] = useState(0);

  useEffect(() => {
    let huy = false;
    lichBaoTriApi.cuaToi().then(r => { if (!huy) { setDs(r); setLoi(false); } }).catch(() => { if (!huy) setLoi(true); });
    return () => { huy = true; };
  }, [lanTai, lanTaiNgoai]);
  const taiLai = useCallback(() => { setLoi(false); setDs(null); setLanTai(n => n + 1); }, []);

  const now = Date.now();
  return (
    <Panel title="Lịch sắp tới" icon="calendar-outline">
      {loi ? <Alert tone="danger" action={<Button title="Thử lại" icon="refresh" variant="secondary" onPress={taiLai} />}>Không tải được lịch bảo trì.</Alert>
        : ds === null ? <LoadingState />
        : ds.length === 0 ? <EmptyState icon="calendar-outline" title="Chưa có lịch sắp tới" description="Chưa có lịch bảo trì, cắt điện hoặc cắt nước nào trong phạm vi của bạn." />
        : ds.map(l => (
          <View key={l.id} style={{ gap: 2, paddingVertical: space.sm, borderTopWidth: 1, borderTopColor: colors.border }}>
            <View style={{ flexDirection: 'row', alignItems: 'center', gap: space.sm }}>
              <Text style={[text.strong, { flex: 1 }]}>{l.tieuDe}</Text>
              {dangDienRa(l, now) && <Badge tone="warning">Đang diễn ra</Badge>}
            </View>
            <Text style={text.muted}>{nhanLoaiLich(l.loai)} · {phamViText(l)}</Text>
            <Text style={[text.muted, { color: colors.textSecondary }]}>{khoangGioText(l)}</Text>
            {l.noiDung ? <Text style={[text.body, { color: colors.textSecondary }]}>{l.noiDung}</Text> : null}
          </View>
        ))}
    </Panel>
  );
}
