import { useEffect, useRef } from 'react';
import { StyleSheet, View } from 'react-native';
import { CameraView, useCameraPermissions, type BarcodeScanningResult } from 'expo-camera';
import { Alert, Button, LoadingState, radius } from '../../ui';

/**
 * Thay `QuetQrCamera` (jsQR) của web bằng bộ quét mã vạch có sẵn của expo-camera. Trong một
 * phiên camera, mỗi mã chỉ báo MỘT lần (báo lại khi đọc được mã KHÁC, hoặc sau khi tắt/mở camera)
 * để một lần giơ điện thoại không thành nhiều lượt quét. Bỏ qua khi `paused` (đang chờ kết quả).
 */
export function QuetQrCamera({ onCode, paused, direction, resetKey }: { onCode: (code: string) => void; paused: boolean; direction: string; resetKey: number }) {
  const [quyen, xinQuyen] = useCameraPermissions();
  const lastRef = useRef('');
  // KhachTab tăng resetKey khi một lần quét kết thúc bằng lỗi: cho phép quét lại cùng mã.
  useEffect(() => { lastRef.current = ''; }, [resetKey]);

  function doc({ data }: BarcodeScanningResult) {
    if (paused || !data) return;
    const key = `${direction}:${data}`;
    if (key === lastRef.current) return;
    lastRef.current = key;
    onCode(data);
  }

  if (!quyen) return <LoadingState label="Đang mở camera…" />;
  if (!quyen.granted) {
    return <Alert tone="warning" action={quyen.canAskAgain ? <Button title="Cấp quyền camera" variant="secondary" onPress={() => void xinQuyen()} /> : undefined}>
      Không mở được camera. Hãy cấp quyền hoặc gõ mã.
    </Alert>;
  }
  return <View style={s.khung}>
    <CameraView style={StyleSheet.absoluteFill} facing="back"
      barcodeScannerSettings={{ barcodeTypes: ['qr'] }}
      onBarcodeScanned={paused ? undefined : doc} />
  </View>;
}

const s = StyleSheet.create({
  khung: { height: 280, borderRadius: radius.md, overflow: 'hidden', backgroundColor: '#000' },
});
