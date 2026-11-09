import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { Alert, colors, radius, space } from '../../ui';
import { laSo, moTaKhoangCachYaw, soTho, type AnhChup, type Buoc, type PhanHoiChup } from './khuonMatBuoc';

/* Khối hiển thị con của DangKyKhuonMat — chỉ nhận dữ liệu qua props, không giữ logic camera/chụp. */

/** Kết quả soi thử tấm vừa chụp. */
export function KetQuaSoiThu({ phanHoi, yawChinhDien }: { phanHoi: PhanHoiChup; yawChinhDien: number | null }) {
  const mau = phanHoi.dat ? colors.success : colors.danger;
  return (
    <Alert tone={phanHoi.dat ? 'success' : 'danger'}>
      <Text style={{ fontWeight: '600', color: mau }}>{phanHoi.thongBao}</Text>
      {/* Còn cách mốc bao xa: người dùng nhìn số nhích dần là biết phải quay thêm bao nhiêu */}
      {!phanHoi.dat && laSo(phanHoi.yaw) ? `\n${moTaKhoangCachYaw(phanHoi.goc, phanHoi.yaw, yawChinhDien)}` : ''}
      {/* Số thô để hiệu chỉnh ngưỡng góc — ngưỡng hiện còn là tạm, đừng ẩn đi */}
      {`\nyaw ${soTho(phanHoi.yaw)} · angle ${phanHoi.angle ?? '—'} · brightness ${soTho(phanHoi.brightness)} · quality ${soTho(phanHoi.quality)}`}
    </Alert>
  );
}

/** Một dòng bước chụp: bấm vào để chụp lại bước đó, nút X để xóa ảnh của bước. */
export function BuocChup({ buoc, so, anh, dangLam, lyDo, onChon, onXoa }: {
  buoc: Buoc; so: number; anh: AnhChup | null; dangLam: boolean; lyDo?: string;
  onChon: () => void; onXoa: () => void;
}) {
  return (
    <View style={s.wrap}>
      <Pressable
        onPress={onChon}
        style={[s.step, dangLam && s.current, lyDo ? s.rejected : null]}
        accessibilityState={{ selected: dangLam }}
      >
        {anh ? (
          <Image source={{ uri: anh.tep.uri }} accessibilityLabel={`Ảnh góc ${buoc.nhan}`} style={[s.thumb, lyDo ? { borderColor: colors.danger } : null]} />
        ) : (
          <View style={[s.thumb, s.thumbEmpty]}><Ionicons name={buoc.icon} size={22} color={colors.textMuted} /></View>
        )}
        <View style={{ flex: 1, gap: 2 }}>
          <Text style={s.title}>Bước {so} · {buoc.nhan}</Text>
          <Text style={s.sub}>
            {anh
              ? `Đã đạt — yaw ${soTho(anh.yaw)}${dangLam ? ' · bấm Chụp để làm lại' : ' · bấm để chụp lại'}`
              : dangLam ? 'Đang làm bước này' : 'Chưa chụp'}
          </Text>
          {lyDo ? <Text style={[s.sub, { color: colors.danger }]}>{lyDo}</Text> : null}
        </View>
        {anh ? <Ionicons name="checkmark-circle" size={22} color={colors.success} /> : null}
      </Pressable>
      {anh && (
        <Pressable onPress={onXoa} hitSlop={8} accessibilityLabel={`Xóa ảnh bước ${so}`} style={s.remove}>
          <Ionicons name="close-circle" size={22} color={colors.danger} />
        </Pressable>
      )}
    </View>
  );
}

const s = StyleSheet.create({
  wrap: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  step: { flex: 1, flexDirection: 'row', alignItems: 'center', gap: space.md, padding: space.sm, borderRadius: radius.md, borderWidth: 1, borderColor: colors.border, backgroundColor: colors.surface },
  current: { borderColor: colors.primary, backgroundColor: colors.primaryLight },
  rejected: { borderColor: colors.danger },
  thumb: { width: 48, height: 48, borderRadius: radius.sm, borderWidth: 1, borderColor: colors.border },
  thumbEmpty: { alignItems: 'center', justifyContent: 'center', backgroundColor: '#eef1f5' },
  title: { fontSize: 14, fontWeight: '600', color: colors.text },
  sub: { fontSize: 12, color: colors.textMuted },
  remove: { padding: 4 },
});
