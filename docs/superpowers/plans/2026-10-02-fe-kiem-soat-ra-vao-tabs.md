# Kiểm soát ra vào chia tab + tab Khách thăm — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Chia trang bảo vệ `/security` thành 6 tab là route con, có menu con xổ trong sidebar, và thêm tab Khách thăm gọi backend khách mới (lát 1).

**Architecture:** `/security` thành layout route (`SecurityLayout`, có `<Outlet/>`) giữ tiêu đề, nút làm mới, dải thông báo; mỗi tab là một component tự lấy dữ liệu, nhận tín hiệu làm mới qua `useOutletContext`. Năm khối hiện có chuyển nguyên trạng từ `SecurityOperationsPage.tsx`; tab Khách thăm mới gọi `/residence/visitors` và `/access/security/gate/*`. `canSee` đổi sang khớp tiền tố theo đoạn đường dẫn.

**Tech Stack:** React 19, react-router-dom 7, TypeScript 6, Vite 8, oxlint, lucide-react; thêm `jsqr`.

**Spec:** `docs/superpowers/specs/2026-10-02-fe-kiem-soat-ra-vao-tabs-design.md`

## Global Constraints

- Code nằm trong repo git RIÊNG `/Users/mac/smart-apartment-platform/frontend`. Mọi lệnh git/npm chạy trong thư mục đó.
- Nhánh `feat/fe-kiem-soat-tabs` tạo từ `main` của repo frontend (Task 1). Không push.
- `vite.config.ts` đang có thay đổi chưa commit KHÔNG thuộc việc này — không sửa, không stage nó.
- Không có test runner. Cổng kiểm của mỗi task: `npm run build` thành công và `npx oxlint` không có lỗi mới (mốc ban đầu: đúng 1 lỗi `rules-of-hooks` ở `SecurityOperationsPage.tsx:290`, Task 2 xóa file đó nên sau Task 2 phải còn 0 lỗi). Cảnh báo "chunks larger than 500 kB" có sẵn từ trước, bỏ qua.
- Route con: `/security` (Tổng quan), `/security/khach`, `/security/giao-hang`, `/security/tra-cuu`, `/security/su-co`, `/security/lich-su`.
- Nhãn tab: "Tổng quan", "Khách thăm", "Giao hàng", "Tra cứu & xác minh", "Sự cố", "Lịch sử ra/vào".
- Hành vi của 4 khối chuyển sang tab (Giao hàng, Tra cứu & xác minh, Sự cố, Lịch sử) KHÔNG đổi: cùng API, cùng thông điệp, cùng JSX.
- Danh sách phân trang của backend có dạng `Trang<T>` (`src/api/trang.ts`: `{items, page, size, total, pages}`); kéo hết bằng `tatCaTrang`.
- Commit: `feat:[FE][Security] <mo ta khong dau>` (hoặc `refactor:` / `fix:`), dòng cuối `Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>`.
- Backend phải đang chạy (gateway :8080) để kiểm tra bằng trình duyệt; frontend dev server :5173 (`.claude/skills/run-smart-apartment-platform/dev.sh status` ở repo chính).

---

## File Structure

| File (trong `frontend/`) | Thay đổi | Trách nhiệm |
|---|---|---|
| `src/auth/permissions.ts` | sửa | `canSee` khớp tiền tố theo đoạn |
| `src/pages/security/shared.tsx` | tạo | helper dùng chung: `errorText`, `timeText`, `decisionText`, `statusText`, `subjectTypeText`, `localDateValue`, `Stat`, kiểu `SecurityOutlet`, hook `useSecurityOutlet` |
| `src/pages/security/SecurityLayout.tsx` | tạo | tiêu đề, tự cập nhật 30 giây, Làm mới, dải thông báo, `<Outlet context>` |
| `src/pages/security/TongQuanTab.tsx` | tạo | 5 thẻ số liệu + sự cố đang mở + shipper đang chờ |
| `src/pages/security/GiaoHangTab.tsx` | tạo | khối Giao hàng tại chốt (chuyển nguyên trạng) |
| `src/pages/security/TraCuuTab.tsx` | tạo | Tra cứu nhanh + Ghi nhận kiểm tra (chuyển nguyên trạng) |
| `src/pages/security/SuCoTab.tsx` | tạo | Ghi nhận sự cố + danh sách (chuyển nguyên trạng) |
| `src/pages/security/LichSuTab.tsx` | tạo | Lịch sử ra/vào (chuyển nguyên trạng) |
| `src/pages/SecurityOperationsPage.tsx` | xóa | thay bởi các file trên |
| `src/App.tsx` | sửa | route cha `/security` + 6 route con |
| `src/components/Layout.tsx` | sửa | menu con xổ cho "Kiểm soát ra vào" |
| `src/index.css` | sửa | style menu con |
| `src/api/visitors.ts` | tạo | API khách mới |
| `src/api/access.ts` | sửa | `gateScan`, `gateInside` |
| `src/pages/security/KhachTab.tsx` | tạo | tab Khách thăm |
| `src/pages/security/QuetQrCamera.tsx` | tạo | camera đọc QR bằng `jsqr` |

---

### Task 1: Nhánh mới + `canSee` khớp tiền tố

**Files:**
- Modify: `src/auth/permissions.ts:37-41`

**Interfaces:**
- Produces: `canSee(path, roles)` — `path` khớp khóa `k` của `ROUTE_ROLES` khi `path === k` hoặc `path.startsWith(k + '/')`; chọn khóa khớp **dài nhất**; không khớp khóa nào thì như cũ (cho phép).

- [ ] **Step 1: Tạo nhánh**

```bash
cd /Users/mac/smart-apartment-platform/frontend
git checkout -b feat/fe-kiem-soat-tabs
```

- [ ] **Step 2: Viết kiểm tra (đỏ)**

Tạo file tạm `/tmp/fe-cansee-check.mts` (ngoài repo, không commit):

```ts
import { canSee } from '/Users/mac/smart-apartment-platform/frontend/src/auth/permissions.ts';

const cases: [string, string[], boolean][] = [
  ['/security', ['SECURITY'], true],
  ['/security/khach', ['SECURITY'], true],
  ['/security/khach', ['RESIDENT'], false],
  ['/security/lich-su', ['MANAGER'], false],
  ['/residents', ['RESIDENT'], canSee('/residents', ['RESIDENT'])], // khong duoc an theo khoa '/resident'
  ['/resident/visitors', ['RESIDENT'], true],
  ['/resident/visitors', ['SECURITY'], false],
  ['/profile', ['SECURITY'], true],
];
let fail = 0;
for (const [p, r, want] of cases) {
  const got = canSee(p, r);
  if (got !== want) { fail++; console.log('FAIL', p, r, 'got', got, 'want', want); }
}
// '/residents' phai theo khoa rieng cua no, khong theo '/resident':
const residentsKey = canSee('/residents', ['SECURITY']);
console.log('residents/SECURITY =', residentsKey);
console.log(fail ? `${fail} FAIL` : 'ALL PASS');
process.exit(fail ? 1 : 0);
```

Run: `node --experimental-strip-types /tmp/fe-cansee-check.mts`
Expected: `FAIL /security/khach [ 'RESIDENT' ] got true want false` (và tương tự cho `/security/lich-su`) — chứng minh route con hiện lộ cho mọi vai trò. Nếu Node báo lỗi import vì `permissions.ts` import file khác không chạy được bằng strip-types, chép thân hàm `canSee` + `ROUTE_ROLES` vào file kiểm tra thay vì import, và ghi rõ trong report.

- [ ] **Step 3: Sửa `canSee`**

Thay hàm `canSee` trong `src/auth/permissions.ts`:

```ts
/**
 * Khớp theo TIỀN TỐ ĐOẠN: '/security/khach' kế thừa quyền của '/security'. Chọn khóa khớp
 * dài nhất để '/resident/visitors' theo khóa riêng của nó. So `k + '/'` chứ không so chuỗi
 * thô: '/residents' KHÔNG được khớp khóa '/resident'.
 *
 * Trước đây so khớp chính xác, nên mọi route con chưa khai báo rơi vào nhánh
 * "không có khóa = ai cũng xem được".
 */
export function canSee(path: string, roles: string[]): boolean {
  const key = Object.keys(ROUTE_ROLES)
    .filter(k => path === k || path.startsWith(k + '/'))
    .sort((a, b) => b.length - a.length)[0];
  const allowed = key ? ROUTE_ROLES[key] : undefined;
  if (!allowed || allowed.length === 0) return true;
  return allowed.some(r => roles.includes(r));
}
```

- [ ] **Step 4: Chạy lại kiểm tra + build**

Run: `node --experimental-strip-types /tmp/fe-cansee-check.mts` → Expected: `ALL PASS`.
Run: `npm run build` → Expected: `✓ built`.
Run: `npx oxlint` → Expected: chỉ còn đúng lỗi mốc ở `SecurityOperationsPage.tsx:290`.

- [ ] **Step 5: Commit**

```bash
git add src/auth/permissions.ts
git commit -m "fix:[FE][Auth] canSee khop tien to theo doan, route con khong lo cho moi vai tro

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 2: Tách trang thành layout + 5 tab hiện có

Chuyển code **nguyên trạng** từ `src/pages/SecurityOperationsPage.tsx` (đọc file đó trước). Số dòng dưới đây là số dòng của file đó ở commit đầu nhánh.

**Files:**
- Create: `src/pages/security/shared.tsx`, `SecurityLayout.tsx`, `TongQuanTab.tsx`, `GiaoHangTab.tsx`, `TraCuuTab.tsx`, `SuCoTab.tsx`, `LichSuTab.tsx`
- Modify: `src/App.tsx` (import dòng 18, route `security`)
- Delete: `src/pages/SecurityOperationsPage.tsx`

**Interfaces:**
- Consumes: `canSee` (Task 1).
- Produces:
  - `shared.tsx`: `export type SecurityOutlet = { refreshKey: number; notify: (text: string, kind?: 'ok' | 'error') => void }`; `export function useSecurityOutlet(): SecurityOutlet` (bọc `useOutletContext<SecurityOutlet>()`); `errorText(err: unknown): string`; `timeText(v: string): string`; `decisionText`, `statusText`, `subjectTypeText`, `localDateValue` (y nguyên dòng 25-30); `Stat` (y nguyên dòng 44-46, thêm `export`).
  - Mỗi tab: `export function <Ten>Tab()` không nhận props.
  - Route: `/security` → `SecurityLayout`, con `index` → `TongQuanTab`, `giao-hang`, `tra-cuu`, `su-co`, `lich-su`. (`khach` thêm ở Task 5.)

- [ ] **Step 1: `shared.tsx`**

```tsx
import { useOutletContext } from 'react-router-dom';
import { ShieldAlert } from 'lucide-react';
import type { AccessEvent, SecurityIncident } from '../../api/access';
import { ApiError } from '../../api/client';

/** Layout truyền xuống mọi tab: tín hiệu làm mới + cách báo thông điệp lên dải chung. */
export type SecurityOutlet = { refreshKey: number; notify: (text: string, kind?: 'ok' | 'error') => void };
export function useSecurityOutlet() { return useOutletContext<SecurityOutlet>(); }

export function errorText(error: unknown) { return error instanceof ApiError ? error.detail : 'Không kết nối được máy chủ.'; }
export function timeText(value: string) { return new Date(value).toLocaleString('vi-VN', { dateStyle: 'short', timeStyle: 'short' }); }
export function decisionText(value: AccessEvent['decision']) { return value === 'ALLOWED' ? 'Đã cho phép' : 'Đã từ chối'; }
export function statusText(value: SecurityIncident['status']) { return { OPEN: 'Mới', INVESTIGATING: 'Đang xử lý', RESOLVED: 'Đã xử lý', DISMISSED: 'Bỏ qua' }[value]; }
export function subjectTypeText(value: AccessEvent['subjectType']) { return { RESIDENT: 'Cư dân', VEHICLE: 'Phương tiện', VISITOR: 'Khách', SHIPPER: 'Shipper', STAFF: 'Nhân viên' }[value] ?? value; }
export function localDateValue() { const now = new Date(); return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`; }

export function Stat({ label, value, tone = 'var(--primary-color)' }: { label: string; value: number; tone?: string }) {
  return <div className="glass-panel stat-card"><div className="stat-header"><span style={{ color: tone }}><ShieldAlert className="w-5 h-5" /></span></div><div style={{ fontSize: '1.45rem', fontWeight: 800 }}>{value}</div><span style={{ color: 'var(--text-muted)', fontSize: '.8rem' }}>{label}</span></div>;
}

/** Khung chung của một khối trong tab — cùng style các section cũ. */
export const panelStyle = { padding: '1.25rem' } as const;
export const h2Style = { display: 'flex', alignItems: 'center', gap: '.55rem', fontSize: '1.05rem', marginBottom: '.35rem' } as const;
```

- [ ] **Step 2: `SecurityLayout.tsx`**

```tsx
import { useEffect, useState } from 'react';
import { Outlet } from 'react-router-dom';
import { CheckCircle2, RefreshCw } from 'lucide-react';
import type { SecurityOutlet } from './shared';

/**
 * Khung chung của nhóm "Kiểm soát ra vào". Không tự gọi API: mỗi tab tự lấy dữ liệu của
 * mình và nạp lại khi `refreshKey` đổi (nút Làm mới, hoặc mỗi 30 giây khi bật tự cập nhật).
 */
export function SecurityLayout() {
  const [refreshKey, setRefreshKey] = useState(0);
  const [autoRefresh, setAutoRefresh] = useState(true);
  const [notice, setNotice] = useState<{ text: string; kind: 'ok' | 'error' } | null>(null);

  useEffect(() => {
    if (!autoRefresh) return;
    const timer = window.setInterval(() => setRefreshKey(k => k + 1), 30_000);
    return () => window.clearInterval(timer);
  }, [autoRefresh]);

  const context: SecurityOutlet = {
    refreshKey,
    notify: (text, kind = 'ok') => setNotice(text ? { text, kind } : null),
  };

  return <div className="fade-in" style={{ display: 'grid', gap: '1.25rem' }}>
    <div style={{ display: 'flex', justifyContent: 'space-between', gap: '1rem', alignItems: 'flex-start', flexWrap: 'wrap' }}>
      <div><h1 style={{ fontSize: '1.375rem', fontWeight: 700, marginBottom: '.25rem' }}>Kiểm soát ra vào & sự cố</h1><p style={{ color: 'var(--text-muted)', fontSize: '.875rem' }}>Màn hình làm việc của bảo vệ: kiểm tra người ra vào, lưu nhật ký và xử lý sự cố tại chốt.</p></div>
      <div style={{ display: 'flex', alignItems: 'center', gap: '.8rem', flexWrap: 'wrap' }}>
        <label style={{ display: 'inline-flex', alignItems: 'center', gap: '.4rem', color: 'var(--text-muted)', fontSize: '.8rem', cursor: 'pointer' }}><input type="checkbox" checked={autoRefresh} onChange={event => setAutoRefresh(event.target.checked)} /> Tự cập nhật 30 giây</label>
        <button className="btn btn-secondary" onClick={() => { setNotice(null); setRefreshKey(k => k + 1); }}><RefreshCw className="w-4 h-4" /> Làm mới</button>
      </div>
    </div>
    {notice?.kind === 'ok' && <div style={{ color: 'var(--success-color)', display: 'flex', alignItems: 'center', gap: '.5rem' }}><CheckCircle2 className="w-4 h-4" />{notice.text}</div>}
    {notice?.kind === 'error' && <div role="alert" style={{ color: 'var(--danger-color)' }}>{notice.text}</div>}
    <Outlet context={context} />
  </div>;
}
```

- [ ] **Step 3: `TongQuanTab.tsx`**

```tsx
import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { AlertTriangle, ClipboardCheck } from 'lucide-react';
import { accessApi, type SecurityIncident, type SecurityVisitor } from '../../api/access';
import { Stat, errorText, h2Style, panelStyle, statusText, timeText, useSecurityOutlet } from './shared';

export function TongQuanTab() {
  const { refreshKey, notify } = useSecurityOutlet();
  const [dashboard, setDashboard] = useState({ totalEvents: 0, allowedEvents: 0, deniedEvents: 0, openIncidents: 0, activePeople: 0 });
  const [incidents, setIncidents] = useState<SecurityIncident[]>([]);
  const [deliveries, setDeliveries] = useState<SecurityVisitor[]>([]);

  const load = useCallback(async () => {
    try {
      const [d, i, s] = await Promise.all([accessApi.dashboard(), accessApi.incidents(), accessApi.deliveries()]);
      setDashboard(d); setIncidents(i); setDeliveries(s);
    } catch (err) { notify(errorText(err), 'error'); }
  }, [notify]);

  // eslint-disable-next-line react-hooks/exhaustive-deps -- nạp lại theo refreshKey, notify đổi mỗi lần render layout
  useEffect(() => { void load(); }, [refreshKey]);

  const openIncidents = incidents.filter(i => i.status === 'OPEN' || i.status === 'INVESTIGATING');
  const waiting = deliveries.filter(d => d.status === 'PENDING');

  return <div style={{ display: 'grid', gap: '1.25rem' }}>
    <div className="stat-grid security-stat-grid"><Stat label="Lượt kiểm tra gần đây" value={dashboard.totalEvents} /><Stat label="Lượt được phép" value={dashboard.allowedEvents} tone="var(--success-color)" /><Stat label="Lượt bị từ chối" value={dashboard.deniedEvents} tone="var(--danger-color)" /><Stat label="Chênh lệch vào - ra" value={dashboard.activePeople} tone="var(--warning-color)" /><Stat label="Sự cố cần xử lý" value={dashboard.openIncidents} tone="var(--danger-color)" /></div>
    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: '1.25rem', alignItems: 'start' }}>
      <section className="glass-panel" style={panelStyle}>
        <h2 style={h2Style}><AlertTriangle className="w-4 h-4" style={{ color: 'var(--warning-color)' }} /> Sự cố đang mở</h2>
        {openIncidents.length ? openIncidents.slice(0, 5).map(i => <div key={i.id} style={{ padding: '.6rem 0', borderTop: '1px solid var(--surface-border)' }}><b>{i.title}</b><small style={{ display: 'block', color: 'var(--text-muted)' }}>{i.location} · {statusText(i.status)} · {timeText(i.createdAt)}</small></div>) : <p style={{ color: 'var(--text-muted)', fontSize: '.85rem' }}>Không có sự cố đang mở.</p>}
        <Link to="/security/su-co" style={{ fontSize: '.85rem' }}>Xem tất cả sự cố →</Link>
      </section>
      <section className="glass-panel" style={panelStyle}>
        <h2 style={h2Style}><ClipboardCheck className="w-4 h-4" style={{ color: 'var(--primary-color)' }} /> Shipper đang chờ cư dân</h2>
        {waiting.length ? waiting.slice(0, 5).map(d => <div key={d.id} style={{ padding: '.6rem 0', borderTop: '1px solid var(--surface-border)' }}><b>{d.visitorName}</b><small style={{ display: 'block', color: 'var(--text-muted)' }}>Căn {d.apartmentCode} · {d.phone}</small></div>) : <p style={{ color: 'var(--text-muted)', fontSize: '.85rem' }}>Không có shipper đang chờ.</p>}
        <Link to="/security/giao-hang" style={{ fontSize: '.85rem' }}>Mở tab Giao hàng →</Link>
      </section>
    </div>
  </div>;
}
```

Nếu oxlint không nhận dạng comment `eslint-disable-next-line react-hooks/exhaustive-deps` (in ra cảnh báo/lỗi về nó), thay bằng `// oxlint-disable-next-line react-hooks/exhaustive-deps` cùng lý do; áp dụng cùng cách cho mọi tab dưới đây.

- [ ] **Step 4: Bốn tab chuyển nguyên trạng**

Mẫu chung cho mỗi tab (thay phần `/* ... */` theo bảng):

```tsx
export function GiaoHangTab() {
  const { refreshKey, notify } = useSecurityOutlet();
  /* state của khối (copy nguyên các dòng useState liên quan từ file cũ) */
  const load = useCallback(async () => {
    try { /* chỉ gọi API khối này cần */ }
    catch (err) { notify(errorText(err), 'error'); }
  }, [notify]);
  // eslint-disable-next-line react-hooks/exhaustive-deps -- nạp lại theo refreshKey
  useEffect(() => { void load(); }, [refreshKey]);
  /* handlers copy nguyên, thay: setMessage(x) → notify(x); setError(x) → notify(x, 'error');
     setError('') / setMessage('') → bỏ (dải thông báo do layout giữ); await load(query) → await load() */
  return <div style={{ display: 'grid', gap: '1.25rem' }}>{/* JSX copy nguyên */}</div>;
}
```

| Tab | State (dòng cũ) | API trong `load` | Handlers (dòng cũ) | JSX (dòng cũ) | Import thêm |
|---|---|---|---|---|---|
| `GiaoHangTab` | `deliveries`, `deliveryForm`, `deliveryCompany`, `customDeliveryCompany`, `deliverySaving`, `deliveryActionId`, `handoverCards` (53-56, 69-71) + hằng `courierCompanies` (8-23) | `setDeliveries(await accessApi.deliveries())` | `createDelivery` (204-215), `recordDelivery` (217-226), `updateDelivery` (228-242) | section 265-277 | `ClipboardCheck, CheckCircle2, RefreshCw, UserCheck` |
| `TraCuuTab` | `verifyForm`, `saving`, `lookupType`, `lookupQuery`, `lookupResults`, `lookupLoading`, `lookupError` (57, 66, 72-76) + hằng `initialVerify` (6) + kiểu `LookupType`, `LookupItem` (32-42) | không có (`load` bỏ hẳn, không cần `refreshKey`) | `lookup` (101-146), `useLookup` (148-162) **đổi tên thành `fillFromLookup`** (sửa cả chỗ gọi), `verify` (184-191, bỏ `await load(query)`) | section 279-296 và section "Ghi nhận kiểm tra" (298-307), đặt hai khối xếp dọc | `Car, ClipboardCheck, RefreshCw, Search, UserCheck`, `localDateValue` |
| `SuCoTab` | `incidents`, `incidentForm`, `incidentSaving` (52, 58, 68) + hằng `initialIncident` (7) | `setIncidents(await accessApi.incidents())` | `createIncident` (193-202, **bỏ** dòng `setDashboard(...)`), `changeIncidentStatus` (244-254, **bỏ** dòng `setDashboard(...)`) | section 309 | `AlertTriangle`, `statusText`, `timeText` |
| `LichSuTab` | `events`, `query`, `eventTypeFilter`, `eventDirectionFilter`, `eventDecisionFilter`, `loading` (51, 59-62, 64) + `filteredEvents` (79-83) | `load(search = query)`: `setEvents(await accessApi.events(search))` với `setLoading` như cũ | `exportEvents` (164-182) | section 312 (form tìm gọi `void load(query)`) | `ArrowDownToLine, ArrowUpFromLine, Download, Search, UserRound`, `decisionText`, `subjectTypeText`, `timeText` |

`LichSuTab`: `useEffect` theo `refreshKey` gọi `load(query)`.

- [ ] **Step 5: Route trong `App.tsx`**

Thay import dòng 18:

```tsx
import { SecurityLayout } from './pages/security/SecurityLayout';
import { TongQuanTab } from './pages/security/TongQuanTab';
import { GiaoHangTab } from './pages/security/GiaoHangTab';
import { TraCuuTab } from './pages/security/TraCuuTab';
import { SuCoTab } from './pages/security/SuCoTab';
import { LichSuTab } from './pages/security/LichSuTab';
```

Thay dòng `<Route path="security" element={<RequireRole><SecurityOperationsPage /></RequireRole>} />` (tìm bằng `grep -n 'path="security"' src/App.tsx`) bằng:

```tsx
        <Route path="security" element={<RequireRole><SecurityLayout /></RequireRole>}>
          <Route index element={<TongQuanTab />} />
          <Route path="giao-hang" element={<GiaoHangTab />} />
          <Route path="tra-cuu" element={<TraCuuTab />} />
          <Route path="su-co" element={<SuCoTab />} />
          <Route path="lich-su" element={<LichSuTab />} />
        </Route>
```

- [ ] **Step 6: Xóa trang cũ, build, lint**

```bash
git rm src/pages/SecurityOperationsPage.tsx
grep -rn "SecurityOperationsPage" src   # Expected: không còn kết quả
npm run build                            # Expected: ✓ built
npx oxlint                               # Expected: 0 lỗi (lỗi mốc đã biến mất cùng file cũ)
```

- [ ] **Step 7: Kiểm tra bằng trình duyệt**

Đăng nhập `test.security` / `TestSrp@2026` tại http://localhost:5173 (dev server Vite tự nạp lại). Mở lần lượt `/security`, `/security/giao-hang`, `/security/tra-cuu`, `/security/su-co`, `/security/lich-su`: mỗi trang hiện đúng khối, không lỗi console. Tra cứu "Cư dân" từ khóa "An" → bấm kết quả → form xác minh được điền. Nếu có `node` + Chrome cho `ui.mjs` (repo chính: `node .claude/skills/run-smart-apartment-platform/ui.mjs /security/tra-cuu`), chụp màn từng route; nếu không chạy được, ghi lý do trong report.

- [ ] **Step 8: Commit**

```bash
git add src/pages/security src/App.tsx
git commit -m "refactor:[FE][Security] Tach trang kiem soat ra vao thanh layout va 5 tab route con

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 3: Menu con xổ trong sidebar

**Files:**
- Modify: `src/components/Layout.tsx` (mảng `navItems` dòng ~48-77 và vòng render dòng ~105-114)
- Modify: `src/index.css` (sau dòng 190, khối `.nav-item`)

**Interfaces:**
- Consumes: route con của Task 2 (`/security/khach` có ở Task 5 — link vẫn render, trước Task 5 trỏ vào route chưa có là chấp nhận được vì Task 5 nối tiếp).

- [ ] **Step 1: Khai báo nhóm con**

Trong `Layout.tsx`, thêm import `AlertTriangle, ChevronDown, ChevronRight, LayoutGrid, Package, ScanSearch, History, Users2` từ `lucide-react` (bỏ cái nào đã import). Ngay trên `const navItems = [`, thêm:

```tsx
  type NavChild = { path: string; label: string; icon: typeof Users };
  const securityChildren: NavChild[] = [
    { path: '/security', label: 'Tổng quan', icon: LayoutGrid },
    { path: '/security/khach', label: 'Khách thăm', icon: Users2 },
    { path: '/security/giao-hang', label: 'Giao hàng', icon: Package },
    { path: '/security/tra-cuu', label: 'Tra cứu & xác minh', icon: ScanSearch },
    { path: '/security/su-co', label: 'Sự cố', icon: AlertTriangle },
    { path: '/security/lich-su', label: 'Lịch sử ra/vào', icon: History },
  ];
  const inSecurity = location.pathname === '/security' || location.pathname.startsWith('/security/');
  const [securityOpen, setSecurityOpen] = useState(inSecurity);
  // Vào /security/* bằng đường khác (link, F5, quay lại) thì nhóm tự mở.
  useEffect(() => { if (inSecurity) setSecurityOpen(true); }, [inSecurity]);
```

(Đảm bảo `useState`, `useEffect` đã được import từ `react` trong file; thêm nếu thiếu.)

- [ ] **Step 2: Render nhóm**

Thay khối `{navItems.map((item) => ( <Link ...> ))}` bằng:

```tsx
          {navItems.map((item) => item.path === '/security' ? (
            <div key={item.path}>
              <Link
                to="/security"
                aria-expanded={securityOpen}
                onClick={() => { if (inSecurity && securityOpen) setSecurityOpen(false); else setSecurityOpen(true); }}
                className={`nav-item ${inSecurity ? 'active' : ''}`}
              >
                <item.icon className="w-5 h-5" />
                {item.label}
                {securityOpen ? <ChevronDown className="w-4 h-4 nav-chevron" /> : <ChevronRight className="w-4 h-4 nav-chevron" />}
              </Link>
              {securityOpen && (
                <div className="nav-sub">
                  {securityChildren.map(child => (
                    <Link
                      key={child.path}
                      to={child.path}
                      className={`nav-item nav-sub-item ${location.pathname === child.path ? 'active' : ''}`}
                    >
                      <child.icon className="w-4 h-4" />
                      {child.label}
                    </Link>
                  ))}
                </div>
              )}
            </div>
          ) : (
            <Link
              key={item.path}
              to={item.path}
              className={`nav-item ${location.pathname === item.path ? 'active' : ''}`}
            >
              <item.icon className="w-5 h-5" />
              {item.label}
            </Link>
          ))}
```

Hành vi phải đạt (spec quyết định 3): bấm mục cha khi nhóm đang thu → mở nhóm + điều hướng `/security`; bấm mục cha khi đang ở `/security/*` và nhóm đang mở → thu nhóm (vẫn ở trang hiện tại vì `Link` tới `/security` — chấp nhận: trang chuyển về Tổng quan). Mũi tên ▸/▾ theo `securityOpen`.

- [ ] **Step 3: CSS**

Thêm vào `src/index.css` ngay sau dòng `.nav-item.active::before { ... }`:

```css
.nav-chevron { margin-left: auto; opacity: .7; }
.nav-sub { display: grid; gap: .15rem; margin: .15rem 0 .35rem; padding-left: 1.1rem; border-left: 1px solid var(--surface-border); margin-left: 1.5rem; }
.nav-sub-item { padding: .5rem .75rem; font-size: .8125rem; }
.nav-sub-item.active::before { display: none; }
```

- [ ] **Step 4: Build, lint, trình duyệt**

`npm run build` → `✓ built`; `npx oxlint` → 0 lỗi.
Trình duyệt (`test.security`): sidebar có "Kiểm soát ra vào ▸"; bấm → xổ 6 tab, mở Tổng quan; bấm "Lịch sử ra/vào" → tab đó sáng; F5 ở `/security/lich-su` → nhóm vẫn mở, tab vẫn sáng; bấm lại mục cha → thu. Đăng nhập `cudan.a1` / `CuDan@E2E2026` → không thấy nhóm; gõ thẳng `/security/lich-su` → màn "Không đủ quyền".

- [ ] **Step 5: Commit**

```bash
git add src/components/Layout.tsx src/index.css
git commit -m "feat:[FE][Security] Menu con xo cho Kiem soat ra vao trong sidebar

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 4: API khách mới + quét cổng

**Files:**
- Create: `src/api/visitors.ts`
- Modify: `src/api/access.ts` (cuối file)

**Interfaces:**
- Produces:
  - `visitorsApi.list(q: VisitorQuery, page, size): Promise<Trang<Visitor>>`, `visitorsApi.listAll(q: VisitorQuery): Promise<Visitor[]>`, `visitorsApi.create(input: CreateVisitorInput): Promise<Visitor>`, `visitorsApi.decide(id, input: DecideInput): Promise<Visitor>`, `visitorsApi.cancel(id): Promise<void>`
  - kiểu `Visitor`, `VisitorStatus`, `VisitorQuery`, `CreateVisitorInput`, `DecideInput`
  - `accessApi.gateScan(code: string, direction: 'IN' | 'OUT'): Promise<GateScanResult>`, `accessApi.gateInside(): Promise<InsideVisitor[]>`; kiểu `GateScanResult = { allowed: boolean; reason: string | null; fullName: string | null; apartmentCode: string | null }`, `InsideVisitor = { code: string; fullName: string; apartmentCode: string | null; enteredAt: string; validTo: string | null; overdue: boolean }`

- [ ] **Step 1: `src/api/visitors.ts`**

```ts
import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

/** Hệ khách mới (residence `/visitors`, spec 2026-10-02 khách thăm hợp nhất). */
export type VisitorStatus = 'CHO_DUYET' | 'HIEU_LUC' | 'TU_CHOI' | 'DA_HUY';

export interface Visitor {
  id: string;
  code: string;
  fullName: string;
  phone: string | null;
  plateNumber: string | null;
  apartmentCode: string;
  createdBy: 'CU_DAN' | 'BAO_VE';
  validFrom: string;
  validTo: string;
  status: VisitorStatus;
  note: string | null;
  approvalMethod: 'QUAN_LY' | 'CU_DAN' | 'BAO_VE_GOI_DIEN' | null;
  approvedAt: string | null;
  rejectReason: string | null;
  expired: boolean;
}

export interface VisitorQuery {
  apartmentCode?: string;
  status?: VisitorStatus;
  createdBy?: 'CU_DAN' | 'BAO_VE';
  from?: string;
  to?: string;
}

export interface CreateVisitorInput {
  fullName: string;
  phone: string | null;
  plateNumber: string | null;
  apartmentCode: string | null;
  validFrom: string;
  validTo: string;
  note: string | null;
}

export interface DecideInput {
  decision: 'DUYET' | 'TU_CHOI';
  reason?: string;
  note?: string;
}

function qs(q: VisitorQuery, page: number, size: number) {
  const p = new URLSearchParams({ page: String(page), size: String(size) });
  for (const [k, v] of Object.entries(q)) if (v) p.set(k, v);
  return p.toString();
}

export const visitorsApi = {
  list: (q: VisitorQuery, page = 0, size = 50) => apiFetch<Trang<Visitor>>(`/residence/visitors?${qs(q, page, size)}`),
  listAll: (q: VisitorQuery) => tatCaTrang((page, size) => visitorsApi.list(q, page, size)),
  create: (input: CreateVisitorInput) => apiFetch<Visitor>('/residence/visitors', { method: 'POST', body: input }),
  decide: (id: string, input: DecideInput) => apiFetch<Visitor>(`/residence/visitors/${id}/decision`, { method: 'PATCH', body: input }),
  cancel: (id: string) => apiFetch<void>(`/residence/visitors/${id}/huy`, { method: 'PATCH' }),
};
```

`apiFetch` đã trả `undefined` cho 204 (`src/api/client.ts:123`), nên `cancel` dùng được ngay.

- [ ] **Step 2: Thêm vào `src/api/access.ts`**

Thêm trước `export const accessApi = {`:

```ts
/** POST /access/security/gate/scan — tu choi KHONG phai loi HTTP, luon 200 kem ly do. */
export interface GateScanResult { allowed: boolean; reason: string | null; fullName: string | null; apartmentCode: string | null }
export interface InsideVisitor { code: string; fullName: string; apartmentCode: string | null; enteredAt: string; validTo: string | null; overdue: boolean }
```

Thêm vào cuối object `accessApi` (trước `};`):

```ts
  gateScan: (code: string, direction: 'IN' | 'OUT') => apiFetch<GateScanResult>('/access/security/gate/scan', { method: 'POST', body: { code, direction, gate: 'CONG_CHINH' } }),
  gateInside: () => apiFetch<InsideVisitor[]>('/access/security/gate/inside'),
```

- [ ] **Step 3: Kiểm tra hợp đồng với backend đang chạy**

```bash
cd /Users/mac/smart-apartment-platform
TOK=$(curl -s -X POST localhost:8080/api/v1/identity/auth/login -H 'Content-Type: application/json' -d '{"username":"test.security","password":"TestSrp@2026"}' | jq -r '.accessToken // .access_token // .token')
curl -s "localhost:8080/api/v1/residence/visitors?createdBy=BAO_VE&page=0&size=1" -H "Authorization: Bearer $TOK" | jq 'keys, (.items[0] // {} | keys)'
curl -s localhost:8080/api/v1/access/security/gate/inside -H "Authorization: Bearer $TOK" | jq '.[0] // "rong"'
```

Expected: khóa trang `["items","page","pages","size","total"]`; khóa của một `Visitor` khớp interface ở Step 1 (nếu lệch tên trường, sửa interface theo backend và ghi lại).

- [ ] **Step 4: Build, lint, commit**

`cd frontend && npm run build && npx oxlint` → build ✓, 0 lỗi.

```bash
git add src/api/visitors.ts src/api/access.ts
git commit -m "feat:[FE][Security] API khach moi va quet cong

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 5: Tab Khách thăm (gõ mã, khách vãng lai, chờ xác nhận, hôm nay, trong tòa)

**Files:**
- Create: `src/pages/security/KhachTab.tsx`
- Modify: `src/App.tsx` (thêm route `khach`)

**Interfaces:**
- Consumes: `visitorsApi`, `Visitor` (Task 4); `accessApi.gateScan`, `accessApi.gateInside`, `GateScanResult`, `InsideVisitor` (Task 4); `useSecurityOutlet`, `errorText`, `timeText`, `panelStyle`, `h2Style` (Task 2).
- Produces: `export function KhachTab()`; trong file có hằng `LY_DO_QUET: Record<string, string>` (không export, để oxlint react-refresh không cảnh báo) và một vùng `{/* camera: Task 6 */}` ngay dưới ô gõ mã để Task 6 gắn `QuetQrCamera`.

- [ ] **Step 1: Viết `KhachTab.tsx`**

```tsx
import { useCallback, useEffect, useMemo, useState, type FormEvent } from 'react';
import { CheckCircle2, LogIn, LogOut, Phone, RefreshCw, ShieldX, UserPlus, Users2, XCircle } from 'lucide-react';
import { accessApi, type GateScanResult, type InsideVisitor } from '../../api/access';
import { visitorsApi, type Visitor } from '../../api/visitors';
import { ApiError } from '../../api/client';
import { errorText, h2Style, panelStyle, timeText, useSecurityOutlet } from './shared';

/** Lý do từ ScanService (không dấu) → câu hiển thị. Lý do lạ hiện nguyên văn. */
const LY_DO_QUET: Record<string, string> = {
  'thieu ma': 'Chưa nhập mã',
  'khong tim thay ma': 'Không tìm thấy mã',
  'luot tham da bi huy': 'Lượt thăm đã bị hủy',
  'chua duoc duyet': 'Chưa được duyệt',
  'luot tham da bi tu choi': 'Lượt thăm đã bị từ chối',
  'chua toi gio hen': 'Chưa tới giờ hẹn',
  'ma da het han': 'Mã đã hết hạn',
  'ma da duoc su dung': 'Mã đã được dùng để vào',
  'chua co luot vao': 'Khách chưa có lượt vào',
  'da ghi ra roi': 'Khách đã được ghi ra',
};

function dayRange() {
  const s = new Date(); s.setHours(0, 0, 0, 0);
  const e = new Date(); e.setHours(23, 59, 59, 999);
  return { from: s.toISOString(), to: e.toISOString() };
}
function endOfTodayLocal() {
  const e = new Date(); e.setHours(23, 59, 0, 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${e.getFullYear()}-${pad(e.getMonth() + 1)}-${pad(e.getDate())}T${pad(e.getHours())}:${pad(e.getMinutes())}`;
}
const emptyWalkIn = () => ({ fullName: '', phone: '', apartmentCode: '', plateNumber: '', validToLocal: endOfTodayLocal() });

export function KhachTab() {
  const { refreshKey, notify } = useSecurityOutlet();
  const [code, setCode] = useState('');
  const [direction, setDirection] = useState<'IN' | 'OUT'>('IN');
  const [result, setResult] = useState<(GateScanResult & { direction: 'IN' | 'OUT' }) | null>(null);
  const [scanning, setScanning] = useState(false);
  const [walkIn, setWalkIn] = useState(emptyWalkIn);
  const [creating, setCreating] = useState(false);
  const [walkIns, setWalkIns] = useState<Visitor[]>([]);
  const [today, setToday] = useState<Visitor[]>([]);
  const [inside, setInside] = useState<InsideVisitor[]>([]);
  const [enteredThisSession, setEnteredThisSession] = useState<Set<string>>(new Set());
  const [hidden, setHidden] = useState<Set<string>>(new Set());
  const [busyId, setBusyId] = useState('');

  const load = useCallback(async () => {
    try {
      const { from, to } = dayRange();
      const [w, t, i] = await Promise.all([
        visitorsApi.listAll({ createdBy: 'BAO_VE', from, to }),
        visitorsApi.listAll({ createdBy: 'CU_DAN', status: 'HIEU_LUC', from, to }),
        accessApi.gateInside(),
      ]);
      setWalkIns(w); setToday(t); setInside(i);
    } catch (err) { notify(errorText(err), 'error'); }
  }, [notify]);

  // eslint-disable-next-line react-hooks/exhaustive-deps -- nạp theo refreshKey của layout
  useEffect(() => { void load(); }, [refreshKey]);
  // Khách vãng lai đứng chờ ở quầy: hỏi lại mỗi 5 giây khi tab đang mở.
  // eslint-disable-next-line react-hooks/exhaustive-deps -- chỉ đặt hẹn giờ một lần
  useEffect(() => { const t = window.setInterval(() => void load(), 5_000); return () => window.clearInterval(t); }, []);

  const insideCodes = useMemo(() => new Set(inside.map(v => v.code)), [inside]);
  const pending = walkIns.filter(v => !hidden.has(v.id) && (
    v.status === 'CHO_DUYET'
    || (v.status === 'HIEU_LUC' && !insideCodes.has(v.code) && !enteredThisSession.has(v.code))
    || v.status === 'TU_CHOI'));

  async function scan(rawCode: string, dir: 'IN' | 'OUT') {
    setScanning(true);
    try {
      const r = await accessApi.gateScan(rawCode, dir);
      setResult({ ...r, direction: dir });
      if (r.allowed && dir === 'IN') setEnteredThisSession(s => new Set(s).add(rawCode.replace(/[\s-]/g, '').toUpperCase()));
      await load();
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setScanning(false); }
  }

  function submitCode(e: FormEvent) { e.preventDefault(); void scan(code, direction); setCode(''); }

  async function createWalkIn(e: FormEvent) {
    e.preventDefault(); setCreating(true);
    try {
      await visitorsApi.create({
        fullName: walkIn.fullName.trim(),
        phone: walkIn.phone.trim() || null,
        plateNumber: walkIn.plateNumber.trim() || null,
        apartmentCode: walkIn.apartmentCode.trim(),
        validFrom: new Date().toISOString(),
        validTo: new Date(walkIn.validToLocal).toISOString(),
        note: null,
      });
      setWalkIn(emptyWalkIn());
      notify('Đã tạo lượt khách vãng lai. Cư dân căn hộ đã nhận thông báo xác nhận.');
      await load();
    } catch (err) { notify(errorText(err), 'error'); }
    finally { setCreating(false); }
  }

  async function act(v: Visitor, fn: () => Promise<unknown>, ok: string) {
    setBusyId(v.id);
    try { await fn(); notify(ok); }
    catch (err) {
      if (err instanceof ApiError && err.status === 409) notify('Lượt đã được xử lý.', 'error');
      else notify(errorText(err), 'error');
    } finally { setBusyId(''); await load(); }
  }

  function confirmByPhone(v: Visitor) {
    const note = window.prompt(`Đã gọi xác nhận với ai cho khách ${v.fullName}? (ví dụ: chị Lan 0905…)`)?.trim();
    if (!note) return;
    void act(v, () => visitorsApi.decide(v.id, { decision: 'DUYET', note }), 'Đã ghi nhận xác nhận qua điện thoại.');
  }
  function rejectForResident(v: Visitor) {
    const reason = window.prompt(`Lý do cư dân từ chối khách ${v.fullName}?`)?.trim();
    if (!reason) return;
    const note = window.prompt('Đã gọi xác nhận với ai?')?.trim();
    if (!note) return;
    void act(v, () => visitorsApi.decide(v.id, { decision: 'TU_CHOI', reason, note }), 'Đã ghi nhận cư dân từ chối.');
  }

  const resultText = result && (result.allowed
    ? (result.direction === 'IN' ? 'CHO VÀO' : 'ĐÃ GHI RA')
    : 'TỪ CHỐI');

  return <div style={{ display: 'grid', gap: '1.25rem' }}>
    <section className="glass-panel" style={panelStyle}>
      <h2 style={h2Style}><LogIn className="w-4 h-4" style={{ color: 'var(--primary-color)' }} /> Quét mã khách</h2>
      <form onSubmit={submitCode} style={{ display: 'grid', gridTemplateColumns: 'auto minmax(0, 1fr) auto', gap: '.65rem', alignItems: 'end', marginTop: '.75rem' }}>
        <div role="group" aria-label="Chiều" style={{ display: 'flex', gap: '.35rem' }}>
          <button type="button" className={`btn ${direction === 'IN' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setDirection('IN')}><LogIn className="w-4 h-4" /> Vào</button>
          <button type="button" className={`btn ${direction === 'OUT' ? 'btn-primary' : 'btn-secondary'}`} onClick={() => setDirection('OUT')}><LogOut className="w-4 h-4" /> Ra</button>
        </div>
        <label className="form-group" style={{ marginBottom: 0 }}>Mã khách<input className="form-input" value={code} onChange={e => setCode(e.target.value)} placeholder="Gõ mã 12 ký tự, có hay không có gạch đều được" autoComplete="off" /></label>
        <button className="btn btn-primary" type="submit" disabled={scanning}>{scanning ? <RefreshCw className="w-4 h-4 spin" /> : <CheckCircle2 className="w-4 h-4" />} Kiểm tra</button>
      </form>
      {/* camera: Task 6 */}
      {result && <div role="status" style={{ marginTop: '1rem', padding: '1rem 1.25rem', borderRadius: 'var(--radius-md)', border: `2px solid ${result.allowed ? 'var(--success-color)' : 'var(--danger-color)'}`, display: 'flex', alignItems: 'center', gap: '1rem' }}>
        {result.allowed ? <CheckCircle2 className="w-8 h-8" style={{ color: 'var(--success-color)' }} /> : <ShieldX className="w-8 h-8" style={{ color: 'var(--danger-color)' }} />}
        <div>
          <div style={{ fontSize: '1.5rem', fontWeight: 800, color: result.allowed ? 'var(--success-color)' : 'var(--danger-color)' }}>{resultText}</div>
          <div>{result.fullName ?? 'Không rõ tên'}{result.apartmentCode ? ` · Căn ${result.apartmentCode}` : ''}</div>
          {!result.allowed && result.reason && <div style={{ color: 'var(--text-muted)' }}>{LY_DO_QUET[result.reason] ?? result.reason}</div>}
        </div>
      </div>}
    </section>

    <section className="glass-panel" style={panelStyle}>
      <h2 style={h2Style}><UserPlus className="w-4 h-4" style={{ color: 'var(--primary-color)' }} /> Tạo khách vãng lai</h2>
      <form onSubmit={createWalkIn} style={{ display: 'grid', gridTemplateColumns: 'repeat(5, minmax(0, 1fr)) auto', gap: '.65rem', alignItems: 'end', marginTop: '.75rem' }}>
        <label className="form-group" style={{ marginBottom: 0 }}>Họ tên<input className="form-input" required maxLength={100} value={walkIn.fullName} onChange={e => setWalkIn({ ...walkIn, fullName: e.target.value })} /></label>
        <label className="form-group" style={{ marginBottom: 0 }}>Số điện thoại<input className="form-input" maxLength={20} value={walkIn.phone} onChange={e => setWalkIn({ ...walkIn, phone: e.target.value })} placeholder="09…" /></label>
        <label className="form-group" style={{ marginBottom: 0 }}>Căn hộ<input className="form-input" required maxLength={20} value={walkIn.apartmentCode} onChange={e => setWalkIn({ ...walkIn, apartmentCode: e.target.value })} placeholder="A1-101" /></label>
        <label className="form-group" style={{ marginBottom: 0 }}>Biển số<input className="form-input" maxLength={20} value={walkIn.plateNumber} onChange={e => setWalkIn({ ...walkIn, plateNumber: e.target.value })} placeholder="Không bắt buộc" /></label>
        <label className="form-group" style={{ marginBottom: 0 }}>Hiệu lực đến<input className="form-input" type="datetime-local" required value={walkIn.validToLocal} onChange={e => setWalkIn({ ...walkIn, validToLocal: e.target.value })} /></label>
        <button className="btn btn-primary" type="submit" disabled={creating}>{creating ? <RefreshCw className="w-4 h-4 spin" /> : <UserPlus className="w-4 h-4" />} Tạo lượt</button>
      </form>
    </section>

    <section className="glass-panel" style={panelStyle}>
      <h2 style={h2Style}><Phone className="w-4 h-4" style={{ color: 'var(--warning-color)' }} /> Đang chờ cư dân xác nhận <span style={{ color: 'var(--text-muted)', fontSize: '.8rem', fontWeight: 400 }}>· tự cập nhật 5 giây</span></h2>
      {pending.length ? pending.map(v => <div key={v.id} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '1rem', padding: '.8rem 0', borderTop: '1px solid var(--surface-border)', flexWrap: 'wrap' }}>
        <div><b>{v.fullName}</b><small style={{ display: 'block', color: 'var(--text-muted)' }}>Căn {v.apartmentCode}{v.phone ? ` · ${v.phone}` : ''} · tạo {timeText(v.validFrom)}</small>
          {v.status === 'TU_CHOI' && <small style={{ display: 'block', color: 'var(--danger-color)' }}>Từ chối: {v.rejectReason}</small>}</div>
        <div style={{ display: 'flex', gap: '.5rem', flexWrap: 'wrap', alignItems: 'center' }}>
          {v.status === 'CHO_DUYET' && <>
            <span className="badge badge-warning">Chờ cư dân</span>
            <button className="btn btn-secondary" disabled={busyId === v.id} onClick={() => confirmByPhone(v)}><Phone className="w-4 h-4" /> Đã xác nhận qua điện thoại</button>
            <button className="btn btn-secondary" disabled={busyId === v.id} onClick={() => rejectForResident(v)}><XCircle className="w-4 h-4" /> Từ chối hộ</button>
            <button className="btn btn-secondary" disabled={busyId === v.id} onClick={() => void act(v, () => visitorsApi.cancel(v.id), 'Đã hủy lượt khách.')}>Hủy</button>
          </>}
          {v.status === 'HIEU_LUC' && <>
            <span className="badge badge-success">{v.approvalMethod === 'BAO_VE_GOI_DIEN' ? 'Đã xác nhận qua điện thoại' : 'Cư dân đã đồng ý'}</span>
            <button className="btn btn-primary" disabled={scanning} onClick={() => void scan(v.code, 'IN')}><LogIn className="w-4 h-4" /> Cho vào</button>
          </>}
          {v.status === 'TU_CHOI' && <button className="btn btn-secondary" onClick={() => setHidden(h => new Set(h).add(v.id))}>Ẩn</button>}
        </div>
      </div>) : <p style={{ color: 'var(--text-muted)', fontSize: '.85rem' }}>Không có khách vãng lai đang chờ.</p>}
    </section>

    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(340px, 1fr))', gap: '1.25rem', alignItems: 'start' }}>
      <section className="glass-panel" style={panelStyle}>
        <h2 style={h2Style}><Users2 className="w-4 h-4" style={{ color: 'var(--primary-color)' }} /> Khách đăng ký hôm nay</h2>
        {today.length ? today.map(v => <div key={v.id} style={{ padding: '.6rem 0', borderTop: '1px solid var(--surface-border)' }}><b>{v.fullName}</b><small style={{ display: 'block', color: 'var(--text-muted)' }}>Căn {v.apartmentCode} · {timeText(v.validFrom)} – {timeText(v.validTo)}{v.plateNumber ? ` · ${v.plateNumber}` : ''}</small></div>) : <p style={{ color: 'var(--text-muted)', fontSize: '.85rem' }}>Hôm nay chưa có khách đăng ký trước.</p>}
      </section>
      <section className="glass-panel" style={panelStyle}>
        <h2 style={h2Style}><LogOut className="w-4 h-4" style={{ color: 'var(--primary-color)' }} /> Đang trong tòa <span style={{ color: 'var(--text-muted)', fontSize: '.8rem', fontWeight: 400 }}>· {inside.length}</span></h2>
        {inside.length ? inside.map(v => <div key={v.code} style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '1rem', padding: '.6rem 0', borderTop: '1px solid var(--surface-border)' }}>
          <div><b>{v.fullName}</b><small style={{ display: 'block', color: 'var(--text-muted)' }}>Căn {v.apartmentCode ?? '—'} · vào {timeText(v.enteredAt)}</small>
            {v.overdue && <small style={{ display: 'block', color: 'var(--warning-color)' }}>⚠ Quá giờ, chưa ra</small>}</div>
          <button className="btn btn-secondary" disabled={scanning} onClick={() => void scan(v.code, 'OUT')}><LogOut className="w-4 h-4" /> Ghi ra</button>
        </div>) : <p style={{ color: 'var(--text-muted)', fontSize: '.85rem' }}>Không có khách trong tòa.</p>}
      </section>
    </div>
  </div>;
}
```

- [ ] **Step 2: Route**

Trong `src/App.tsx` thêm `import { KhachTab } from './pages/security/KhachTab';` và route con ngay sau `<Route index ... />`:

```tsx
          <Route path="khach" element={<KhachTab />} />
```

- [ ] **Step 3: Build, lint**

`npm run build` → `✓ built`; `npx oxlint` → 0 lỗi.

- [ ] **Step 4: Đi trọn luồng trên trình duyệt**

Đăng nhập `test.security` / `TestSrp@2026`, mở `/security/khach`:
1. Tạo khách vãng lai: tên "Khach UI", căn `A1-101` → thông báo xanh; lượt hiện trong "Đang chờ cư dân xác nhận" với nhãn "Chờ cư dân".
2. Gõ mã của lượt đó (lấy bằng API: `curl ... /residence/visitors?createdBy=BAO_VE&status=CHO_DUYET | jq '.items[0].code'`) vào ô mã, chiều Vào, Kiểm tra → khung đỏ **TỪ CHỐI** "Chưa được duyệt".
3. Bấm **Đã xác nhận qua điện thoại**, nhập "test" → lượt chuyển nhãn "Đã xác nhận qua điện thoại" + nút **Cho vào**.
4. Bấm **Cho vào** → khung xanh **CHO VÀO** tên + căn; lượt rời danh sách chờ; xuất hiện trong "Đang trong tòa".
5. Bấm **Ghi ra** → khung xanh **ĐÃ GHI RA**; danh sách "Đang trong tòa" không còn khách đó.
6. Tạo lượt thứ hai rồi bấm **Hủy** → lượt biến mất.
7. Đăng nhập `cudan.a1` / `CuDan@E2E2026` ở cửa sổ ẩn danh, tạo lượt thứ ba bằng bảo vệ, rồi cư dân duyệt qua API (`PATCH /residence/visitors/{id}/decision {"decision":"DUYET"}` với token cư dân) → trong ≤ 5 giây màn bảo vệ hiện "Cư dân đã đồng ý" mà không cần bấm Làm mới.

Ghi kết quả từng bước vào report.

- [ ] **Step 5: Commit**

```bash
git add src/pages/security/KhachTab.tsx src/App.tsx
git commit -m "feat:[FE][Security] Tab Khach tham: go ma, khach vang lai, cho xac nhan, dang trong toa

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 6: Camera đọc QR

**Files:**
- Create: `src/pages/security/QuetQrCamera.tsx`
- Modify: `src/pages/security/KhachTab.tsx` (vùng `{/* camera: Task 6 */}`)
- Modify: `package.json`, `package-lock.json` (thêm `jsqr`)

**Interfaces:**
- Consumes: hàm `scan(code, direction)` và state `direction` trong `KhachTab`.
- Produces: `export function QuetQrCamera({ onCode }: { onCode: (code: string) => void })`.

- [ ] **Step 1: Cài thư viện**

```bash
npm install jsqr@^1.4.0
```

Expected: `package.json` có `"jsqr"` trong `dependencies`. (jsqr đã kèm sẵn type.)

- [ ] **Step 2: `QuetQrCamera.tsx`**

```tsx
import { useEffect, useRef, useState } from 'react';
import jsQR from 'jsqr';

/**
 * Mở camera sau (nếu có), đọc QR ~4 lần/giây. Gọi onCode MỘT lần cho mỗi mã; cùng mã đọc
 * lại trong 3 giây bị bỏ qua để một lần giơ điện thoại không thành nhiều lượt quét.
 * Tắt hẳn camera khi rời component (cùng cách QuetMatPage).
 */
export function QuetQrCamera({ onCode }: { onCode: (code: string) => void }) {
  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const lastRef = useRef<{ code: string; at: number }>({ code: '', at: 0 });
  const onCodeRef = useRef(onCode);
  onCodeRef.current = onCode;
  const [error, setError] = useState('');

  useEffect(() => {
    let cancelled = false;
    let stream: MediaStream | null = null;
    let timer = 0;

    if (!navigator.mediaDevices?.getUserMedia) {
      setError('Trình duyệt không cho mở camera (cần localhost hoặc HTTPS). Hãy gõ mã.');
      return;
    }
    navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false })
      .then(s => {
        if (cancelled) { s.getTracks().forEach(t => t.stop()); return; }
        stream = s;
        if (videoRef.current) { videoRef.current.srcObject = s; void videoRef.current.play(); }
        timer = window.setInterval(() => {
          const video = videoRef.current, canvas = canvasRef.current;
          if (!video || !canvas || video.readyState < 2) return;
          canvas.width = video.videoWidth; canvas.height = video.videoHeight;
          const ctx = canvas.getContext('2d', { willReadFrequently: true });
          if (!ctx) return;
          ctx.drawImage(video, 0, 0);
          const found = jsQR(ctx.getImageData(0, 0, canvas.width, canvas.height).data, canvas.width, canvas.height);
          if (!found?.data) return;
          const now = Date.now();
          if (found.data === lastRef.current.code && now - lastRef.current.at < 3000) return;
          lastRef.current = { code: found.data, at: now };
          onCodeRef.current(found.data);
        }, 250);
      })
      .catch(() => { if (!cancelled) setError('Không mở được camera. Hãy cấp quyền hoặc gõ mã.'); });

    return () => { cancelled = true; window.clearInterval(timer); stream?.getTracks().forEach(t => t.stop()); };
  }, []);

  if (error) return <p role="alert" style={{ color: 'var(--warning-color)', fontSize: '.85rem', marginTop: '.75rem' }}>{error}</p>;
  return <div style={{ marginTop: '.75rem' }}>
    <video ref={videoRef} muted playsInline style={{ width: '100%', maxWidth: 420, borderRadius: 'var(--radius-md)', background: '#000' }} />
    <canvas ref={canvasRef} style={{ display: 'none' }} />
  </div>;
}
```

- [ ] **Step 3: Gắn vào `KhachTab`**

Thêm import `import { QuetQrCamera } from './QuetQrCamera';` và `Camera, CameraOff` vào import lucide. Thêm state `const [cameraOn, setCameraOn] = useState(false);`. Thay dòng `{/* camera: Task 6 */}` bằng:

```tsx
      <div style={{ marginTop: '.75rem' }}>
        <button type="button" className="btn btn-secondary" onClick={() => setCameraOn(on => !on)}>
          {cameraOn ? <><CameraOff className="w-4 h-4" /> Tắt camera</> : <><Camera className="w-4 h-4" /> Mở camera quét QR</>}
        </button>
        {cameraOn && <QuetQrCamera onCode={qr => void scan(qr, direction)} />}
      </div>
```

- [ ] **Step 4: Build, lint, thử**

`npm run build` → `✓ built`; `npx oxlint` → 0 lỗi.
Trình duyệt ở `localhost:5173/security/khach`: bấm "Mở camera quét QR" → trình duyệt hỏi quyền camera; cho phép → thấy hình. Tạo QR từ mã một lượt `HIEU_LUC` (ví dụ mở `https://api.qrserver.com/v1/create-qr-code/?data=<CODE>` trên điện thoại khác hoặc màn hình khác) và đưa trước camera → khung kết quả hiện như khi gõ mã. Nếu máy không có camera, ghi rõ trong report và chỉ kiểm phần "từ chối quyền" → hiện dòng cảnh báo vàng, ô gõ mã vẫn dùng được.

- [ ] **Step 5: Commit**

```bash
git add package.json package-lock.json src/pages/security/QuetQrCamera.tsx src/pages/security/KhachTab.tsx
git commit -m "feat:[FE][Security] Quet QR bang camera cho tab Khach tham

Co-Authored-By: Claude Opus 5.5 (1M context) <noreply@anthropic.com>"
```

---

### Task 7: Kiểm chứng cuối bằng trình duyệt

Không viết code mới.

- [ ] **Step 1:** `npm run build` và `npx oxlint` trên đầu nhánh → build ✓, 0 lỗi.
- [ ] **Step 2:** Chụp màn (ưu tiên `node .claude/skills/run-smart-apartment-platform/ui.mjs <route>` ở repo chính, đăng nhập `test.security`): sidebar xổ, và từng route `/security`, `/security/khach`, `/security/giao-hang`, `/security/tra-cuu`, `/security/su-co`, `/security/lich-su`. Lưu ảnh vào scratchpad, liệt kê đường dẫn trong report.
- [ ] **Step 3:** Hồi quy 4 tab chuyển nguyên trạng: lập một phiếu giao hàng (căn `A1-101`, đơn vị bất kỳ, SĐT `0909000000`) → hiện trong danh sách; tra cứu cư dân "An" → điền form → "Ghi nhận kết quả" → thông báo xanh; tạo một sự cố → hiện trong danh sách; Lịch sử ra/vào lọc "Khách" → có các lượt quét vừa làm; "Xuất CSV" tải được file.
- [ ] **Step 4:** Quyền: `cudan.a1` không thấy nhóm, `/security/khach` → "Không đủ quyền"; `test.manager` cũng bị chặn.
- [ ] **Step 5:** Báo cáo PASS/FAIL từng bước, kèm ảnh.
