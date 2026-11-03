import { useEffect, useRef } from 'react';
import { AppState } from 'react-native';

/**
 * Thay `startTicker` + `visibilitychange` của web: gọi `fn` mỗi `ms` mili giây và gọi ngay
 * khi app quay lại foreground (tương đương tab hiện lại).
 */
export function usePoll(ms: number, fn: () => void) {
  const ref = useRef(fn);
  useEffect(() => { ref.current = fn; }, [fn]);
  useEffect(() => {
    const id = setInterval(() => ref.current(), ms);
    const sub = AppState.addEventListener('change', s => { if (s === 'active') ref.current(); });
    return () => { clearInterval(id); sub.remove(); };
  }, [ms]);
}
