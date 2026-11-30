// Tiện ích chung cho seed: gọi gateway thật, chậm lại cho khỏi ăn 429 (gateway 10 req/s, burst 20).
export const GATEWAY = process.env.SEED_GATEWAY ?? 'http://localhost:8080';
export const BASE = `${GATEWAY}/api/v1`;
/** Mật khẩu chung của mọi tài khoản seed — chỉ dùng cho môi trường dev. */
export const SEED_PASSWORD = 'Seed@2026';

const NGHI_MS = 130;
let lanCuoi = 0;
const nghi = ms => new Promise(r => setTimeout(r, ms));

async function goi(method, path, { token, body, raw } = {}) {
  for (let lan = 0; ; lan++) {
    const cho = lanCuoi + NGHI_MS - Date.now();
    if (cho > 0) await nghi(cho);
    lanCuoi = Date.now();
    const headers = {};
    if (token) headers.authorization = `Bearer ${token}`;
    let payload;
    if (body instanceof FormData) payload = body;
    else if (body !== undefined) { headers['content-type'] = 'application/json'; payload = JSON.stringify(body); }
    const res = await fetch(`${BASE}${path}`, { method, headers, body: payload });
    if (res.status === 429 && lan < 5) { await nghi(1000); continue; }
    if (raw) return res;
    const text = await res.text();
    const data = text ? (() => { try { return JSON.parse(text); } catch { return text; } })() : null;
    if (!res.ok) {
      const err = new Error(`${method} ${path} -> ${res.status}: ${typeof data === 'object' ? (data?.detail ?? JSON.stringify(data)) : data}`);
      err.status = res.status; err.data = data;
      throw err;
    }
    return data;
  }
}

/** Client gắn token của một người dùng. */
export function client(token) {
  return {
    token,
    get: (p, o) => goi('GET', p, { ...o, token }),
    post: (p, body, o) => goi('POST', p, { ...o, body, token }),
    put: (p, body, o) => goi('PUT', p, { ...o, body, token }),
    patch: (p, body, o) => goi('PATCH', p, { ...o, body, token }),
    del: (p, o) => goi('DELETE', p, { ...o, token }),
  };
}

export async function login(username, password = SEED_PASSWORD) {
  // Đăng nhập có hạn mức riêng chặt hơn: gặp 429 thì chờ lâu rồi thử lại.
  for (let lan = 0; ; lan++) {
    try {
      const t = await goi('POST', '/identity/auth/login', { body: { username, password } });
      return client(t.accessToken);
    } catch (e) {
      if (e.status !== 429 || lan >= 10) throw e;
      await nghi(6000);
    }
  }
}

/** Kéo mọi trang của endpoint phân trang `{items,total,pages}`; endpoint trả mảng thì trả nguyên. */
export async function all(api, path) {
  const sep = path.includes('?') ? '&' : '?';
  const first = await api.get(`${path}${sep}size=200&page=0`);
  if (Array.isArray(first)) return first;
  const items = [...(first.items ?? [])];
  for (let p = 1; p < (first.pages ?? 1); p++) items.push(...(await api.get(`${path}${sep}size=200&page=${p}`)).items);
  return items;
}

/** Tìm bản ghi đã có (theo `match`), chưa có thì tạo — chạy seed nhiều lần không nhân đôi. */
export async function ensure(label, existing, match, create) {
  const found = existing.find(match);
  if (found) return found;
  const made = await create();
  log(`+ ${label}`);
  return made;
}

/** Chạy một bước, lỗi thì ghi lại và đi tiếp — một endpoint hỏng không chặn cả seed. */
export const loi = [];
export async function step(label, fn) {
  try { return await fn(); }
  catch (e) { loi.push(`${label}: ${e.message}`); log(`! ${label}: ${e.message}`); return undefined; }
}

export function log(msg) { console.log(msg); }

export const ngay = (offsetDays = 0) => {
  const d = new Date(); d.setDate(d.getDate() + offsetDays);
  return d.toISOString().slice(0, 10);
};
export const luc = (offsetDays = 0, hour = 9, minute = 0) => {
  const d = new Date(); d.setDate(d.getDate() + offsetDays); d.setHours(hour, minute, 0, 0);
  return d.toISOString();
};
