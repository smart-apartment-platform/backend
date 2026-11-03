import { StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import type { BanGiao } from '../../api/patrol';
import { AnhXacThuc, colors, radius, space, text } from '../../ui';
import { gio } from './chung';
import { nhanCa } from './tuan';

/** Nội dung một biên bản bàn giao (chụp lại lúc giao). */
export function BanGiaoChiTiet({ bg }: { bg: BanGiao }) {
  const n = bg.noiDung;
  const vanDe = n.vanDe ?? [];
  const suCoMo = n.suCoMo ?? [];
  return (
    <View style={{ gap: space.sm }}>
      <Text style={text.body}>
        <Text style={text.strong}>{bg.khuVuc}</Text> · {nhanCa(bg.caTruc)} {bg.ngay} · Giao bởi <Text style={text.strong}>{bg.nguoiGiao}</Text> lúc {gio(bg.giaoLuc)}
      </Text>
      <Text style={text.body}>Tuần tra: <Text style={text.strong}>{n.daKiemTra}/{n.tongDiem}</Text> điểm đã kiểm tra</Text>
      {bg.ghiChu ? <Text style={text.body}>Ghi chú: {bg.ghiChu}</Text> : null}
      {vanDe.length > 0 && (
        <View style={{ gap: space.sm }}>
          <View style={s.hang}>
            <Ionicons name="warning-outline" size={16} color={colors.warning} />
            <Text style={[text.strong, { color: colors.warning }]}>{vanDe.length} điểm có vấn đề</Text>
          </View>
          {vanDe.map((v, i) => (
            <View key={i} style={s.hang}>
              {v.anhUrl ? <AnhXacThuc src={v.anhUrl} style={s.anh} /> : null}
              <Text style={[text.body, { flex: 1 }]}><Text style={text.strong}>{v.diem}</Text>{v.ghiChu ? ` — ${v.ghiChu}` : ''}</Text>
            </View>
          ))}
        </View>
      )}
      {suCoMo.length > 0 && (
        <View style={{ gap: space.xs }}>
          <View style={s.hang}>
            <Ionicons name="shield-outline" size={16} color={colors.danger} />
            <Text style={[text.strong, { color: colors.danger }]}>{suCoMo.length} sự cố đang mở</Text>
          </View>
          {suCoMo.map(su => <Text key={su.id} style={text.muted}>• {su.tieuDe} ({su.mucDo}) — {su.viTri}</Text>)}
        </View>
      )}
      {vanDe.length === 0 && suCoMo.length === 0 && <Text style={text.muted}>Không có vấn đề hay sự cố đang mở.</Text>}
    </View>
  );
}

const s = StyleSheet.create({
  hang: { flexDirection: 'row', alignItems: 'flex-start', gap: space.sm },
  anh: { width: 120, height: 90, borderRadius: radius.sm },
});
