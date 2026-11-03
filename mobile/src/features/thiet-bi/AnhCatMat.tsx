import { Image, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { colors, radius } from '../../ui';

/**
 * Nới biên quanh bbox trước khi cắt. Cắt sát viền mặt thì mất tóc và cằm, bảo vệ
 * rất khó đối chiếu với người đang đứng trước mặt.
 */
const NOI_BIEN = 0.25;
const RONG = 72;
const CAO = 96;

/** Một khung hình đã gửi đi: file ảnh tạm + kích thước pixel (bbox tính theo đúng ảnh này). */
export interface KhungDaGui { uri: string; w: number; h: number }

/**
 * Hiện khuôn mặt cắt từ ĐÚNG khung hình đã gửi. Web cắt ra data URL bằng canvas; mobile không
 * có canvas nên hiển thị cả ảnh trong một khung `overflow: hidden` đã dịch/thu theo bbox.
 * Khung dọc + contain: mặt cao hơn rộng, `cover` thì đúng phần biên vừa nới ra lại bị cắt mất.
 */
export function AnhCatMat({ khung, bbox }: { khung: KhungDaGui | null; bbox: number[] }) {
  const [x, y, w, h] = bbox;
  const hong = <View style={[s.hop, s.rong]}><Ionicons name="scan-outline" size={20} color={colors.textMuted} /><Text style={s.chu}>Không giữ được ảnh</Text></View>;
  if (!khung || x === undefined || y === undefined || w === undefined || h === undefined || w <= 0 || h <= 0) return hong;

  // Kẹp trong biên ảnh: mặt sát mép khung thì phần nới thêm rơi ra ngoài.
  const x0 = Math.max(0, Math.round(x - w * NOI_BIEN));
  const y0 = Math.max(0, Math.round(y - h * NOI_BIEN));
  const x1 = Math.min(khung.w, Math.round(x + w * (1 + NOI_BIEN)));
  const y1 = Math.min(khung.h, Math.round(y + h * (1 + NOI_BIEN)));
  const rong = x1 - x0;
  const cao = y1 - y0;
  if (rong <= 0 || cao <= 0) return hong;

  const tiLe = Math.min(RONG / rong, CAO / cao);
  return (
    <View style={[s.hop, s.giua]}>
      <View style={{ width: rong * tiLe, height: cao * tiLe, overflow: 'hidden' }}>
        <Image
          source={{ uri: khung.uri }}
          accessibilityLabel="Khuôn mặt máy vừa bắt được"
          style={{ position: 'absolute', left: -x0 * tiLe, top: -y0 * tiLe, width: khung.w * tiLe, height: khung.h * tiLe }}
        />
      </View>
    </View>
  );
}

const s = StyleSheet.create({
  hop: { width: RONG, height: CAO, borderRadius: radius.sm, backgroundColor: '#0b0f14', overflow: 'hidden' },
  giua: { alignItems: 'center', justifyContent: 'center' },
  rong: { alignItems: 'center', justifyContent: 'center', gap: 4, padding: 4, backgroundColor: '#eef1f5' },
  chu: { fontSize: 10, color: colors.textMuted, textAlign: 'center' },
});
