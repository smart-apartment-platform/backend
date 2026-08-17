import { Outlet, Link, useLocation } from 'react-router-dom';
import { Users, Shield, Bell, LogOut, Settings, Sun, Moon, Menu, X, ChevronDown, User as UserIcon } from 'lucide-react';
import { useState, useEffect, useRef } from 'react';
import { api, type UserProfile } from '../mocks/api';

export function Layout() {
  const location = useLocation();
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [isDark, setIsDark] = useState(true);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const [isDropdownOpen, setIsDropdownOpen] = useState(false);
  const dropdownRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    api.getProfile().then(setProfile);
    
    const savedTheme = localStorage.getItem('theme');
    if (savedTheme === 'light') {
      setIsDark(false);
      document.documentElement.setAttribute('data-theme', 'light');
    }

    // Close dropdown on outside click
    const handleClickOutside = (event: MouseEvent) => {
      if (dropdownRef.current && !dropdownRef.current.contains(event.target as Node)) {
        setIsDropdownOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  useEffect(() => {
    setIsMobileMenuOpen(false);
    setIsDropdownOpen(false);
  }, [location.pathname]);

  const toggleTheme = () => {
    setIsDark(!isDark);
    if (isDark) {
      document.documentElement.setAttribute('data-theme', 'light');
      localStorage.setItem('theme', 'light');
    } else {
      document.documentElement.removeAttribute('data-theme');
      localStorage.setItem('theme', 'dark');
    }
  };

  const navItems = [
    { path: '/accounts', icon: Users, label: 'Quản lý tài khoản' },
  ];

  return (
    <div className="app-container">
      {isMobileMenuOpen && (
        <div className="mobile-overlay" onClick={() => setIsMobileMenuOpen(false)}></div>
      )}

      {/* Sidebar */}
      <aside className={`sidebar ${isMobileMenuOpen ? 'open' : ''}`}>
        <div className="sidebar-logo">
          <Shield className="w-6 h-6 icon-glow" />
          <span>SmartRes</span>
          <button className="btn-icon mobile-only" onClick={() => setIsMobileMenuOpen(false)} style={{ marginLeft: 'auto' }}>
            <X className="w-5 h-5" />
          </button>
        </div>
        
        <nav className="sidebar-nav">
          <div style={{ fontSize: '0.75rem', fontWeight: 600, color: 'var(--text-muted)', textTransform: 'uppercase', marginBottom: '0.5rem', letterSpacing: '0.05em', paddingLeft: '0.5rem' }}>
            Menu Chính
          </div>
          {navItems.map((item) => (
            <Link
              key={item.path}
              to={item.path}
              className={`nav-item ${location.pathname === item.path ? 'active' : ''}`}
            >
              <item.icon className="w-5 h-5" />
              {item.label}
            </Link>
          ))}
        </nav>
      </aside>

      {/* Main Content */}
      <main className="main-content">
        <header className="top-header">
          <div className="flex items-center gap-2">
            <button className="btn-icon mobile-only" onClick={() => setIsMobileMenuOpen(true)}>
              <Menu className="w-6 h-6" />
            </button>
            <div className="mobile-only sidebar-logo" style={{ border: 'none', padding: 0 }}>
               <Shield className="w-5 h-5 icon-glow" />
            </div>
          </div>

          <div className="flex items-center gap-2 md-gap-4">
            {/* Theme Toggle */}
            <div className="theme-toggle" onClick={toggleTheme}>
              <div className="theme-toggle-slider" style={{ transform: isDark ? 'translateX(0)' : 'translateX(36px)' }}></div>
              <div className={`theme-icon ${isDark ? 'active' : ''}`}><Moon className="w-4 h-4" /></div>
              <div className={`theme-icon ${!isDark ? 'active' : ''}`}><Sun className="w-4 h-4" /></div>
            </div>
            
            <button className="btn-icon hide-on-mobile"><Bell className="w-5 h-5" /></button>
            <button className="btn-icon hide-on-mobile"><Settings className="w-5 h-5" /></button>
            
            {/* User Profile Dropdown */}
            <div className="user-profile-box" ref={dropdownRef} style={{ position: 'relative' }}>
              <div 
                className="flex items-center gap-3" 
                style={{ cursor: 'pointer', padding: '0.25rem 0.5rem', borderRadius: 'var(--radius-md)', transition: 'background 0.2s' }}
                onClick={() => setIsDropdownOpen(!isDropdownOpen)}
                onMouseEnter={(e) => e.currentTarget.style.background = 'var(--surface-border)'}
                onMouseLeave={(e) => e.currentTarget.style.background = 'transparent'}
              >
                <div className="hide-on-mobile" style={{ textAlign: 'right' }}>
                  {profile ? (
                    <>
                      <div style={{ fontWeight: 600, fontSize: '0.875rem', color: 'var(--text-primary)' }}>{profile.name}</div>
                      <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>{profile.role}</div>
                    </>
                  ) : (
                    <>
                      <div className="skeleton skeleton-text" style={{ width: '80px', marginBottom: '4px' }}></div>
                      <div className="skeleton skeleton-text" style={{ width: '50px', height: '10px' }}></div>
                    </>
                  )}
                </div>
                {profile ? (
                  <div className="flex items-center gap-2">
                    <img src={profile.avatar} alt="Avatar" className="avatar" />
                    <ChevronDown className="w-4 h-4 hide-on-mobile" style={{ color: 'var(--text-muted)', transition: 'transform 0.2s', transform: isDropdownOpen ? 'rotate(180deg)' : 'rotate(0)' }} />
                  </div>
                ) : (
                  <div className="skeleton skeleton-avatar"></div>
                )}
              </div>

              {/* Dropdown Menu */}
              {isDropdownOpen && (
                <div className="dropdown-menu fade-in">
                  <div style={{ padding: '0.75rem 1rem', borderBottom: '1px solid var(--surface-border)', display: 'flex', flexDirection: 'column' }} className="mobile-only">
                    <span style={{ fontWeight: 600, color: 'var(--text-primary)' }}>{profile?.name}</span>
                    <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>{profile?.role}</span>
                  </div>
                  <Link to="/profile" className="dropdown-item">
                    <UserIcon className="w-4 h-4" /> Hồ sơ của tôi
                  </Link>
                  <div style={{ height: '1px', background: 'var(--surface-border)', margin: '4px 0' }}></div>
                  <button className="dropdown-item text-danger w-full text-left" style={{ background: 'transparent', border: 'none', cursor: 'pointer' }}>
                    <LogOut className="w-4 h-4" /> Đăng xuất
                  </button>
                </div>
              )}
            </div>
          </div>
        </header>

        <div className="page-content">
          <Outlet />
        </div>
      </main>
    </div>
  );
}
