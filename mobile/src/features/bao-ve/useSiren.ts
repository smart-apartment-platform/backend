import { useEffect } from 'react';
import { Vibration } from 'react-native';

/** Rung dài – nghỉ, lặp lại (ms): chờ 0, rung 700, nghỉ 800. */
const NHIP = [0, 700, 800];

/**
 * Thay còi Web Audio của web: app chưa có tệp âm thanh còi nên rung lặp liên tục khi `active`
 * (có ca khẩn cấp chờ tiếp nhận). Điện thoại không chặn rung như trình duyệt chặn âm thanh,
 * nên không cần nút "Bật âm thanh cảnh báo".
 */
export function useSiren(active: boolean) {
  useEffect(() => {
    if (!active) return;
    Vibration.vibrate(NHIP, true);
    return () => Vibration.cancel();
  }, [active]);
}
