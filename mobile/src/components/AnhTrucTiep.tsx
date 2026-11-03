import { useEffect, useState } from 'react';
import { AppState, Image, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useIsFocused } from 'expo-router';
import { colors, radius, space } from '../ui';

const CHU_KY_MS = 1000;

/**
 * Web lấy khung qua proxy `/go2rtc` của Vite/nginx (rewrite bỏ tiền tố). Mobile không có proxy
 * nên gọi thẳng go2rtc — đặt EXPO_PUBLIC_GO2RTC_URL trong mobile/.env.local (IP LAN khi chạy máy thật).
 */
const GO2RTC_URL = process.env.EXPO_PUBLIC_GO2RTC_URL ?? 'http://localhost:1984';

/** Đọc Blob ra data URL để <Image> đổi khung mà không phải tải lại từ mạng. */
function docDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(String(r.result));
    r.onerror = () => reject(new Error('khong doc duoc anh'));
    r.readAsDataURL(blob);
  });
}

/**
 * Ảnh trực tiếp của một camera RTSP qua go2rtc (plan 2026-10-19 C7): tải `frame.jpeg`
 * mỗi giây, CHỈ khi màn đang hiện và app đang ở tiền cảnh.
 *
 * Tải bằng fetch rồi gắn data URL thay vì đổi thẳng `uri` của <Image>: khung mới chỉ thay
 * khung cũ khi đã tải xong, nên không nháy trắng; lỗi thì giữ thông báo "Không có tín hiệu"
 * và vẫn thử lại ở chu kỳ sau (camera có thể vừa khởi động lại).
 */
export function AnhTrucTiep({ cameraId, height = 180 }: { cameraId: string; height?: number }) {
  const dangHien = useIsFocused();
  const [anh, setAnh] = useState<string | null>(null);
  const [matTinHieu, setMatTinHieu] = useState(false);

  useEffect(() => {
    if (!dangHien) return;
    let huy = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let ctrl: AbortController | null = null;

    const hen = () => { if (!huy) timer = setTimeout(tai, CHU_KY_MS); };
    async function tai() {
      if (AppState.currentState !== 'active') { hen(); return; }
      ctrl = new AbortController();
      try {
        const res = await fetch(`${GO2RTC_URL}/api/frame.jpeg?src=${encodeURIComponent(cameraId)}&t=${Date.now()}`, { signal: ctrl.signal, cache: 'no-store' });
        // go2rtc chưa có luồng có thể trả trang HTML / lỗi — chỉ nhận ảnh thật.
        if (!res.ok || !(res.headers.get('content-type') ?? '').startsWith('image/')) throw new Error('khong co anh');
        const url = await docDataUrl(await res.blob());
        if (huy) return;
        setAnh(url);
        setMatTinHieu(false);
      } catch {
        if (huy) return;
        setMatTinHieu(true);
      }
      hen();
    }
    void tai();
    return () => { huy = true; clearTimeout(timer); ctrl?.abort(); };
  }, [dangHien, cameraId]);

  return <View style={[s.khung, { height }]}>
    {anh && !matTinHieu && <Image source={{ uri: anh }} style={StyleSheet.absoluteFill} resizeMode="contain" accessibilityLabel="Ảnh trực tiếp từ camera" />}
    {(matTinHieu || !anh) && <View style={s.phu} accessibilityRole="text">
      <Ionicons name="videocam-off-outline" size={24} color={matTinHieu ? '#fca5a5' : '#cbd5e1'} />
      <Text style={{ color: matTinHieu ? '#fca5a5' : '#cbd5e1' }}>{matTinHieu ? 'Không có tín hiệu' : 'Đang tải ảnh...'}</Text>
    </View>}
  </View>;
}

const s = StyleSheet.create({
  khung: { borderRadius: radius.md, overflow: 'hidden', backgroundColor: '#0b0f14' },
  phu: { position: 'absolute', left: 0, right: 0, top: 0, bottom: 0, alignItems: 'center', justifyContent: 'center', gap: space.xs, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md },
});
