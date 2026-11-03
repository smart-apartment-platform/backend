import { tokens } from './tokens';

/**
 * App mobile gọi thẳng gateway (không có proxy cùng origin như Vite/nginx). Simulator iOS
 * thấy máy dev qua localhost; Android emulator dùng 10.0.2.2; điện thoại thật cần IP LAN.
 * Đặt EXPO_PUBLIC_API_URL trong mobile/.env.local để đổi.
 */
export const API_URL = process.env.EXPO_PUBLIC_API_URL ?? 'http://localhost:8080';
export const BASE = `${API_URL}/api/v1`;

/** Lỗi backend trả về theo RFC 7807 (`application/problem+json`). */
export class ApiError extends Error {
  // Khai báo trường tường minh: tsconfig bật `erasableSyntaxOnly` nên không dùng được
  // parameter property (`constructor(readonly status: number)`).
  readonly status: number;
  readonly detail: string;
  readonly title?: string;

  constructor(status: number, detail: string, title?: string) {
    super(detail);
    this.name = 'ApiError';
    this.status = status;
    this.detail = detail;
    this.title = title;
  }
}

/** Gọi khi phiên hết hiệu lực hẳn — AuthProvider đăng ký để dọn state và về màn hình đăng nhập. */
let onSessionLost: () => void = () => {};
export function setOnSessionLost(fn: () => void) {
  onSessionLost = fn;
}

async function readError(res: Response): Promise<ApiError> {
  try {
    const body = await res.json();
    return new ApiError(res.status, body.detail ?? body.message ?? res.statusText, body.title);
  } catch {
    return new ApiError(res.status, res.statusText);
  }
}

/**
 * Refresh token của hệ thống XOAY VÒNG: gọi `/auth/refresh` một lần là token cũ bị xóa
 * khỏi Redis ngay. Nếu hai request cùng gặp 401 rồi cùng gọi refresh thì request thứ hai
 * chắc chắn thất bại và đá người dùng ra ngoài oan.
 *
 * Vì vậy mọi lần refresh dùng chung MỘT promise đang bay: request đến sau chờ kết quả của
 * lần đầu thay vì tự gọi thêm.
 */
let refreshing: Promise<boolean> | null = null;

function refreshOnce(): Promise<boolean> {
  if (refreshing) return refreshing;

  refreshing = (async () => {
    const refreshToken = tokens.refresh();
    if (!refreshToken) return false;
    try {
      const res = await fetch(`${BASE}/identity/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken }),
      });
      if (!res.ok) return false;
      const data = await res.json();
      tokens.save(data.accessToken, data.refreshToken);
      return true;
    } catch {
      return false; // mất mạng — coi như chưa gia hạn được, không xóa token
    } finally {
      refreshing = null;
    }
  })();

  return refreshing;
}

type Options = {
  method?: string;
  body?: unknown;
  /** Bỏ qua header Authorization — dùng cho login/register. */
  anonymous?: boolean;
  /**
   * Header bổ sung ngoài Content-Type/Authorization (ví dụ `Idempotency-Key`). Đặt TRƯỚC
   * hai header kia trong `send()` nên không đè được chúng.
   */
  headers?: Record<string, string>;
  /** Hủy request (ví dụ hết thời gian chờ). */
  signal?: AbortSignal;
};

/**
 * Gọi API gateway. Tự gắn bearer token, tự gia hạn đúng một lần khi gặp 401.
 */
export async function apiFetch<T>(path: string, opts: Options = {}): Promise<T> {
  const { method = 'GET', body, anonymous = false, headers: extraHeaders, signal } = opts;

  const send = () => {
    const headers: Record<string, string> = { ...extraHeaders };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    const token = tokens.access();
    if (!anonymous && token) headers.Authorization = `Bearer ${token}`;
    const isFormData = body instanceof FormData;
    if (isFormData) delete headers['Content-Type'];
    return fetch(`${BASE}${path}`, {
      method,
      headers,
      signal,
      // Để browser tự thêm multipart boundary cho FormData. Tự set boundary
      // ở đây sẽ làm backend không đọc được hai file CCCD.
      body: body === undefined ? undefined : isFormData ? body : JSON.stringify(body),
    });
  };

  let res = await send();

  // Gateway giới hạn 10 req/s mỗi người dùng (burst 20): trang vừa mở bắn nhiều request một
  // lúc có thể chạm trần. GET thử lại đúng một lần sau 1 giây — lúc đó bucket đã nạp lại.
  // Không thử lại POST/PATCH/DELETE: gửi lại có thể tạo trùng (vd lập hai đơn hàng).
  if (res.status === 429 && method === 'GET') {
    await new Promise(r => setTimeout(r, 1000));
    res = await send();
  }

  // 401 có thể là token hết hạn (gia hạn được) hoặc đã bị thu hồi khi đăng xuất.
  // Thử đúng một lần. Nếu request sau refresh vẫn 401 (ví dụ identity-service vừa
  // đổi khóa JWT khi restart), phải dọn phiên ngay thay vì giữ user cũ trên màn hình.
  if (res.status === 401 && !anonymous && tokens.refresh() && await refreshOnce()) {
    res = await send();
  }

  if (res.status === 401 && !anonymous) {
    tokens.clear();
    onSessionLost();
  }

  if (!res.ok) throw await readError(res);
  if (res.status === 204) return undefined as T;
  return res.json() as Promise<T>;
}

/**
 * GET trả về nhị phân (ví dụ PDF hóa đơn). Cùng cách gắn token và gia hạn một lần khi 401
 * như `apiFetch`, nhưng trả `Blob` thay vì `res.json()`.
 */
export async function apiFetchBlob(path: string): Promise<Blob> {
  const send = () => {
    const token = tokens.access();
    return fetch(`${BASE}${path}`, { headers: token ? { Authorization: `Bearer ${token}` } : {} });
  };

  let res = await send();
  if (res.status === 401 && tokens.refresh() && await refreshOnce()) {
    res = await send();
  }
  if (res.status === 401) {
    tokens.clear();
    onSessionLost();
  }
  if (!res.ok) throw await readError(res);
  return res.blob();
}

/**
 * POST JSON và trả nguyên `Response` (để đọc luồng SSE). Cùng cách gắn token và gia hạn một
 * lần khi 401 như `apiFetch`; HTTP lỗi trước khi mở luồng → ném `ApiError` (problem detail).
 */
export async function apiFetchStream(path: string, body: unknown, signal?: AbortSignal): Promise<Response> {
  const send = () => {
    const headers: Record<string, string> = { 'Content-Type': 'application/json', Accept: 'text/event-stream' };
    const token = tokens.access();
    if (token) headers.Authorization = `Bearer ${token}`;
    return fetch(`${BASE}${path}`, { method: 'POST', headers, body: JSON.stringify(body), signal });
  };

  let res = await send();
  if (res.status === 401 && tokens.refresh() && await refreshOnce()) {
    res = await send();
  }
  if (res.status === 401) {
    tokens.clear();
    onSessionLost();
  }
  if (!res.ok) throw await readError(res);
  return res;
}
