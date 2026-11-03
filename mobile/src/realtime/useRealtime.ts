import { useEffect, useRef } from 'react';
import { subscribeRealtime } from './realtime';

/**
 * Nghe một loại bản tin realtime. Handler giữ trong ref nên component không phải memo hóa,
 * và không đăng ký lại mỗi lần render.
 */
export function useRealtime(type: string, handler: (data: unknown) => void, onReconnect?: () => void) {
  const handlerRef = useRef(handler);
  const reconnectRef = useRef(onReconnect);
  useEffect(() => {
    handlerRef.current = handler;
    reconnectRef.current = onReconnect;
  });

  useEffect(() => subscribeRealtime(
    msg => { if (msg.type === type) handlerRef.current(msg.data); },
    () => reconnectRef.current?.(),
  ), [type]);
}
