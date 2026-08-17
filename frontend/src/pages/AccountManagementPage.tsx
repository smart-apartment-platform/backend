import { useState, useEffect, useCallback } from 'react';
import { createPortal } from 'react-dom';
import { api, type Account } from '../mocks/api';
import {
  Search, Plus, Lock, Unlock, Filter, Users, ShieldAlert,
  CheckCircle2, Clock, ChevronLeft, ChevronRight, UserCircle2,
  ArrowUpRight, Eye, Edit, Trash2, Download, RefreshCw, X, Save, AlertTriangle
} from 'lucide-react';

/* ─────────────────────── helpers ─────────────────────── */
const ROLE_COLORS: Record<string, { bg: string; color: string; border: string }> = {
  ADMIN:    { bg: 'rgba(244,63,94,0.1)',   color: '#f43f5e', border: 'rgba(244,63,94,0.25)' },
  MANAGER:  { bg: 'rgba(245,158,11,0.1)',  color: '#f59e0b', border: 'rgba(245,158,11,0.25)' },
  RESIDENT: { bg: 'rgba(16,185,129,0.1)',  color: '#10b981', border: 'rgba(16,185,129,0.25)' },
  SECURITY: { bg: 'rgba(99,102,241,0.1)',  color: '#6366f1', border: 'rgba(99,102,241,0.25)' },
};

function RoleBadge({ role }: { role: string }) {
  const s = ROLE_COLORS[role] ?? { bg: 'var(--surface-hover)', color: 'var(--text-secondary)', border: 'var(--surface-border)' };
  return (
    <span style={{ background: s.bg, color: s.color, border: `1px solid ${s.border}`, padding: '0.2rem 0.65rem', borderRadius: '9999px', fontSize: '0.72rem', fontWeight: 700, letterSpacing: '0.04em' }}>
      {role}
    </span>
  );
}

function StatusDot({ status }: { status: string }) {
  const a = status === 'ACTIVE';
  return (
    <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.35rem', padding: '0.2rem 0.65rem', borderRadius: '9999px', fontSize: '0.72rem', fontWeight: 600, background: a ? 'rgba(16,185,129,0.08)' : 'rgba(244,63,94,0.08)', color: a ? 'var(--success-color)' : 'var(--danger-color)', border: `1px solid ${a ? 'rgba(16,185,129,0.2)' : 'rgba(244,63,94,0.2)'}` }}>
      <span style={{ width: 6, height: 6, borderRadius: '50%', background: a ? 'var(--success-color)' : 'var(--danger-color)', display: 'inline-block' }} />
      {a ? 'Active' : 'Locked'}
    </span>
  );
}

/* ─────────────────────── Modal shell ─────────────────────── */
function Modal({ title, onClose, children, width = 480 }: { title: string; onClose: () => void; children: React.ReactNode; width?: number }) {
  useEffect(() => {
    const handler = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose(); };
    // Prevent background scroll
    document.body.style.overflow = 'hidden';
    window.addEventListener('keydown', handler);
    return () => {
      document.body.style.overflow = '';
      window.removeEventListener('keydown', handler);
    };
  }, [onClose]);

  return createPortal(
    <div
      style={{ position: 'fixed', inset: 0, background: 'rgba(0,0,0,0.6)', backdropFilter: 'blur(6px)', WebkitBackdropFilter: 'blur(6px)', zIndex: 9999, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: '1rem' }}
      onClick={e => { if (e.target === e.currentTarget) onClose(); }}
    >
      <div className="fade-in" style={{ background: 'var(--surface-solid)', border: '1px solid var(--surface-border)', borderRadius: 'var(--radius-lg)', boxShadow: '0 32px 64px rgba(0,0,0,0.35)', width: '100%', maxWidth: width, overflow: 'hidden', maxHeight: '90vh', overflowY: 'auto' }}>
        {title && (
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '1.125rem 1.5rem', borderBottom: '1px solid var(--surface-border)' }}>
            <h3 style={{ fontSize: '1rem', fontWeight: 700, margin: 0 }}>{title}</h3>
            <button className="btn-icon" onClick={onClose}><X className="w-5 h-5" /></button>
          </div>
        )}
        {children}
      </div>
    </div>,
    document.body
  );
}

/* ─────────────────────── Detail Modal ─────────────────────── */
function DetailModal({ account, onClose, onEdit }: { account: Account; onClose: () => void; onEdit: () => void }) {
  const c = ROLE_COLORS[account.role];

  const activity = [
    { label: 'Đăng nhập thành công', sub: 'Chrome · 192.168.1.10', time: '16:20 hôm nay', ok: true },
    { label: 'Cập nhật hồ sơ', sub: 'Firefox · 192.168.1.10', time: '14:05 hôm nay', ok: true },
    { label: 'Đăng nhập thất bại', sub: 'Safari · 113.190.23.4', time: 'Hôm qua 22:11', ok: false },
  ];

  return (
    <Modal title="" onClose={onClose} width={520}>
      {/* Cover header with gradient — avatar is fully inside */}
      <div style={{ position: 'relative', background: `linear-gradient(135deg, ${c.color}ee 0%, ${c.color}88 100%)`, padding: '1.5rem 1.5rem 1.25rem', overflow: 'hidden' }}>
        {/* decorative circles */}
        <div style={{ position: 'absolute', right: -30, top: -30, width: 130, height: 130, borderRadius: '50%', background: 'rgba(255,255,255,0.08)', pointerEvents: 'none' }} />
        <div style={{ position: 'absolute', right: 50, top: 40, width: 60, height: 60, borderRadius: '50%', background: 'rgba(255,255,255,0.06)', pointerEvents: 'none' }} />
        <div style={{ position: 'absolute', left: -20, bottom: -20, width: 100, height: 100, borderRadius: '50%', background: 'rgba(255,255,255,0.05)', pointerEvents: 'none' }} />

        {/* Top row: label + close button */}
        <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', marginBottom: '1.25rem', position: 'relative', zIndex: 1 }}>
          <div style={{ fontSize: '0.65rem', fontWeight: 700, color: 'rgba(255,255,255,0.6)', letterSpacing: '0.1em', textTransform: 'uppercase' }}>Chi tiết tài khoản</div>
          <button className="btn-icon" onClick={onClose} style={{ color: 'rgba(255,255,255,0.9)', background: 'rgba(255,255,255,0.15)', border: '1px solid rgba(255,255,255,0.25)' }}>
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Bottom row: avatar + name + badges */}
        <div style={{ display: 'flex', alignItems: 'center', gap: '1rem', position: 'relative', zIndex: 1 }}>
          <div style={{ width: 60, height: 60, borderRadius: '50%', background: 'rgba(255,255,255,0.18)', border: '2px solid rgba(255,255,255,0.35)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: '#fff', flexShrink: 0 }}>
            <UserCircle2 className="w-8 h-8" />
          </div>
          <div style={{ flex: 1, minWidth: 0 }}>
            <div style={{ fontSize: '1.35rem', fontWeight: 800, color: '#fff', lineHeight: 1.2, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{account.username}</div>
            <div style={{ fontSize: '0.72rem', color: 'rgba(255,255,255,0.65)', fontFamily: 'monospace', marginTop: '0.2rem' }}>{account.id}</div>
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-end', gap: '0.375rem', flexShrink: 0 }}>
            {/* White badges for cover — always readable on any gradient */}
            <span style={{ background: 'rgba(255,255,255,0.25)', color: '#fff', border: '1px solid rgba(255,255,255,0.4)', padding: '0.2rem 0.65rem', borderRadius: '9999px', fontSize: '0.72rem', fontWeight: 700, letterSpacing: '0.04em' }}>
              {account.role}
            </span>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: '0.35rem', background: 'rgba(255,255,255,0.2)', color: '#fff', border: '1px solid rgba(255,255,255,0.35)', padding: '0.2rem 0.65rem', borderRadius: '9999px', fontSize: '0.72rem', fontWeight: 600 }}>
              <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#fff', display: 'inline-block' }} />
              {account.status === 'ACTIVE' ? 'Active' : 'Locked'}
            </span>
          </div>
        </div>
      </div>

      <div style={{ padding: '0 1.5rem 1.5rem' }}>
        {/* Info grid */}
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.625rem', marginBottom: '1.25rem' }}>
          {[
            { icon: '🆔', label: 'ID tài khoản', value: account.id, mono: true },
            { icon: '👤', label: 'Tên đăng nhập', value: account.username },
            { icon: '🔑', label: 'Vai trò', value: account.role },
            { icon: '📅', label: 'Ngày tạo', value: account.createdAt },
            { icon: '📍', label: 'Trạng thái', value: account.status === 'ACTIVE' ? 'Đang hoạt động' : 'Bị khóa' },
            { icon: '🕐', label: 'Đăng nhập cuối', value: '17/08/2026 16:20' },
          ].map(f => (
            <div key={f.label} style={{ background: 'var(--surface-color)', borderRadius: 'var(--radius-md)', padding: '0.75rem', border: '1px solid var(--surface-border)', transition: 'border-color 0.2s' }}>
              <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: '0.3rem' }}>{f.icon} {f.label}</div>
              <div style={{ fontWeight: 600, fontSize: '0.85rem', fontFamily: f.mono ? 'monospace' : undefined, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{f.value}</div>
            </div>
          ))}
        </div>

        {/* Activity mini-log */}
        <div style={{ borderRadius: 'var(--radius-md)', border: '1px solid var(--surface-border)', overflow: 'hidden', marginBottom: '1.25rem' }}>
          <div style={{ padding: '0.625rem 1rem', background: 'var(--input-bg)', fontSize: '0.7rem', fontWeight: 700, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', borderBottom: '1px solid var(--surface-border)' }}>
            📋 Hoạt động gần đây
          </div>
          {activity.map((a, i) => (
            <div key={i} style={{ display: 'flex', alignItems: 'center', gap: '0.75rem', padding: '0.625rem 1rem', borderBottom: i < activity.length - 1 ? '1px solid var(--surface-border)' : 'none', background: i % 2 === 0 ? 'transparent' : 'var(--surface-color)' }}>
              <div style={{ width: 8, height: 8, borderRadius: '50%', flexShrink: 0, background: a.ok ? 'var(--success-color)' : 'var(--danger-color)', boxShadow: `0 0 6px ${a.ok ? 'var(--success-color)' : 'var(--danger-color)'}` }} />
              <div style={{ flex: 1, minWidth: 0 }}>
                <div style={{ fontSize: '0.8rem', fontWeight: 500, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>{a.label}</div>
                <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>{a.sub}</div>
              </div>
              <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>{a.time}</div>
            </div>
          ))}
        </div>

        {/* Footer actions */}
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.625rem' }}>
          <button className="btn btn-secondary" onClick={onClose}>Đóng</button>
          <button className="btn btn-primary" onClick={onEdit}>
            <Edit className="w-4 h-4" /> Chỉnh sửa
          </button>
        </div>
      </div>
    </Modal>
  );
}

/* ─────────────────────── Edit Modal ─────────────────────── */
function EditModal({ account, onClose, onSave }: { account: Account; onClose: () => void; onSave: (updated: Account) => void }) {
  const [form, setForm] = useState({ username: account.username, role: account.role, status: account.status });
  const [saving, setSaving] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const updated = await api.updateAccount(account.id, form);
      onSave(updated);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal title="Chỉnh sửa tài khoản" onClose={onClose}>
      <form onSubmit={handleSubmit}>
        <div style={{ padding: '1.5rem', display: 'flex', flexDirection: 'column', gap: '1.125rem' }}>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">ID tài khoản</label>
            <input className="form-input" value={account.id} disabled style={{ opacity: 0.5 }} />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">Tên đăng nhập</label>
            <input
              className="form-input"
              value={form.username}
              onChange={e => setForm(f => ({ ...f, username: e.target.value }))}
              required
            />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">Vai trò</label>
            <select
              className="form-input"
              value={form.role}
              onChange={e => setForm(f => ({ ...f, role: e.target.value as Account['role'] }))}
            >
              <option value="ADMIN">ADMIN – Quản trị viên</option>
              <option value="MANAGER">MANAGER – Ban quản lý</option>
              <option value="RESIDENT">RESIDENT – Cư dân</option>
              <option value="SECURITY">SECURITY – Bảo vệ</option>
            </select>
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">Trạng thái</label>
            <select
              className="form-input"
              value={form.status}
              onChange={e => setForm(f => ({ ...f, status: e.target.value as Account['status'] }))}
            >
              <option value="ACTIVE">Hoạt động</option>
              <option value="LOCKED">Bị khóa</option>
            </select>
          </div>
        </div>

        <div style={{ padding: '1rem 1.5rem', borderTop: '1px solid var(--surface-border)', display: 'flex', justifyContent: 'flex-end', gap: '0.75rem' }}>
          <button type="button" className="btn btn-secondary" onClick={onClose}>Hủy</button>
          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving ? <><RefreshCw className="w-4 h-4 spin" /> Đang lưu...</> : <><Save className="w-4 h-4" /> Lưu thay đổi</>}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ─────────────────────── Delete Confirm Modal ─────────────────────── */
function DeleteModal({ account, onClose, onConfirm }: { account: Account; onClose: () => void; onConfirm: () => void }) {
  const [deleting, setDeleting] = useState(false);

  const handleDelete = async () => {
    setDeleting(true);
    try {
      await api.deleteAccount(account.id);
      onConfirm();
      onClose();
    } finally {
      setDeleting(false);
    }
  };

  return (
    <Modal title="Xác nhận xóa tài khoản" onClose={onClose} width={420}>
      <div style={{ padding: '1.5rem' }}>
        <div style={{ display: 'flex', gap: '1rem', marginBottom: '1.25rem' }}>
          <div style={{ width: 44, height: 44, borderRadius: 'var(--radius-md)', background: 'var(--danger-light)', display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'var(--danger-color)', flexShrink: 0 }}>
            <AlertTriangle className="w-6 h-6" />
          </div>
          <div>
            <p style={{ color: 'var(--text-primary)', fontWeight: 500, marginBottom: '0.375rem' }}>
              Bạn sắp xóa tài khoản <b style={{ color: 'var(--danger-color)' }}>"{account.username}"</b>.
            </p>
            <p style={{ color: 'var(--text-muted)', fontSize: '0.875rem' }}>
              Hành động này không thể hoàn tác. Mọi dữ liệu liên quan đến tài khoản này sẽ bị xóa vĩnh viễn.
            </p>
          </div>
        </div>

        <div style={{ background: 'var(--danger-light)', borderRadius: 'var(--radius-md)', padding: '0.75rem 1rem', border: '1px solid rgba(244,63,94,0.2)', marginBottom: '1.25rem', fontSize: '0.825rem', color: 'var(--danger-color)' }}>
          ID: <b style={{ fontFamily: 'monospace' }}>{account.id}</b> · Vai trò: <b>{account.role}</b>
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.75rem' }}>
          <button className="btn btn-secondary" onClick={onClose}>Hủy bỏ</button>
          <button
            className="btn"
            style={{ background: 'var(--danger-color)', color: 'white', boxShadow: '0 4px 14px rgba(244,63,94,0.35)' }}
            onClick={handleDelete}
            disabled={deleting}
          >
            {deleting ? <><RefreshCw className="w-4 h-4 spin" /> Đang xóa...</> : <><Trash2 className="w-4 h-4" /> Xác nhận xóa</>}
          </button>
        </div>
      </div>
    </Modal>
  );
}

/* ─────────────────────── Create Modal ─────────────────────── */
function CreateModal({ onClose, onCreate }: { onClose: () => void; onCreate: (acc: Account) => void }) {
  const [form, setForm] = useState({ username: '', role: 'RESIDENT' as Account['role'], status: 'ACTIVE' as Account['status'] });
  const [saving, setSaving] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    try {
      const created = await api.createAccount(form);
      onCreate(created);
      onClose();
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal title="Tạo tài khoản mới" onClose={onClose}>
      <form onSubmit={handleSubmit}>
        <div style={{ padding: '1.5rem', display: 'flex', flexDirection: 'column', gap: '1.125rem' }}>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">Tên đăng nhập <span style={{ color: 'var(--danger-color)' }}>*</span></label>
            <input
              className="form-input"
              placeholder="VD: nguyen_van_a"
              value={form.username}
              onChange={e => setForm(f => ({ ...f, username: e.target.value }))}
              required
            />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">Mật khẩu <span style={{ color: 'var(--danger-color)' }}>*</span></label>
            <input className="form-input" type="password" placeholder="Ít nhất 8 ký tự" required />
          </div>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label">Vai trò</label>
            <select
              className="form-input"
              value={form.role}
              onChange={e => setForm(f => ({ ...f, role: e.target.value as Account['role'] }))}
            >
              <option value="ADMIN">ADMIN – Quản trị viên</option>
              <option value="MANAGER">MANAGER – Ban quản lý</option>
              <option value="RESIDENT">RESIDENT – Cư dân</option>
              <option value="SECURITY">SECURITY – Bảo vệ</option>
            </select>
          </div>
        </div>

        <div style={{ padding: '1rem 1.5rem', borderTop: '1px solid var(--surface-border)', display: 'flex', justifyContent: 'flex-end', gap: '0.75rem' }}>
          <button type="button" className="btn btn-secondary" onClick={onClose}>Hủy</button>
          <button type="submit" className="btn btn-primary" disabled={saving}>
            {saving ? <><RefreshCw className="w-4 h-4 spin" /> Đang tạo...</> : <><Plus className="w-4 h-4" /> Tạo tài khoản</>}
          </button>
        </div>
      </form>
    </Modal>
  );
}

/* ─────────────────────── Main Page ─────────────────────── */
type ModalState =
  | { type: 'view'; account: Account }
  | { type: 'edit'; account: Account }
  | { type: 'delete'; account: Account }
  | { type: 'create' }
  | null;

export function AccountManagementPage() {
  const [accounts, setAccounts] = useState<Account[]>([]);
  const [loading, setLoading] = useState(true);
  const [searchTerm, setSearchTerm] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [selectedIds, setSelectedIds] = useState<Set<string>>(new Set());
  const [refreshing, setRefreshing] = useState(false);
  const [modal, setModal] = useState<ModalState>(null);
  const [toast, setToast] = useState('');

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(''), 3000);
  };

  const loadAccounts = useCallback(async () => {
    setLoading(true);
    const data = await api.getAccounts();
    setAccounts(data);
    setLoading(false);
  }, []);

  useEffect(() => { loadAccounts(); }, [loadAccounts]);

  const handleRefresh = async () => {
    setRefreshing(true);
    await loadAccounts();
    setRefreshing(false);
  };

  const handleToggleStatus = async (id: string) => {
    await api.toggleAccountStatus(id);
    setAccounts(prev => prev.map(a => a.id === id ? { ...a, status: a.status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE' } : a));
    showToast('Đã cập nhật trạng thái tài khoản.');
  };

  const handleSelectAll = (e: React.ChangeEvent<HTMLInputElement>) => {
    setSelectedIds(e.target.checked ? new Set(filteredAccounts.map(a => a.id)) : new Set());
  };

  const handleSelectOne = (id: string) => {
    const next = new Set(selectedIds);
    next.has(id) ? next.delete(id) : next.add(id);
    setSelectedIds(next);
  };

  const filteredAccounts = accounts.filter(a =>
    a.username.toLowerCase().includes(searchTerm.toLowerCase()) &&
    (roleFilter ? a.role === roleFilter : true)
  );

  const totalActive = accounts.filter(a => a.status === 'ACTIVE').length;
  const totalLocked = accounts.filter(a => a.status === 'LOCKED').length;

  return (
    <div className="fade-in" style={{ display: 'flex', flexDirection: 'column', gap: '1.25rem' }}>

      {/* Toast */}
      {toast && (
        <div className="fade-in" style={{ position: 'fixed', bottom: '2rem', right: '2rem', background: 'var(--surface-solid)', border: '1px solid var(--success-color)', color: 'var(--success-color)', padding: '0.75rem 1.25rem', borderRadius: 'var(--radius-md)', boxShadow: 'var(--shadow-lg)', zIndex: 9999, display: 'flex', alignItems: 'center', gap: '0.5rem', fontSize: '0.875rem', fontWeight: 500 }}>
          <CheckCircle2 className="w-4 h-4" /> {toast}
        </div>
      )}

      {/* Modals */}
      {modal?.type === 'view'   && <DetailModal account={modal.account} onClose={() => setModal(null)} onEdit={() => setModal({ type: 'edit', account: modal.account })} />}
      {modal?.type === 'edit'   && (
        <EditModal account={modal.account} onClose={() => setModal(null)}
          onSave={updated => {
            setAccounts(prev => prev.map(a => a.id === updated.id ? updated : a));
            showToast('Đã cập nhật tài khoản thành công.');
          }} />
      )}
      {modal?.type === 'delete' && (
        <DeleteModal account={modal.account} onClose={() => setModal(null)}
          onConfirm={() => {
            setAccounts(prev => prev.filter(a => a.id !== modal.account.id));
            showToast('Đã xóa tài khoản thành công.');
          }} />
      )}
      {modal?.type === 'create' && (
        <CreateModal onClose={() => setModal(null)}
          onCreate={acc => {
            setAccounts(prev => [acc, ...prev]);
            showToast('Tạo tài khoản thành công.');
          }} />
      )}

      {/* Page Header */}
      <div style={{ display: 'flex', alignItems: 'flex-start', justifyContent: 'space-between', flexWrap: 'wrap', gap: '1rem' }}>
        <div>
          <h1 style={{ fontSize: '1.375rem', fontWeight: 700, marginBottom: '0.2rem' }}>Quản lý tài khoản</h1>
          <p style={{ color: 'var(--text-muted)', fontSize: '0.825rem' }}>Theo dõi và phân quyền truy cập hệ thống</p>
        </div>
        <div style={{ display: 'flex', gap: '0.625rem', alignItems: 'center' }}>
          <button className="btn btn-secondary" style={{ padding: '0.5rem 0.875rem', fontSize: '0.825rem' }} onClick={handleRefresh}>
            <RefreshCw className={`w-4 h-4 ${refreshing ? 'spin' : ''}`} /> Làm mới
          </button>
          <button className="btn btn-secondary" style={{ padding: '0.5rem 0.875rem', fontSize: '0.825rem' }}>
            <Download className="w-4 h-4" /> Xuất dữ liệu
          </button>
          <button className="btn btn-primary" style={{ padding: '0.5rem 1rem', fontSize: '0.825rem' }} onClick={() => setModal({ type: 'create' })}>
            <Plus className="w-4 h-4" /> Thêm tài khoản
          </button>
        </div>
      </div>

      {/* Stat Cards */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: '1rem' }}>
        {[
          { label: 'Tổng tài khoản', value: accounts.length, icon: <Users className="w-4 h-4"/>, color: 'var(--primary-color)', trend: '+12%' },
          { label: 'Hoạt động', value: totalActive, icon: <CheckCircle2 className="w-4 h-4"/>, color: 'var(--success-color)', trend: '+4%' },
          { label: 'Bị khóa', value: totalLocked, icon: <ShieldAlert className="w-4 h-4"/>, color: 'var(--danger-color)' },
          { label: 'Trực tuyến (24h)', value: 12, icon: <Clock className="w-4 h-4"/>, color: 'var(--warning-color)' },
        ].map(s => (
          <div key={s.label} style={{ background: 'var(--surface-solid)', border: '1px solid var(--surface-border)', borderRadius: 'var(--radius-lg)', padding: '1.125rem 1.25rem', display: 'flex', flexDirection: 'column', gap: '0.5rem', transition: 'box-shadow 0.2s, border-color 0.2s' }}
            onMouseEnter={e => { (e.currentTarget as HTMLElement).style.boxShadow = 'var(--shadow-md)'; (e.currentTarget as HTMLElement).style.borderColor = 'var(--surface-border-hover)'; }}
            onMouseLeave={e => { (e.currentTarget as HTMLElement).style.boxShadow = ''; (e.currentTarget as HTMLElement).style.borderColor = 'var(--surface-border)'; }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
              <span style={{ fontSize: '0.75rem', fontWeight: 600, color: 'var(--text-secondary)', textTransform: 'uppercase', letterSpacing: '0.04em' }}>{s.label}</span>
              <span style={{ color: s.color, background: `${s.color}1a`, padding: '0.35rem', borderRadius: 'var(--radius-sm)', display: 'flex' }}>{s.icon}</span>
            </div>
            <div style={{ display: 'flex', alignItems: 'flex-end', gap: '0.5rem' }}>
              <span style={{ fontSize: '1.875rem', fontWeight: 700, lineHeight: 1, color: s.color }}>{s.value}</span>
              {s.trend && <span style={{ fontSize: '0.75rem', color: 'var(--success-color)', display: 'flex', alignItems: 'center', gap: '2px', paddingBottom: '2px', fontWeight: 600 }}><ArrowUpRight className="w-3 h-3" />{s.trend}</span>}
            </div>
          </div>
        ))}
      </div>

      {/* Table Card */}
      <div style={{ background: 'var(--surface-solid)', border: '1px solid var(--surface-border)', borderRadius: 'var(--radius-lg)', overflow: 'hidden', boxShadow: 'var(--shadow-sm)' }}>
        {/* Toolbar */}
        <div style={{ padding: '0.875rem 1.25rem', borderBottom: '1px solid var(--surface-border)', display: 'flex', alignItems: 'center', gap: '0.75rem', flexWrap: 'wrap' }}>
          <div style={{ position: 'relative', flex: '1 1 220px', maxWidth: 300 }}>
            <Search className="w-4 h-4" style={{ position: 'absolute', left: '0.75rem', top: '50%', transform: 'translateY(-50%)', color: 'var(--text-muted)', pointerEvents: 'none' }} />
            <input type="text" className="form-input" placeholder="Tìm kiếm tài khoản..."
              style={{ paddingLeft: '2.25rem', paddingTop: '0.5rem', paddingBottom: '0.5rem', fontSize: '0.825rem' }}
              value={searchTerm} onChange={e => setSearchTerm(e.target.value)} />
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
            <Filter className="w-4 h-4" style={{ color: 'var(--text-muted)' }} />
            <select className="form-input" value={roleFilter} onChange={e => setRoleFilter(e.target.value)}
              style={{ appearance: 'none', cursor: 'pointer', fontSize: '0.825rem', paddingTop: '0.5rem', paddingBottom: '0.5rem', minWidth: 140 }}>
              <option value="">Tất cả vai trò</option>
              <option value="ADMIN">ADMIN</option>
              <option value="MANAGER">MANAGER</option>
              <option value="RESIDENT">RESIDENT</option>
              <option value="SECURITY">SECURITY</option>
            </select>
          </div>
          <div style={{ flex: 1 }} />
          {selectedIds.size > 0 && (
            <div className="fade-in" style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
              <span style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>Đã chọn <b style={{ color: 'var(--primary-color)' }}>{selectedIds.size}</b></span>
              <button className="btn" style={{ background: 'var(--warning-light)', color: 'var(--warning-color)', border: '1px solid rgba(245,158,11,0.25)', padding: '0.4rem 0.875rem', fontSize: '0.8rem' }}>
                <Lock className="w-3.5 h-3.5" /> Khóa hàng loạt
              </button>
              <button className="btn" style={{ background: 'var(--danger-light)', color: 'var(--danger-color)', border: '1px solid rgba(244,63,94,0.25)', padding: '0.4rem 0.875rem', fontSize: '0.8rem' }}>
                <Trash2 className="w-3.5 h-3.5" /> Xóa hàng loạt
              </button>
            </div>
          )}
          <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>{filteredAccounts.length} kết quả</span>
        </div>

        {/* Table */}
        <div style={{ overflowX: 'auto' }}>
          <table style={{ width: '100%', borderCollapse: 'separate', borderSpacing: 0, minWidth: 760 }}>
            <thead>
              <tr style={{ background: 'var(--input-bg)' }}>
                <th style={{ width: 40, padding: '0.625rem 1rem', textAlign: 'left', borderBottom: '1px solid var(--surface-border)' }}>
                  <input type="checkbox" className="custom-checkbox" checked={filteredAccounts.length > 0 && selectedIds.size === filteredAccounts.length} onChange={handleSelectAll} />
                </th>
                {['Tài khoản', 'Vai trò', 'Ngày tạo', 'Trạng thái', 'Thao tác'].map((h, i) => (
                  <th key={h} style={{ padding: '0.625rem 1rem', textAlign: i === 4 ? 'right' : 'left', borderBottom: '1px solid var(--surface-border)', fontSize: '0.7rem', fontWeight: 700, color: 'var(--text-muted)', textTransform: 'uppercase', letterSpacing: '0.06em', whiteSpace: 'nowrap' }}>
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {loading ? (
                Array.from({ length: 5 }).map((_, i) => (
                  <tr key={i}>
                    {[40, 200, 100, 100, 90, 140].map((w, j) => (
                      <td key={j} style={{ padding: '0.875rem 1rem', borderBottom: '1px solid var(--surface-border)' }}>
                        <div className="skeleton skeleton-text" style={{ width: w, height: j === 1 ? 36 : 16 }} />
                      </td>
                    ))}
                  </tr>
                ))
              ) : filteredAccounts.length === 0 ? (
                <tr>
                  <td colSpan={6} style={{ padding: '4rem', textAlign: 'center', color: 'var(--text-muted)', fontSize: '0.875rem' }}>
                    <Search className="w-8 h-8" style={{ margin: '0 auto 0.75rem', opacity: 0.4, display: 'block' }} />
                    Không tìm thấy tài khoản nào phù hợp.
                  </td>
                </tr>
              ) : (
                filteredAccounts.map((acc, idx) => {
                  const isSel = selectedIds.has(acc.id);
                  const isLast = idx === filteredAccounts.length - 1;
                  const c = ROLE_COLORS[acc.role];
                  return (
                    <tr key={acc.id} style={{ background: isSel ? 'var(--primary-light)' : '', transition: 'background 0.15s', position: 'relative' }}
                      onMouseEnter={e => { if (!isSel) (e.currentTarget as HTMLElement).style.background = 'var(--surface-border)'; }}
                      onMouseLeave={e => { if (!isSel) (e.currentTarget as HTMLElement).style.background = ''; }}
                    >
                      <td style={{ padding: '0.75rem 1rem', borderBottom: isLast ? 'none' : '1px solid var(--surface-border)', position: 'relative' }}>
                        {isSel && <span style={{ position: 'absolute', left: 0, top: 0, bottom: 0, width: 3, background: 'var(--primary-color)', borderRadius: '0 3px 3px 0' }} />}
                        <input type="checkbox" className="custom-checkbox" checked={isSel} onChange={() => handleSelectOne(acc.id)} />
                      </td>
                      <td style={{ padding: '0.75rem 1rem', borderBottom: isLast ? 'none' : '1px solid var(--surface-border)' }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '0.75rem' }}>
                          <div style={{ width: 34, height: 34, borderRadius: '50%', flexShrink: 0, background: `linear-gradient(135deg, ${c.color}33, ${c.color}11)`, border: `1px solid ${c.border}`, display: 'flex', alignItems: 'center', justifyContent: 'center', color: c.color }}>
                            <UserCircle2 className="w-5 h-5" />
                          </div>
                          <div>
                            <div style={{ fontWeight: 600, fontSize: '0.875rem' }}>{acc.username}</div>
                            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', fontFamily: 'monospace' }}>{acc.id}</div>
                          </div>
                        </div>
                      </td>
                      <td style={{ padding: '0.75rem 1rem', borderBottom: isLast ? 'none' : '1px solid var(--surface-border)' }}>
                        <RoleBadge role={acc.role} />
                      </td>
                      <td style={{ padding: '0.75rem 1rem', borderBottom: isLast ? 'none' : '1px solid var(--surface-border)', color: 'var(--text-secondary)', fontSize: '0.825rem' }}>
                        {acc.createdAt}
                      </td>
                      <td style={{ padding: '0.75rem 1rem', borderBottom: isLast ? 'none' : '1px solid var(--surface-border)' }}>
                        <StatusDot status={acc.status} />
                      </td>
                      <td style={{ padding: '0.75rem 1rem', borderBottom: isLast ? 'none' : '1px solid var(--surface-border)', textAlign: 'right' }}>
                        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'flex-end', gap: '0.125rem' }}>
                          <button className="btn-icon" title="Xem chi tiết" onClick={() => setModal({ type: 'view', account: acc })}>
                            <Eye className="w-4 h-4" />
                          </button>
                          <button className="btn-icon" title="Chỉnh sửa" onClick={() => setModal({ type: 'edit', account: acc })}>
                            <Edit className="w-4 h-4" />
                          </button>
                          <button className="btn-icon" title={acc.status === 'ACTIVE' ? 'Khóa tài khoản' : 'Mở khóa tài khoản'}
                            onClick={() => handleToggleStatus(acc.id)}
                            style={{ color: acc.status === 'ACTIVE' ? 'var(--warning-color)' : 'var(--success-color)' }}>
                            {acc.status === 'ACTIVE' ? <Lock className="w-4 h-4" /> : <Unlock className="w-4 h-4" />}
                          </button>
                          <button className="btn-icon" title="Xóa tài khoản" style={{ color: 'var(--danger-color)' }}
                            onClick={() => setModal({ type: 'delete', account: acc })}>
                            <Trash2 className="w-4 h-4" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Pagination */}
        <div style={{ padding: '0.75rem 1.25rem', borderTop: '1px solid var(--surface-border)', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <span style={{ fontSize: '0.775rem', color: 'var(--text-muted)' }}>
            Hiển thị <b style={{ color: 'var(--text-secondary)' }}>{filteredAccounts.length}</b> / <b style={{ color: 'var(--text-secondary)' }}>{accounts.length}</b> tài khoản
          </span>
          <div style={{ display: 'flex', gap: '0.375rem', alignItems: 'center' }}>
            <button className="btn-icon" disabled style={{ opacity: 0.4 }}><ChevronLeft className="w-4 h-4" /></button>
            <button className="btn btn-secondary" style={{ padding: '0.3rem 0.7rem', fontSize: '0.775rem', fontWeight: 700, color: 'var(--primary-color)', borderColor: 'var(--primary-color)' }}>1</button>
            <button className="btn-icon" disabled style={{ opacity: 0.4 }}><ChevronRight className="w-4 h-4" /></button>
          </div>
        </div>
      </div>
    </div>
  );
}
