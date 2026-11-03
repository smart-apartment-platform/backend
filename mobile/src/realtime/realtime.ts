import { API_URL } from '../api/client';
import { tokens } from '../api/tokens';

export type RealtimeMessage = { type: string; data: unknown };
type Handler = (msg: RealtimeMessage) => void;

export const REALTIME_ALERT_NEW = 'canh-bao.moi';
export const REALTIME_ALERT_UPDATE = 'canh-bao.cap-nhat';
/** Cửa tự động (plan 2026-10-19 contract C5). */
export const REALTIME_DOOR_STATE = 'door.state';
export const REALTIME_FACE_PENDING = 'face.pending';
export const REALTIME_FACE_DECIDED = 'face.decided';

/** Lùi dần khi mất kết nối; trần 10 giây. */
const DELAYS = [1000, 2000, 5000, 10000];

const handlers = new Set<Handler>();
const reconnectHandlers = new Set<() => void>();
let socket: WebSocket | null = null;
let users = 0;
let retry = 0;
let timer: ReturnType<typeof setTimeout> | undefined;

/**
 * Một kết nối WebSocket duy nhất cho cả ứng dụng (spec 2026-10-06 mục 8).
 *
 * WebSocket của trình duyệt không đặt được header Authorization cho WebSocket nên token đi qua
 * `?access_token` — gateway chỉ đọc tham số này khi đường dẫn bắt đầu bằng `/ws/`.
 * Mỗi lần nối lại đọc token MỚI từ localStorage: access token sống 15 phút, apiFetch tự
 * làm mới ở nơi khác và ghi đè vào đó.
 */
function connect() {
  const token = tokens.access();
  if (!token) { schedule(); return; }
  // App mobile nối thẳng gateway (không có proxy /ws cùng origin như Vite/nginx).
  const ws = new WebSocket(`${API_URL.replace(/^http/, 'ws')}/ws/realtime?access_token=${encodeURIComponent(token)}`);
  socket = ws;
  ws.onopen = () => {
    const daNoiLai = retry > 0;
    retry = 0;
    // Trong lúc rớt mạng có thể đã lỡ bản tin — báo các màn tải lại danh sách.
    if (daNoiLai) reconnectHandlers.forEach(h => h());
  };
  ws.onmessage = (e) => {
    try {
      const msg = JSON.parse(e.data as string) as RealtimeMessage;
      handlers.forEach(h => h(msg));
    } catch { /* bản tin hỏng: bỏ qua */ }
  };
  ws.onclose = () => {
    if (socket !== ws) return;
    socket = null;
    if (users > 0) schedule();
  };
}

function schedule() {
  const delay = DELAYS[Math.min(retry, DELAYS.length - 1)];
  retry += 1;
  clearTimeout(timer);
  timer = setTimeout(() => { if (users > 0 && !socket) connect(); }, delay);
}

/** Layout gọi khi vai trò có quyền nhận realtime; trả về hàm đóng. */
export function openRealtime(): () => void {
  users += 1;
  if (users === 1 && !socket) connect();
  return () => {
    users -= 1;
    if (users > 0) return;
    clearTimeout(timer);
    const s = socket;
    socket = null;
    retry = 0;
    s?.close();
  };
}

export function subscribeRealtime(handler: Handler, onReconnect?: () => void): () => void {
  handlers.add(handler);
  if (onReconnect) reconnectHandlers.add(onReconnect);
  return () => {
    handlers.delete(handler);
    if (onReconnect) reconnectHandlers.delete(onReconnect);
  };
}
