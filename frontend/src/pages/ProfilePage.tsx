import { useState, useEffect } from 'react';
import { api, type UserProfile } from '../mocks/api';
import { Save, Mail, Phone, Home, ShieldCheck, Edit3, Shield, Key, History, Activity, Smartphone, User } from 'lucide-react';

export function ProfilePage() {
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [isEditing, setIsEditing] = useState(false);
  const [formData, setFormData] = useState<Partial<UserProfile>>({});
  const [isSaving, setIsSaving] = useState(false);
  const [message, setMessage] = useState('');
  const [activeTab, setActiveTab] = useState<'info' | 'security' | 'activity'>('info');

  useEffect(() => {
    api.getProfile().then(p => {
      setProfile(p);
      setFormData(p);
    });
  }, []);

  const handleChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    setFormData({ ...formData, [e.target.name]: e.target.value });
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsSaving(true);
    try {
      const updated = await api.updateProfile(formData);
      setProfile(updated);
      setIsEditing(false);
      setMessage('Cập nhật thông tin thành công!');
      setTimeout(() => setMessage(''), 3000);
    } finally {
      setIsSaving(false);
    }
  };

  if (!profile) return (
    <div className="fade-in">
      <div className="skeleton skeleton-text" style={{ width: '200px', height: '2rem', marginBottom: '2rem' }}></div>
      <div className="glass-panel" style={{ padding: '2rem' }}>
        <div className="skeleton skeleton-avatar" style={{ width: '120px', height: '120px', marginBottom: '2rem' }}></div>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '2rem' }}>
          <div><div className="skeleton skeleton-text"></div><div className="skeleton skeleton-text" style={{ height: '40px' }}></div></div>
          <div><div className="skeleton skeleton-text"></div><div className="skeleton skeleton-text" style={{ height: '40px' }}></div></div>
        </div>
      </div>
    </div>
  );

  return (
    <div className="fade-in">
      <div className="flex justify-between items-center mb-6">
        <div>
          <h1 style={{ marginBottom: '0.25rem' }}>Hồ sơ của tôi</h1>
          <p style={{ color: 'var(--text-muted)', fontSize: '0.875rem' }}>Quản lý thông tin cá nhân và bảo mật</p>
        </div>
        {!isEditing && activeTab === 'info' && (
          <button className="btn btn-primary" onClick={() => setIsEditing(true)}>
            <Edit3 className="w-4 h-4" /> Chỉnh sửa hồ sơ
          </button>
        )}
      </div>
      
      {message && (
        <div className="glass-panel fade-in" style={{ padding: '1rem 1.5rem', marginBottom: '1.5rem', background: 'var(--success-light)', borderColor: 'var(--success-color)', color: 'var(--success-color)', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
          <ShieldCheck className="w-5 h-5" /> {message}
        </div>
      )}

      <div className="glass-panel" style={{ overflow: 'hidden' }}>
        {/* Cover Image */}
        <div style={{ height: '160px', background: 'linear-gradient(135deg, var(--primary-color) 0%, #312e81 100%)', position: 'relative' }}>
          <div style={{ position: 'absolute', inset: 0, opacity: 0.1, backgroundImage: 'radial-gradient(#fff 1px, transparent 1px)', backgroundSize: '20px 20px' }}></div>
        </div>
        
        <div style={{ padding: '0 2.5rem 0', position: 'relative' }}>
          {/* Avatar Section */}
          <div className="flex justify-between items-end" style={{ marginTop: '-60px', marginBottom: '1.5rem' }}>
            <div className="flex items-end gap-6">
              <img 
                src={profile.avatar} 
                alt="Profile" 
                style={{ width: '120px', height: '120px', borderRadius: 'var(--radius-xl)', objectFit: 'cover', border: '4px solid var(--surface-color)', background: 'var(--surface-color)', boxShadow: 'var(--shadow-md)' }} 
              />
              <div style={{ paddingBottom: '0.5rem' }}>
                <h2 style={{ fontSize: '1.875rem', marginBottom: '0.25rem', color: '#ffffff', textShadow: '0 2px 4px rgba(0,0,0,0.5)' }}>{profile.name}</h2>
                <div className="flex items-center gap-3">
                  <span className="badge badge-primary" style={{ background: '#4f46e5', color: '#ffffff', border: 'none' }}>{profile.role}</span>
                  <span style={{ color: 'rgba(255,255,255,0.8)', fontSize: '0.875rem', textShadow: '0 1px 2px rgba(0,0,0,0.5)' }}>ID: {profile.id}</span>
                </div>
              </div>
            </div>
          </div>
          
          {/* Tabs */}
          <div className="tabs">
            <div className={`tab ${activeTab === 'info' ? 'active' : ''}`} onClick={() => setActiveTab('info')}>
              <User className="w-4 h-4 inline mr-2" style={{ marginRight: 8 }} /> Thông tin chung
            </div>
            <div className={`tab ${activeTab === 'security' ? 'active' : ''}`} onClick={() => setActiveTab('security')}>
              <Shield className="w-4 h-4 inline mr-2" style={{ marginRight: 8 }} /> Bảo mật
            </div>
            <div className={`tab ${activeTab === 'activity' ? 'active' : ''}`} onClick={() => setActiveTab('activity')}>
              <Activity className="w-4 h-4 inline mr-2" style={{ marginRight: 8 }} /> Hoạt động
            </div>
          </div>
        </div>
        
        <div style={{ padding: '0 2.5rem 2.5rem' }}>
          {activeTab === 'info' && (
            <form onSubmit={handleSubmit} className="fade-in">
              <div className="profile-grid" style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))', gap: '2rem' }}>
                <div className="solid-panel" style={{ padding: '1.5rem' }}>
                  <h3 style={{ fontSize: '1rem', color: 'var(--text-secondary)', marginBottom: '1.5rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                    <Mail className="w-4 h-4" /> Liên hệ
                  </h3>
                  <div className="form-group">
                    <label className="form-label">Email</label>
                    <input type="email" name="email" className="form-input" value={formData.email || ''} onChange={handleChange} disabled={!isEditing} />
                  </div>
                  <div className="form-group" style={{ marginBottom: 0 }}>
                    <label className="form-label">Số điện thoại</label>
                    <input type="text" name="phone" className="form-input" value={formData.phone || ''} onChange={handleChange} disabled={!isEditing} />
                  </div>
                </div>

                <div className="solid-panel" style={{ padding: '1.5rem' }}>
                  <h3 style={{ fontSize: '1rem', color: 'var(--text-secondary)', marginBottom: '1.5rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                    <Home className="w-4 h-4" /> Cư trú
                  </h3>
                  <div className="form-group" style={{ marginBottom: 0 }}>
                    <label className="form-label">Căn hộ / Phòng</label>
                    <input type="text" name="apartment" className="form-input" value={formData.apartment || ''} onChange={handleChange} disabled={!isEditing} />
                  </div>
                </div>
              </div>

              {isEditing && (
                <div className="mt-8 flex fade-in" style={{ justifyContent: 'flex-end', gap: '1rem', paddingTop: '1.5rem', borderTop: '1px solid var(--surface-border)' }}>
                  <button type="button" className="btn btn-secondary" onClick={() => { setIsEditing(false); setFormData(profile); }}>Hủy bỏ</button>
                  <button type="submit" className="btn btn-primary" disabled={isSaving}>
                    {isSaving ? <>Đang lưu...</> : <><Save className="w-4 h-4" /> Lưu thay đổi</>}
                  </button>
                </div>
              )}
            </form>
          )}

          {activeTab === 'security' && (
            <div className="fade-in profile-grid" style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '2rem' }}>
              <div className="solid-panel" style={{ padding: '1.5rem' }}>
                <h3 style={{ fontSize: '1rem', color: 'var(--text-secondary)', marginBottom: '1.5rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                  <Key className="w-4 h-4" /> Đổi mật khẩu
                </h3>
                <div className="form-group">
                  <label className="form-label">Mật khẩu hiện tại</label>
                  <input type="password" className="form-input" placeholder="••••••••" />
                </div>
                <div className="form-group">
                  <label className="form-label">Mật khẩu mới</label>
                  <input type="password" className="form-input" placeholder="Mật khẩu mạnh (ít nhất 8 ký tự)" />
                  <div style={{ marginTop: '0.5rem', display: 'flex', gap: '4px' }}>
                    <div style={{ height: '4px', flex: 1, background: 'var(--success-color)', borderRadius: '2px' }}></div>
                    <div style={{ height: '4px', flex: 1, background: 'var(--success-color)', borderRadius: '2px' }}></div>
                    <div style={{ height: '4px', flex: 1, background: 'var(--surface-border)', borderRadius: '2px' }}></div>
                  </div>
                  <p style={{ fontSize: '0.75rem', color: 'var(--success-color)', marginTop: '4px' }}>Khá mạnh</p>
                </div>
                <button className="btn btn-primary w-full">Cập nhật mật khẩu</button>
              </div>

              <div className="solid-panel" style={{ padding: '1.5rem' }}>
                <h3 style={{ fontSize: '1rem', color: 'var(--text-secondary)', marginBottom: '1.5rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                  <Smartphone className="w-4 h-4" /> Xác thực 2 bước (2FA)
                </h3>
                <div style={{ padding: '1rem', background: 'var(--warning-light)', borderRadius: 'var(--radius-md)', border: '1px solid rgba(245,158,11,0.2)', marginBottom: '1.5rem' }}>
                  <p style={{ fontSize: '0.875rem', color: 'var(--warning-color)' }}>Tài khoản của bạn hiện chưa được bảo vệ bằng 2FA. Vui lòng bật để tăng tính bảo mật.</p>
                </div>
                <button className="btn btn-secondary w-full" style={{ color: 'var(--text-primary)' }}>Thiết lập ứng dụng Authenticator</button>
              </div>
            </div>
          )}

          {activeTab === 'activity' && (
            <div className="fade-in solid-panel" style={{ padding: '1.5rem' }}>
              <h3 style={{ fontSize: '1rem', color: 'var(--text-secondary)', marginBottom: '1.5rem', display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                <History className="w-4 h-4" /> Lịch sử đăng nhập gần đây
              </h3>
              
              <div style={{ position: 'relative', paddingLeft: '1rem' }}>
                {/* Timeline Line */}
                <div style={{ position: 'absolute', left: '15px', top: '24px', bottom: '0', width: '2px', background: 'var(--surface-border)' }}></div>
                
                {/* Items */}
                {[
                  { title: 'Đăng nhập thành công', ip: '192.168.1.1', device: 'Chrome on Windows 11', time: 'Vài giây trước', type: 'success' },
                  { title: 'Cập nhật thông tin cá nhân', ip: '192.168.1.1', device: 'Chrome on Windows 11', time: '2 giờ trước', type: 'info' },
                  { title: 'Đăng nhập thất bại (Sai mật khẩu)', ip: '113.190.23.4', device: 'Safari on iPhone', time: 'Hôm qua, 15:30', type: 'danger' }
                ].map((item, i) => (
                  <div key={i} style={{ display: 'flex', gap: '1.5rem', marginBottom: '1.5rem', position: 'relative' }}>
                    <div style={{ width: '12px', height: '12px', borderRadius: '50%', background: `var(--${item.type}-color)`, border: '3px solid var(--surface-color)', position: 'relative', zIndex: 1, marginTop: '4px', marginLeft: '-1px' }}></div>
                    <div style={{ flex: 1 }}>
                      <div style={{ fontWeight: 500, color: 'var(--text-primary)' }}>{item.title}</div>
                      <div style={{ fontSize: '0.875rem', color: 'var(--text-secondary)', marginTop: '2px' }}>
                        IP: {item.ip} • {item.device}
                      </div>
                    </div>
                    <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>{item.time}</div>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
