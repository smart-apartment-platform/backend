import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { doorsApi, type Door } from '../../api/doors';
import { ApiError } from '../../api/client';
import { REALTIME_DOOR_STATE } from '../../realtime/realtime';
import { useRealtime } from '../../realtime/useRealtime';
import { useQuyen } from '../../auth/useQuyen';
import { Alert, Button, EmptyState, LoadingState, Panel, colors, space } from '../../ui';

/** Đã gửi lệnh mà chưa thấy door.state báo mở khóa sau ngần này thì thôi chờ. */
const CHO_LENH_MS = 10_000;

function tenCua(d: Door) { return d.ten?.trim() || d.deviceId; }

/**
 * Mỗi cửa đã duyệt một nút: bảo vệ bấm là mở, không hỏi lại, không hỏi chiều. Nhật ký vẫn
 * ghi người bấm (MANUAL_OPEN). Nút chỉ đổi sang "Đang mở" khi chính cửa báo về qua WS
 * `door.state` — response của lệnh mở chỉ nghĩa là lệnh đã gửi.
 *
 * @param doorId không truyền = mọi cửa đã duyệt; chuỗi = chỉ cửa của cổng đang chọn;
 *               null = cổng đang chọn chưa có bộ cửa.
 * chiXem: bảo vệ ngoài ca (spec Q5) — khóa nút mở cửa, gateway cũng chặn.
 * Không có quyền DOOR_CONTROL thì không hiện bảng và không gọi /doors.
 */
export function BangMoCua({ doorId, chiXem = false }: { doorId?: string | null; chiXem?: boolean }) {
  const coMoCua = useQuyen().co('DOOR_CONTROL');
  const [doors, setDoors] = useState<Door[]>([]);
  const [dangGui, setDangGui] = useState<Set<string>>(new Set());
  const [loi, setLoi] = useState('');
  const [daTai, setDaTai] = useState(false);

  const load = useCallback(async () => {
    if (!coMoCua) return;
    try {
      setDoors(await doorsApi.list());
    } catch (e) {
      setLoi(e instanceof ApiError ? e.detail : 'Không tải được danh sách cửa.');
    } finally {
      setDaTai(true);
    }
  }, [coMoCua]);

  useEffect(() => { void load(); }, [load]);

  function boCho(id: string) {
    setDangGui(cur => { if (!cur.has(id)) return cur; const n = new Set(cur); n.delete(id); return n; });
  }

  useRealtime(REALTIME_DOOR_STATE, (data) => {
    const d = data as Door;
    setDoors(cur => cur.some(x => x.id === d.id) ? cur.map(x => x.id === d.id ? d : x) : [...cur, d]);
    if (d.dangKhoa === false) boCho(d.id);
  }, () => void load());

  async function mo(d: Door) {
    setLoi('');
    setDangGui(cur => new Set(cur).add(d.id));
    try {
      await doorsApi.open(d.id, 'Bảo vệ mở tay tại kiosk');
      setTimeout(() => boCho(d.id), CHO_LENH_MS);
    } catch (e) {
      boCho(d.id);
      setLoi(e instanceof ApiError ? e.detail : `Không mở được cửa "${tenCua(d)}".`);
    }
  }

  if (!coMoCua) return null;

  const hoatDong = doors.filter(d => d.trangThai === 'HOAT_DONG' && (doorId === undefined || d.id === doorId));

  return (
    <Panel title="Mở cửa" icon="lock-open-outline">
      {loi ? <Alert tone="danger" action={<Button title="Thử lại" variant="secondary" onPress={() => { setLoi(''); void load(); }} />}>{loi}</Alert> : null}

      {!daTai ? <LoadingState label="Đang tải danh sách cửa…" /> : hoatDong.length === 0 ? (
        <EmptyState icon="lock-closed-outline" title="Chưa có cửa để mở"
          description={doorId === null
            ? 'Cổng này chưa có bộ cửa. Gắn ở mục Cổng ra vào.'
            : doorId ? 'Cửa của cổng này chưa được duyệt hoặc đã vô hiệu.' : 'Chưa có cửa nào. Gắn cửa vào cổng ở mục Cổng ra vào.'} />
      ) : (
        <View style={{ gap: space.sm }}>
          {hoatDong.map(d => {
            const dangMo = d.dangKhoa === false;
            const cho = dangGui.has(d.id);
            return (
              <View key={d.id} style={s.dong}>
                <Text style={s.ten} numberOfLines={1}>{tenCua(d)}</Text>
                <Button
                  title={!d.trucTuyen ? 'Mất kết nối' : dangMo ? 'Đang mở' : cho ? 'Đang gửi...' : 'Mở cửa'}
                  icon={dangMo ? 'lock-open' : 'lock-closed'}
                  variant={dangMo ? 'secondary' : 'primary'}
                  disabled={!d.trucTuyen || cho || dangMo || chiXem}
                  onPress={() => void mo(d)}
                />
              </View>
            );
          })}
        </View>
      )}
    </Panel>
  );
}

const s = StyleSheet.create({
  dong: { flexDirection: 'row', alignItems: 'center', gap: space.md },
  ten: { flex: 1, fontSize: 15, fontWeight: '600', color: colors.text },
});
