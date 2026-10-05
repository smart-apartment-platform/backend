# Khẩn cấp — Lát 2: Frontend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cư dân bấm SOS theo loại; bảo vệ và quản lý thấy banner đỏ ở mọi trang trong ≤3 giây (bảo vệ có còi + nút Tiếp nhận/Đã xử lý); tab/trang lịch sử khẩn cấp có thời gian phản hồi và xử lý.

**Architecture:** Một module `src/components/emergency/` gồm: API (`api/emergency.ts`), bảng nhãn/màu theo loại, hook còi Web Audio, `EmergencyAlertBar` (gắn vào `Layout`, poll 3s), `EmergencyBoard` (lịch sử, dùng chung cho bảo vệ và quản lý), `ResidentSosPanel` (gắn vào tổng quan cư dân). Không thêm thư viện.

**Tech Stack:** React 19, TypeScript, react-router-dom 7, lucide-react, CSS thuần trong `src/index.css`, `apiFetch` (`src/api/client.ts`).

**Spec:** `docs/superpowers/specs/2026-10-05-khan-cap-design.md` (repo backend). **Phụ thuộc:** Lát 1 backend đã chạy được (`2026-10-05-khan-cap-lat1-be.md`).

## Global Constraints

- Repo: `/Users/mac/smart-apartment-platform/frontend` (repo git RIÊNG). Làm trên nhánh `feat/khan-cap` tạo từ nhánh chính của repo đó. Phiên Claude đang khóa trong worktree backend → trước khi chạy git ở frontend phải `ExitWorktree` (action `keep`) hoặc để người dùng chạy lệnh git.
- API (tiền tố `/api/v1` do `apiFetch` tự thêm):
  - `POST /residence/resident/emergencies` `{type, note?}` → `Emergency`; 409 khi đã có ca mở
  - `GET /residence/resident/emergencies/active` → `Emergency` hoặc 204 (`apiFetch` trả `undefined`)
  - `POST /residence/resident/emergencies/{id}/cancel`
  - `GET /residence/emergencies/active` → `Emergency[]` (server đã sắp: NEW trước, chờ lâu nhất trước)
  - `GET /residence/emergencies?status=&page=&size=` → `PageResponse<Emergency>` (`items, page, size, total, pages`)
  - `POST /residence/emergencies/{id}/acknowledge`, `POST /residence/emergencies/{id}/resolve` `{note?}`
- Nhãn loại: FIRE "Cháy", MEDICAL "Y tế", SECURITY "An ninh", GAS_LEAK "Rò rỉ gas", OTHER "Khác".
- Banner: SECURITY và MANAGER, mọi trang, poll 3000 ms. Còi + tiêu đề nhấp nháy + nút thao tác: chỉ SECURITY.
- Thẻ trạng thái cư dân: poll 5000 ms.
- Chữ giao diện tiếng Việt có dấu; comment tiếng Việt có dấu (như file FE xung quanh).
- Kiểm chứng: `npm run build` và `npm run lint` sạch (repo không có test runner FE), rồi chạy thật trên trình duyệt (Task 6).
- Commit: `feat:[FE][<Area>] <tóm tắt không dấu>` + `Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>`.

## File Structure

| File | Trách nhiệm |
|---|---|
| Create `src/api/emergency.ts` | Kiểu + lời gọi API |
| Create `src/components/emergency/emergencyText.ts` | Nhãn, icon, màu theo loại; định dạng thời lượng/vị trí |
| Create `src/components/emergency/useSiren.ts` | Còi Web Audio lặp, phát hiện bị chặn autoplay |
| Create `src/components/emergency/EmergencyAlertBar.tsx` | Banner toàn cục + tiếp nhận/đóng ca |
| Create `src/components/emergency/EmergencyBoard.tsx` | Bảng lịch sử có lọc trạng thái |
| Create `src/components/emergency/ResidentSosPanel.tsx` | Nút SOS, chọn loại, xác nhận, thẻ trạng thái |
| Create `src/pages/security/KhanCapTab.tsx` | Tab bảo vệ bọc `EmergencyBoard` |
| Create `src/pages/EmergencyPage.tsx` | Trang quản lý bọc `EmergencyBoard` |
| Modify `src/index.css` | Lớp `.emergency-*` |
| Modify `src/components/Layout.tsx` | Gắn banner, mục sidebar |
| Modify `src/App.tsx`, `src/auth/permissions.ts` | Route `/security/khan-cap`, `/emergencies` |
| Modify `src/pages/ResidentPortalPage.tsx` | Gắn `ResidentSosPanel` vào `Dashboard` |

---

### Task 0: Nhánh frontend

- [ ] **Step 1:** Trong `/Users/mac/smart-apartment-platform/frontend`: `git status` phải sạch; `git switch -c feat/khan-cap`.
- [ ] **Step 2:** `npm run build && npm run lint` → ghi nhận baseline sạch (nếu đã có lỗi sẵn, ghi lại để không nhầm là do mình).

---

### Task 1: API + nhãn + CSS

**Files:**
- Create: `src/api/emergency.ts`
- Create: `src/components/emergency/emergencyText.ts`
- Modify: `src/index.css` (thêm vào cuối file)

**Interfaces:**
- Produces:
  - `type EmergencyType = 'FIRE' | 'MEDICAL' | 'SECURITY' | 'GAS_LEAK' | 'OTHER'`
  - `type EmergencyStatus = 'NEW' | 'ACKNOWLEDGED' | 'RESOLVED' | 'CANCELLED'`
  - `interface Emergency { id; type; note; apartmentCode; block; floor; reporterName; reporterPhone; status; createdAt; acknowledgedAt; resolvedAt; cancelledAt; resolutionNote; responseSeconds; handleSeconds }`
  - `emergencyApi.{raise, current, cancel, active, history, acknowledge, resolve}`
  - `EMERGENCY_TYPES: EmergencyType[]`, `typeLabel(t)`, `TypeIcon` (map loại → component icon), `isSevere(t)`, `statusLabel(s)`, `locationText(e)`, `durationText(seconds)`, `clockText(iso)`

- [ ] **Step 1: `src/api/emergency.ts`**

```ts
import { apiFetch } from './client';

export type EmergencyType = 'FIRE' | 'MEDICAL' | 'SECURITY' | 'GAS_LEAK' | 'OTHER';
export type EmergencyStatus = 'NEW' | 'ACKNOWLEDGED' | 'RESOLVED' | 'CANCELLED';

export interface Emergency {
  id: string;
  type: EmergencyType;
  note: string | null;
  apartmentCode: string;
  block: string | null;
  floor: number | null;
  reporterName: string;
  reporterPhone: string | null;
  status: EmergencyStatus;
  createdAt: string;
  acknowledgedAt: string | null;
  resolvedAt: string | null;
  cancelledAt: string | null;
  resolutionNote: string | null;
  responseSeconds: number | null;
  handleSeconds: number | null;
}

export interface EmergencyPage { items: Emergency[]; page: number; size: number; total: number; pages: number }

export const emergencyApi = {
  // Cư dân — căn hộ/vị trí server tự lấy từ hồ sơ, không gửi lên.
  raise: (type: EmergencyType, note: string) =>
    apiFetch<Emergency>('/residence/resident/emergencies', { method: 'POST', body: { type, note: note.trim() || null } }),
  /** 204 khi không có ca nào cần hiện → `undefined`. */
  current: () => apiFetch<Emergency | undefined>('/residence/resident/emergencies/active'),
  cancel: (id: string) => apiFetch<Emergency>(`/residence/resident/emergencies/${id}/cancel`, { method: 'POST' }),

  // Bảo vệ + quản lý (đọc); chỉ bảo vệ gọi được hai lệnh ghi — gateway chặn quản lý.
  active: () => apiFetch<Emergency[]>('/residence/emergencies/active'),
  history: (status: EmergencyStatus | '', page: number) =>
    apiFetch<EmergencyPage>(`/residence/emergencies?page=${page}&size=20${status ? `&status=${status}` : ''}`),
  acknowledge: (id: string) => apiFetch<Emergency>(`/residence/emergencies/${id}/acknowledge`, { method: 'POST' }),
  resolve: (id: string, note: string) =>
    apiFetch<Emergency>(`/residence/emergencies/${id}/resolve`, { method: 'POST', body: { note: note.trim() || null } }),
};
```

- [ ] **Step 2: `src/components/emergency/emergencyText.ts`**

```ts
import { AlertTriangle, Flame, HeartPulse, ShieldAlert, Wind } from 'lucide-react';
import type { Emergency, EmergencyStatus, EmergencyType } from '../../api/emergency';

export const EMERGENCY_TYPES: EmergencyType[] = ['FIRE', 'MEDICAL', 'SECURITY', 'GAS_LEAK', 'OTHER'];

const LABEL: Record<EmergencyType, string> = {
  FIRE: 'Cháy', MEDICAL: 'Y tế', SECURITY: 'An ninh', GAS_LEAK: 'Rò rỉ gas', OTHER: 'Khác',
};
export function typeLabel(type: EmergencyType) { return LABEL[type]; }

export const TypeIcon: Record<EmergencyType, typeof Flame> = {
  FIRE: Flame, MEDICAL: HeartPulse, SECURITY: ShieldAlert, GAS_LEAK: Wind, OTHER: AlertTriangle,
};

/** Cháy và rò gas lan nhanh, ảnh hưởng cả tầng — tô đậm nhất trên banner. */
export function isSevere(type: EmergencyType) { return type === 'FIRE' || type === 'GAS_LEAK'; }

const STATUS: Record<EmergencyStatus, string> = {
  NEW: 'Chờ tiếp nhận', ACKNOWLEDGED: 'Đang xử lý', RESOLVED: 'Đã xử lý', CANCELLED: 'Đã hủy',
};
export function statusLabel(status: EmergencyStatus) { return STATUS[status]; }

export function locationText(e: Pick<Emergency, 'apartmentCode' | 'block' | 'floor'>) {
  return [e.apartmentCode, e.block && `Block ${e.block}`, e.floor != null && `Tầng ${e.floor}`].filter(Boolean).join(' · ');
}

/** 83 → "1:23"; 3725 → "1 giờ 2 phút". */
export function durationText(seconds: number | null) {
  if (seconds == null) return '—';
  if (seconds >= 3600) return `${Math.floor(seconds / 3600)} giờ ${Math.floor((seconds % 3600) / 60)} phút`;
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

export function clockText(iso: string | null) {
  return iso ? new Date(iso).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }) : '—';
}
```

- [ ] **Step 3: CSS — thêm vào cuối `src/index.css`**

```css
/* ===== Khẩn cấp ===== */
.emergency-bar { position: sticky; top: 0; z-index: 60; display: grid; gap: .5rem; padding: .75rem 1rem; background: #b91c1c; color: #fff; box-shadow: 0 6px 24px rgba(185, 28, 28, .45); animation: emergency-pulse 1.2s ease-in-out infinite; }
.emergency-row { display: flex; align-items: center; gap: .9rem; flex-wrap: wrap; padding: .55rem .75rem; border-radius: var(--radius-md); background: rgba(0, 0, 0, .18); }
.emergency-row.severe { background: #7f1d1d; outline: 2px solid #fecaca; }
.emergency-row .loc { font-size: 1.25rem; font-weight: 800; letter-spacing: .02em; }
.emergency-row .meta { font-size: .85rem; opacity: .95; }
.emergency-row .wait { margin-left: auto; font-variant-numeric: tabular-nums; font-weight: 700; }
.emergency-row a { color: #fff; text-decoration: underline; }
.emergency-btn { background: #fff; color: #b91c1c; border: none; border-radius: var(--radius-md); padding: .5rem 1rem; font-weight: 800; cursor: pointer; }
.emergency-btn:disabled { opacity: .6; cursor: wait; }
.emergency-ack { position: sticky; top: 0; z-index: 59; display: grid; gap: .35rem; padding: .5rem 1rem; background: #fef3c7; color: #78350f; border-bottom: 2px solid #f59e0b; }
.emergency-ack .emergency-row { background: transparent; padding: .25rem 0; }
.emergency-ack .emergency-btn { background: #b45309; color: #fff; }
.emergency-sos { width: 100%; display: flex; align-items: center; justify-content: center; gap: .75rem; padding: 1.1rem; border: none; border-radius: var(--radius-lg, 16px); background: #dc2626; color: #fff; font-size: 1.2rem; font-weight: 800; cursor: pointer; box-shadow: 0 8px 24px rgba(220, 38, 38, .35); }
.emergency-type-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(130px, 1fr)); gap: .75rem; }
.emergency-type { display: grid; justify-items: center; gap: .4rem; padding: 1rem .5rem; border-radius: var(--radius-md); border: 2px solid var(--surface-border); background: var(--surface-color, transparent); color: var(--text-primary); font-weight: 700; cursor: pointer; }
.emergency-type.selected { border-color: #dc2626; background: rgba(220, 38, 38, .12); }
@keyframes emergency-pulse { 0%, 100% { background: #b91c1c; } 50% { background: #dc2626; } }
@media (prefers-reduced-motion: reduce) { .emergency-bar { animation: none; } }
```

- [ ] **Step 4: Build + lint**

Run: `npm run build && npm run lint`
Expected: thành công, không lỗi mới.

- [ ] **Step 5: Commit**

```bash
git add src/api/emergency.ts src/components/emergency/emergencyText.ts src/index.css
git commit -m "feat:[FE][KhanCap] API, nhan va giao dien co ban cho khan cap

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: Còi + banner toàn cục trong Layout

**Files:**
- Create: `src/components/emergency/useSiren.ts`
- Create: `src/components/emergency/EmergencyAlertBar.tsx`
- Modify: `src/components/Layout.tsx`

**Interfaces:**
- Consumes: Task 1 (`emergencyApi.active/acknowledge/resolve`, `typeLabel`, `TypeIcon`, `isSevere`, `locationText`, `durationText`).
- Produces: `useSiren(active: boolean): { blocked: boolean; enable: () => void }`; `<EmergencyAlertBar canAct={boolean} />` (canAct = SECURITY: còi, nhấp nháy tiêu đề, nút thao tác).

- [ ] **Step 1: `useSiren.ts`**

```ts
import { useCallback, useEffect, useRef, useState } from 'react';

/**
 * Còi hai tông lặp mỗi 1,5 giây khi `active`, tự tạo bằng Web Audio — không cần file âm thanh.
 *
 * Trình duyệt chặn phát âm thanh khi người dùng chưa tương tác với trang (ví dụ bảo vệ F5 rồi
 * để đó). Khi đó AudioContext kẹt ở `suspended`: trả `blocked = true` để banner hiện nút
 * "Bật âm thanh cảnh báo" — `enable()` gọi trong sự kiện click nên được phép `resume()`.
 */
export function useSiren(active: boolean) {
  const ctxRef = useRef<AudioContext | null>(null);
  const [blocked, setBlocked] = useState(false);

  useEffect(() => {
    if (!active) { setBlocked(false); return; }
    const ctx = ctxRef.current ?? (ctxRef.current = new AudioContext());

    const beep = () => {
      if (ctx.state !== 'running') {
        void ctx.resume().catch(() => undefined).finally(() => setBlocked(ctx.state !== 'running'));
        return;
      }
      setBlocked(false);
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      const t = ctx.currentTime;
      osc.type = 'square';
      osc.frequency.setValueAtTime(880, t);
      osc.frequency.setValueAtTime(660, t + 0.35);
      gain.gain.setValueAtTime(0.12, t);
      osc.connect(gain).connect(ctx.destination);
      osc.start(t);
      osc.stop(t + 0.7);
    };

    beep();
    const timer = window.setInterval(beep, 1500);
    return () => window.clearInterval(timer);
  }, [active]);

  const enable = useCallback(() => {
    const ctx = ctxRef.current ?? (ctxRef.current = new AudioContext());
    void ctx.resume().then(() => setBlocked(false));
  }, []);

  return { blocked, enable };
}
```

- [ ] **Step 2: `EmergencyAlertBar.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { Phone, Volume2, WifiOff } from 'lucide-react';
import { emergencyApi, type Emergency } from '../../api/emergency';
import { ApiError } from '../../api/client';
import { TypeIcon, durationText, isSevere, locationText, typeLabel } from './emergencyText';
import { useSiren } from './useSiren';

const POLL_MS = 3000;

/**
 * Banner khẩn cấp ở MỌI trang cho bảo vệ và quản lý (spec 2026-10-05 mục 6.1).
 *
 * Poll 3 giây thay cho WebSocket (chưa có). Mất mạng thì GIỮ danh sách cũ và chỉ báo
 * "mất kết nối": cảnh báo cháy biến mất vì một lần poll lỗi còn tệ hơn hiện thông tin cũ.
 */
export function EmergencyAlertBar({ canAct }: { canAct: boolean }) {
  const [items, setItems] = useState<Emergency[]>([]);
  const [offline, setOffline] = useState(false);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [resolving, setResolving] = useState<{ id: string; note: string } | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [now, setNow] = useState(() => Date.now());

  const load = useCallback(async () => {
    try { setItems(await emergencyApi.active()); setOffline(false); }
    catch { setOffline(true); }
  }, []);

  useEffect(() => {
    void load();
    const poll = window.setInterval(() => void load(), POLL_MS);
    const tick = window.setInterval(() => setNow(Date.now()), 1000);
    return () => { window.clearInterval(poll); window.clearInterval(tick); };
  }, [load]);

  const waiting = items.filter(e => e.status === 'NEW');
  const handling = items.filter(e => e.status === 'ACKNOWLEDGED');
  const siren = useSiren(canAct && waiting.length > 0);

  // Tab đang ẩn sau cửa sổ khác vẫn phải gây chú ý: nhấp nháy tiêu đề.
  useEffect(() => {
    if (!canAct || waiting.length === 0) return;
    const original = document.title;
    let on = false;
    const timer = window.setInterval(() => { on = !on; document.title = on ? '🚨 KHẨN CẤP' : original; }, 1000);
    return () => { window.clearInterval(timer); document.title = original; };
  }, [canAct, waiting.length]);

  async function act(id: string, run: () => Promise<unknown>) {
    setBusyId(id); setError(null);
    try { await run(); setResolving(null); }
    catch (err) { setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.'); }
    finally { setBusyId(null); void load(); }
  }

  if (items.length === 0 && !offline) return null;

  return <>
    {waiting.length > 0 && <div className="emergency-bar" role="alert" aria-live="assertive">
      <div style={{ display: 'flex', alignItems: 'center', gap: '.75rem', fontWeight: 800 }}>
        🚨 KHẨN CẤP — {waiting.length} ca chờ tiếp nhận
        {offline && <span style={{ display: 'inline-flex', alignItems: 'center', gap: '.3rem', fontWeight: 500, fontSize: '.8rem' }}><WifiOff className="w-4 h-4" /> mất kết nối, đang thử lại</span>}
        {canAct && siren.blocked && <button className="emergency-btn" style={{ marginLeft: 'auto' }} onClick={siren.enable}><Volume2 className="w-4 h-4" /> Bật âm thanh cảnh báo</button>}
      </div>
      {waiting.map(e => <Row key={e.id} e={e} now={now} action={canAct && <button className="emergency-btn" disabled={busyId === e.id} onClick={() => void act(e.id, () => emergencyApi.acknowledge(e.id))}>Tiếp nhận</button>} />)}
      {error && <div style={{ fontWeight: 600 }}>{error}</div>}
    </div>}
    {handling.length > 0 && <div className="emergency-ack">
      {handling.map(e => <Row key={e.id} e={e} now={now} prefix="Đang xử lý:" action={canAct && (resolving?.id === e.id
        ? <span style={{ display: 'inline-flex', gap: '.4rem' }}><input className="form-input" style={{ padding: '.35rem .5rem' }} placeholder="Ghi chú xử lý (không bắt buộc)" value={resolving.note} onChange={ev => setResolving({ id: e.id, note: ev.target.value })} /><button className="emergency-btn" disabled={busyId === e.id} onClick={() => void act(e.id, () => emergencyApi.resolve(e.id, resolving.note))}>Xác nhận</button><button className="btn btn-secondary" onClick={() => setResolving(null)}>Hủy</button></span>
        : <button className="emergency-btn" onClick={() => setResolving({ id: e.id, note: '' })}>Đã xử lý</button>)} />)}
      {waiting.length === 0 && error && <div style={{ fontWeight: 600 }}>{error}</div>}
    </div>}
  </>;
}

function Row({ e, now, action, prefix }: { e: Emergency; now: number; action: React.ReactNode; prefix?: string }) {
  const Icon = TypeIcon[e.type];
  const waitedSeconds = Math.max(0, Math.floor((now - new Date(e.createdAt).getTime()) / 1000));
  return <div className={`emergency-row ${isSevere(e.type) && e.status === 'NEW' ? 'severe' : ''}`}>
    <Icon className="w-6 h-6" />
    <div>
      <div className="loc">{prefix && <span style={{ fontWeight: 600, fontSize: '.9rem', marginRight: '.4rem' }}>{prefix}</span>}{typeLabel(e.type).toUpperCase()} — {locationText(e)}</div>
      <div className="meta">
        {e.reporterName}
        {e.reporterPhone && <> · <a href={`tel:${e.reporterPhone}`}><Phone className="w-3 h-3" style={{ display: 'inline' }} /> {e.reporterPhone}</a></>}
        {e.note && <> · “{e.note}”</>}
      </div>
    </div>
    <span className="wait">{e.status === 'NEW' ? 'đã chờ' : 'từ lúc báo'} {durationText(waitedSeconds)}</span>
    {action}
  </div>;
}
```

- [ ] **Step 3: Gắn vào `Layout.tsx`**

Thêm import (sau dòng `import { canSee } from '../auth/permissions';`):

```tsx
import { EmergencyAlertBar } from './emergency/EmergencyAlertBar';
```

Ngay trước dòng `return (` của `Layout`, thêm:

```tsx
  // Khẩn cấp: bảo vệ xử lý (còi + nút), quản lý chỉ được báo (spec 2026-10-05 mục 6.1).
  const roles = user?.roles ?? [];
  const isGuard = roles.includes('SECURITY');
  const showEmergency = isGuard || roles.includes('MANAGER');
```

Thay:

```tsx
      <main className="main-content">
        <header className="top-header">
```

bằng:

```tsx
      <main className="main-content">
        {showEmergency && <EmergencyAlertBar canAct={isGuard} />}
        <header className="top-header">
```

- [ ] **Step 4: Build + lint**

Run: `npm run build && npm run lint`
Expected: sạch. Lỗi `React.ReactNode` chưa có namespace → đổi thành `import type { ReactNode } from 'react'` và dùng `ReactNode`.

- [ ] **Step 5: Commit**

```bash
git add src/components/emergency/useSiren.ts src/components/emergency/EmergencyAlertBar.tsx src/components/Layout.tsx
git commit -m "feat:[FE][KhanCap] Banner khan cap toan cuc kem coi cho bao ve

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: Bảng lịch sử — tab bảo vệ + trang quản lý

**Files:**
- Create: `src/components/emergency/EmergencyBoard.tsx`
- Create: `src/pages/security/KhanCapTab.tsx`
- Create: `src/pages/EmergencyPage.tsx`
- Modify: `src/App.tsx`, `src/auth/permissions.ts`, `src/components/Layout.tsx`

**Interfaces:**
- Consumes: Task 1 (`emergencyApi.history`, `statusLabel`, `typeLabel`, `locationText`, `durationText`), `useSecurityOutlet` (`src/pages/security/shared.ts`).
- Produces: `<EmergencyBoard refreshKey?={number} />`; route `/security/khan-cap` (SECURITY), `/emergencies` (ADMIN, MANAGER).

- [ ] **Step 1: `EmergencyBoard.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { Siren } from 'lucide-react';
import { emergencyApi, type EmergencyPage, type EmergencyStatus } from '../../api/emergency';
import { ApiError } from '../../api/client';
import { durationText, locationText, statusLabel, typeLabel } from './emergencyText';

const FILTERS: Array<{ value: EmergencyStatus | ''; label: string }> = [
  { value: '', label: 'Tất cả' }, { value: 'NEW', label: 'Chờ tiếp nhận' }, { value: 'ACKNOWLEDGED', label: 'Đang xử lý' },
  { value: 'RESOLVED', label: 'Đã xử lý' }, { value: 'CANCELLED', label: 'Đã hủy' },
];

/**
 * Lịch sử ca khẩn cấp, dùng chung cho bảo vệ và quản lý. Chỉ đọc: thao tác tiếp nhận/đóng ca
 * nằm ở banner toàn cục để bảo vệ không phải tìm trong bảng lúc gấp.
 */
export function EmergencyBoard({ refreshKey = 0 }: { refreshKey?: number }) {
  const [status, setStatus] = useState<EmergencyStatus | ''>('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<EmergencyPage | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try { setData(await emergencyApi.history(status, page)); setError(null); }
    catch (err) { setError(err instanceof ApiError ? err.detail : 'Không kết nối được máy chủ.'); }
  }, [status, page]);

  useEffect(() => {
    void load();
    const timer = window.setInterval(() => void load(), 10_000);
    return () => window.clearInterval(timer);
  }, [load, refreshKey]);

  return <section className="glass-panel" style={{ padding: '1.25rem', display: 'grid', gap: '1rem' }}>
    <div style={{ display: 'flex', alignItems: 'center', gap: '.75rem', flexWrap: 'wrap' }}>
      <h2 style={{ display: 'flex', alignItems: 'center', gap: '.55rem', fontSize: '1.05rem' }}><Siren className="w-4 h-4" style={{ color: 'var(--danger-color)' }} /> Ca khẩn cấp</h2>
      <select aria-label="Lọc trạng thái" className="form-input" style={{ width: 180, marginLeft: 'auto' }} value={status} onChange={e => { setStatus(e.target.value as EmergencyStatus | ''); setPage(0); }}>
        {FILTERS.map(f => <option key={f.value} value={f.value}>{f.label}</option>)}
      </select>
    </div>
    {error && <div role="alert" style={{ color: 'var(--danger-color)' }}>{error}</div>}
    <div style={{ overflowX: 'auto' }}>
      <table className="data-table" style={{ width: '100%' }}>
        <thead><tr><th>Lúc báo</th><th>Loại</th><th>Vị trí</th><th>Người báo</th><th>Trạng thái</th><th>Phản hồi</th><th>Xử lý</th><th>Ghi chú</th></tr></thead>
        <tbody>
          {data?.items.map(e => <tr key={e.id}>
            <td>{new Date(e.createdAt).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' })}</td>
            <td><b style={{ color: e.type === 'FIRE' || e.type === 'GAS_LEAK' ? 'var(--danger-color)' : undefined }}>{typeLabel(e.type)}</b></td>
            <td>{locationText(e)}</td>
            <td>{e.reporterName}{e.reporterPhone && <small style={{ display: 'block', color: 'var(--text-muted)' }}>{e.reporterPhone}</small>}</td>
            <td>{statusLabel(e.status)}</td>
            <td>{durationText(e.responseSeconds)}</td>
            <td>{durationText(e.handleSeconds)}</td>
            <td>{[e.note, e.resolutionNote].filter(Boolean).join(' — ') || '—'}</td>
          </tr>)}
          {data && data.items.length === 0 && <tr><td colSpan={8} style={{ color: 'var(--text-muted)' }}>Chưa có ca khẩn cấp nào.</td></tr>}
        </tbody>
      </table>
    </div>
    {data && data.pages > 1 && <div style={{ display: 'flex', gap: '.5rem', justifyContent: 'flex-end', alignItems: 'center' }}>
      <button className="btn btn-secondary" disabled={page === 0} onClick={() => setPage(p => p - 1)}>Trước</button>
      <span style={{ fontSize: '.85rem' }}>Trang {page + 1}/{data.pages}</span>
      <button className="btn btn-secondary" disabled={page + 1 >= data.pages} onClick={() => setPage(p => p + 1)}>Sau</button>
    </div>}
  </section>;
}
```

(Trước khi viết, `grep -n "data-table" src/index.css` — nếu lớp này không tồn tại, dùng lớp bảng mà `LichSuTab.tsx` đang dùng.)

- [ ] **Step 2: `KhanCapTab.tsx` và `EmergencyPage.tsx`**

`src/pages/security/KhanCapTab.tsx`:

```tsx
import { EmergencyBoard } from '../../components/emergency/EmergencyBoard';
import { useSecurityOutlet } from './shared';

export function KhanCapTab() {
  const { refreshKey } = useSecurityOutlet();
  return <EmergencyBoard refreshKey={refreshKey} />;
}
```

`src/pages/EmergencyPage.tsx`:

```tsx
import { EmergencyBoard } from '../components/emergency/EmergencyBoard';

/** Quản lý: chỉ xem lịch sử và thời gian phản hồi — bảo vệ là người xử lý tại chỗ. */
export function EmergencyPage() {
  return <div className="fade-in" style={{ display: 'grid', gap: '1.25rem' }}>
    <div><h1 style={{ fontSize: '1.375rem', fontWeight: 700, marginBottom: '.25rem' }}>Khẩn cấp</h1><p style={{ color: 'var(--text-muted)', fontSize: '.875rem' }}>Các ca cư dân báo khẩn cấp, thời gian bảo vệ phản hồi và xử lý.</p></div>
    <EmergencyBoard />
  </div>;
}
```

- [ ] **Step 3: Route + quyền + sidebar**

`src/auth/permissions.ts` — trong `ROUTE_ROLES`, sau dòng `'/operations': ['MANAGER'],` thêm:

```ts
  // Bảo vệ xem lịch sử ở tab /security/khan-cap; trang này cho ban quản lý (gateway cho GET).
  '/emergencies': ['ADMIN', 'MANAGER'],
```

`src/App.tsx`:
- Import: `import { KhanCapTab } from './pages/security/KhanCapTab';` (cạnh các import tab khác) và `import { EmergencyPage } from './pages/EmergencyPage';`.
- Trong khối `<Route path="security" ...>`, thêm ngay sau `<Route index element={<TongQuanTab />} />`:

```tsx
          <Route path="khan-cap" element={<KhanCapTab />} />
```

- Sau dòng route `operations`, thêm:

```tsx
        <Route path="emergencies" element={<RequireRole><EmergencyPage /></RequireRole>} />
```

`src/components/Layout.tsx`:
- Thêm `Siren` vào danh sách import từ `lucide-react`.
- Trong `securityChildren`, chèn làm phần tử thứ hai (ngay sau "Tổng quan"):

```tsx
    { path: '/security/khan-cap', label: 'Khẩn cấp', icon: Siren },
```

- Trong `navItems`, ngay sau mục `/operations`:

```tsx
    { path: '/emergencies', icon: Siren, label: 'Khẩn cấp' },
```

- [ ] **Step 4: Build + lint**

Run: `npm run build && npm run lint`
Expected: sạch.

- [ ] **Step 5: Commit**

```bash
git add src/components/emergency/EmergencyBoard.tsx src/pages/security/KhanCapTab.tsx src/pages/EmergencyPage.tsx src/App.tsx src/auth/permissions.ts src/components/Layout.tsx
git commit -m "feat:[FE][KhanCap] Tab khan cap cho bao ve va trang lich su cho quan ly

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: Nút SOS của cư dân

**Files:**
- Create: `src/components/emergency/ResidentSosPanel.tsx`
- Modify: `src/pages/ResidentPortalPage.tsx` (hàm `Dashboard`, dòng ~41)

**Interfaces:**
- Consumes: Task 1 (`emergencyApi.raise/current/cancel`, `EMERGENCY_TYPES`, `TypeIcon`, `typeLabel`, `clockText`).
- Produces: `<ResidentSosPanel />` (tự lấy dữ liệu, không prop).

- [ ] **Step 1: `ResidentSosPanel.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { CheckCircle2, Siren, X } from 'lucide-react';
import { emergencyApi, type Emergency, type EmergencyType } from '../../api/emergency';
import { ApiError } from '../../api/client';
import { EMERGENCY_TYPES, TypeIcon, clockText, typeLabel } from './emergencyText';

const POLL_MS = 5000;

/**
 * Nút báo khẩn cấp ở tổng quan cư dân (spec 2026-10-05 mục 6.3): chọn loại → xác nhận → gửi.
 * Bước xác nhận riêng để một cú chạm nhầm không làm còi kêu ở chốt bảo vệ.
 */
export function ResidentSosPanel() {
  const [current, setCurrent] = useState<Emergency | null>(null);
  const [picking, setPicking] = useState(false);
  const [type, setType] = useState<EmergencyType | null>(null);
  const [note, setNote] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    try { setCurrent((await emergencyApi.current()) ?? null); } catch { /* giữ trạng thái cũ, thử lại lần poll sau */ }
  }, []);

  useEffect(() => {
    void load();
    const timer = window.setInterval(() => void load(), POLL_MS);
    return () => window.clearInterval(timer);
  }, [load]);

  async function send() {
    if (!type) return;
    setSending(true); setError(null);
    try {
      setCurrent(await emergencyApi.raise(type, note));
      setPicking(false); setType(null); setNote('');
    } catch (err) {
      // 409: đã có ca đang mở — hiện luôn ca đó thay vì báo lỗi.
      if (err instanceof ApiError && err.status === 409) { setPicking(false); await load(); }
      else setError(err instanceof ApiError ? err.detail : 'Không gửi được. Hãy gọi trực tiếp bảo vệ!');
    } finally { setSending(false); }
  }

  async function cancel() {
    if (!current || !window.confirm('Hủy báo khẩn cấp (báo nhầm)?')) return;
    try { setCurrent(await emergencyApi.cancel(current.id)); }
    catch (err) { setError(err instanceof ApiError ? err.detail : 'Không hủy được.'); await load(); }
  }

  const open = current && (current.status === 'NEW' || current.status === 'ACKNOWLEDGED');

  return <section className="glass-panel" style={{ padding: '1.25rem', display: 'grid', gap: '1rem', marginBottom: '1.25rem' }}>
    {current && <StatusCard e={current} onCancel={cancel} />}
    {!open && !picking && <button className="emergency-sos" onClick={() => { setPicking(true); setError(null); }}><Siren className="w-6 h-6" /> KHẨN CẤP</button>}
    {!open && picking && <div style={{ display: 'grid', gap: '.85rem' }}>
      <div style={{ display: 'flex', alignItems: 'center' }}><b>Chọn loại khẩn cấp</b><button className="btn-icon" style={{ marginLeft: 'auto' }} aria-label="Đóng" onClick={() => { setPicking(false); setType(null); }}><X className="w-5 h-5" /></button></div>
      <div className="emergency-type-grid">
        {EMERGENCY_TYPES.map(t => { const Icon = TypeIcon[t]; return <button key={t} className={`emergency-type ${type === t ? 'selected' : ''}`} onClick={() => setType(t)}><Icon className="w-7 h-7" />{typeLabel(t)}</button>; })}
      </div>
      <label className="form-group">Vị trí cụ thể (không bắt buộc — mặc định là căn hộ của bạn)<input className="form-input" maxLength={500} value={note} onChange={e => setNote(e.target.value)} placeholder="Ví dụ: hầm B2, hành lang tầng 5" /></label>
      <button className="emergency-sos" disabled={!type || sending} onClick={() => void send()}>{sending ? 'Đang gửi…' : type ? `GỬI BÁO ${typeLabel(type).toUpperCase()}` : 'Chọn loại để gửi'}</button>
    </div>}
    {error && <div role="alert" style={{ color: 'var(--danger-color)', fontWeight: 600 }}>{error}</div>}
  </section>;
}

function StatusCard({ e, onCancel }: { e: Emergency; onCancel: () => void }) {
  const Icon = TypeIcon[e.type];
  const text = {
    NEW: 'Đã gửi — đang chờ bảo vệ tiếp nhận…',
    ACKNOWLEDGED: `Bảo vệ đã tiếp nhận lúc ${clockText(e.acknowledgedAt)} — đang đến hỗ trợ.`,
    RESOLVED: `Đã xử lý lúc ${clockText(e.resolvedAt)}.${e.resolutionNote ? ` ${e.resolutionNote}` : ''}`,
    CANCELLED: `Đã hủy lúc ${clockText(e.cancelledAt)}.`,
  }[e.status];
  const color = e.status === 'NEW' ? 'var(--danger-color)' : e.status === 'ACKNOWLEDGED' ? 'var(--warning-color)' : 'var(--success-color)';
  return <div role="status" aria-live="polite" style={{ display: 'flex', alignItems: 'center', gap: '.85rem', flexWrap: 'wrap', padding: '.9rem 1rem', borderRadius: 'var(--radius-md)', border: `2px solid ${color}` }}>
    {e.status === 'RESOLVED' ? <CheckCircle2 className="w-7 h-7" style={{ color }} /> : <Icon className="w-7 h-7" style={{ color }} />}
    <div><b>Khẩn cấp: {typeLabel(e.type)}</b> · gửi lúc {clockText(e.createdAt)}<div style={{ color }}>{text}</div></div>
    {e.status === 'NEW' && <button className="btn btn-secondary" style={{ marginLeft: 'auto' }} onClick={onCancel}>Hủy (báo nhầm)</button>}
  </div>;
}
```

- [ ] **Step 2: Gắn vào `Dashboard` trong `ResidentPortalPage.tsx`**

Thêm import: `import { ResidentSosPanel } from '../components/emergency/ResidentSosPanel';`

Trong hàm `Dashboard` (dòng ~41), thay đoạn:

```tsx
const guestVisitors = visitors.filter(visitor => !isDeliveryVisitor(visitor)); return <><div className="stat-grid">
```

bằng:

```tsx
const guestVisitors = visitors.filter(visitor => !isDeliveryVisitor(visitor)); return <><ResidentSosPanel /><div className="stat-grid">
```

- [ ] **Step 3: Build + lint**

Run: `npm run build && npm run lint`
Expected: sạch.

- [ ] **Step 4: Commit**

```bash
git add src/components/emergency/ResidentSosPanel.tsx src/pages/ResidentPortalPage.tsx
git commit -m "feat:[FE][KhanCap] Nut khan cap va the trang thai cho cu dan

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Chạy thật trên trình duyệt

Dựng toàn hệ thống bằng skill `run-smart-apartment-platform` (backend nhánh `feat/khan-cap` + frontend nhánh `feat/khan-cap`). Mở 3 phiên trình duyệt riêng (hoặc 3 profile): cư dân, bảo vệ, quản lý.

- [ ] **Step 1:** Bảo vệ đứng ở trang `/security/giao-hang` (KHÔNG phải tab khẩn cấp), đã click vào trang ít nhất một lần. Quản lý đứng ở `/dashboard`.
- [ ] **Step 2:** Cư dân ở `/resident` bấm **KHẨN CẤP** → chọn **Cháy** → nhập "bếp" → **GỬI BÁO CHÁY**. Thẻ trạng thái hiện "đang chờ bảo vệ".
- [ ] **Step 3:** Trong ≤3 giây: màn bảo vệ hiện banner đỏ nhấp nháy với mã căn/block/tầng đúng, tên + SĐT, "đã chờ" đếm lên, có còi, tiêu đề tab nhấp nháy. Màn quản lý hiện banner, không có nút, không còi. Chụp màn hình cả hai.
- [ ] **Step 4:** Cư dân bấm KHẨN CẤP lần nữa → không có nút (đang có ca mở). Gọi trực tiếp API lần hai đã được kiểm ở lát 1.
- [ ] **Step 5:** Bảo vệ bấm **Tiếp nhận** → còi tắt, banner đỏ chuyển thành thanh vàng "Đang xử lý". Trong ≤5 giây cư dân thấy "Bảo vệ đã tiếp nhận lúc HH:mm".
- [ ] **Step 6:** Bảo vệ bấm **Đã xử lý** → nhập ghi chú → **Xác nhận** → thanh vàng biến mất; cư dân thấy "Đã xử lý". Tab `/security/khan-cap` và trang `/emergencies` của quản lý có dòng này với thời gian phản hồi/xử lý.
- [ ] **Step 7:** F5 màn bảo vệ rồi KHÔNG click, cho cư dân báo ca mới (**Y tế**) → banner hiện nút **Bật âm thanh cảnh báo**; bấm → có còi. Cư dân bấm **Hủy (báo nhầm)** → banner biến mất ở bảo vệ trong ≤3 giây.
- [ ] **Step 8:** Tắt residence-service khi banner đang có ca → banner GIỮ ca và hiện "mất kết nối, đang thử lại"; bật lại → hết thông báo.
- [ ] **Step 9:** Thu hẹp cửa sổ về bề ngang điện thoại (~390px): banner và nút SOS không tràn ngang.
