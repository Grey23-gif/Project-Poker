import { toast } from 'sonner';
import React, { useEffect, useRef } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Bell, Clock, LogOut, User, Shield, Menu, ChevronDown } from 'lucide-react';
import { useAuthStore } from '../../stores/authStore';
import { useRead,type Page } from '../../api/core';
import type { SessionRow } from '../../api/tournaments';
import { useCurrentShift } from '../../api/pos';
import type { PointRequest } from '../../api/points';
import { UserRole } from '../../types/auth';
import { ThemeToggle } from '../ui/ThemeToggle';

const roleNames: Record<UserRole, string> = { ADMIN: 'Quản trị viên', CASHIER: 'Thu ngân', PLAYER: 'Hội viên' };
const pageNames: Record<string, string> = { pos: 'Quầy bán hàng', tours: 'Giải đấu Poker', points: 'Điểm hội viên', leaderboard: 'Bảng xếp hạng', shifts: 'Ca làm việc', accounts: 'Tài khoản', permissions: 'Phân quyền', reports: 'Báo cáo doanh thu', profile: 'Hồ sơ cá nhân', player: 'Cổng hội viên' };

export const Header: React.FC<{ onToggleSidebar: () => void }> = ({ onToggleSidebar }) => {
  const { currentUser, logout } = useAuthStore();
  const live=useRead<Page<SessionRow>>('/tournaments',{status:'RUNNING',archived:'false',size:'1'},!!currentUser && useAuthStore.getState().hasPermission('TOUR_VIEW'),10000);
  const { data: activeShift } = useCurrentShift();
  const requests=useRead<Page<PointRequest>>('/point-requests',{status:'PENDING',size:'1'},
    !!currentUser && currentUser.role!=='PLAYER' && useAuthStore.getState().hasPermission('POINT_VIEW'),10000);
  const navigate = useNavigate();
  const location = useLocation();
  const headerRef = useRef<HTMLElement>(null);
  const runningTour = live.isSuccess ? live.data.items[0] : undefined;
  const pendingCount = requests.isSuccess ? requests.data.totalElements : 0;
  const closeMenus = () => headerRef.current?.querySelectorAll('details[open]').forEach((menu) => menu.removeAttribute('open'));

  useEffect(() => {
    const outside = (event: PointerEvent) => { if (!headerRef.current?.contains(event.target as Node)) closeMenus(); };
    const escape = (event: KeyboardEvent) => { if (event.key === 'Escape') { const menu = headerRef.current?.querySelector('details[open]'); menu?.removeAttribute('open'); menu?.querySelector('summary')?.focus(); } };
    document.addEventListener('pointerdown', outside);
    document.addEventListener('keydown', escape);
    return () => { document.removeEventListener('pointerdown', outside); document.removeEventListener('keydown', escape); };
  }, []);

  const signOut = async (all: boolean) => {
    closeMenus();
    try {
      await logout(all);
      navigate('/login', { replace: true });
    } catch (error) { toast.error(String(error)); }
  };

  return (
    <header ref={headerRef} className="app-header sticky top-0 z-30 h-[var(--app-header-height)] shrink-0 bg-navigation border-b border-surface-border px-[var(--page-padding)] flex items-center justify-between gap-2">
      <div className="flex items-center gap-3 min-w-0">
        <button onClick={onToggleSidebar} aria-label="Mở điều hướng" className="min-w-[var(--control-icon-size)] min-h-[var(--control-icon-size)] flex items-center justify-center rounded-lg text-secondary hover:bg-surface-hover lg:hidden"><Menu className="w-5 h-5" /></button>
        <div className="hidden sm:block min-w-0">
          <p className="text-sm font-semibold truncate">{pageNames[location.pathname.split('/')[1]] || 'Tổng quan câu lạc bộ'}</p>
          <p className="text-xs text-muted">Royal Poker Club</p>
        </div>
        {runningTour && <Link to={`/tours/clock/${runningTour.id}`} title={runningTour.name} className="hidden xl:flex items-center gap-2 border-l border-surface-border ml-3 pl-5 text-xs text-success"><span className="w-1.5 h-1.5 rounded-full bg-emerald-400" /><Clock className="w-3.5 h-3.5" /><span className="max-w-40 truncate">{runningTour.name}</span></Link>}
        {activeShift && <Link to="/shifts/active" className="hidden 2xl:flex items-center gap-2 text-xs text-muted"><span className="w-1.5 h-1.5 rounded-full bg-[#d8b56c]" />{activeShift.templateName}</Link>}
      </div>
      <div className="flex items-center gap-2 sm:gap-4">
        <ThemeToggle />

        {currentUser?.role !== 'PLAYER' && <Link to="/points" aria-label={`${pendingCount} yêu cầu duyệt điểm đang chờ`} className="relative min-w-[var(--control-icon-size)] min-h-[var(--control-icon-size)] flex items-center justify-center rounded-lg text-muted hover:bg-surface-hover"><Bell className="w-5 h-5" />{pendingCount > 0 && <span className="absolute top-0 right-0 min-w-4 h-4 px-1 text-[10px] leading-4 text-center rounded-full bg-[#d8b56c] text-slate-950">{pendingCount}</span>}</Link>}
        <details className="relative border-l border-surface-border pl-2 sm:pl-4">
          <summary className="list-none cursor-pointer flex items-center gap-3 min-h-[var(--control-icon-size)] [&::-webkit-details-marker]:hidden" aria-label="Tùy chọn tài khoản">
            <div className="w-9 h-9 rounded-full bg-emerald-500/10 text-success border border-emerald-500/30 flex items-center justify-center text-sm font-semibold">{currentUser?.fullName.split(' ').slice(-1)[0]?.slice(0, 1)}</div>
            <div className="hidden md:block text-left max-w-40"><p className="text-xs font-semibold truncate">{currentUser?.fullName}</p><p className="text-xs text-muted">{currentUser && roleNames[currentUser.role]}</p></div>
            <ChevronDown className="hidden sm:block w-4 h-4 text-muted" />
          </summary>
          <div className="absolute right-0 mt-3 w-56 surface-card p-2 shadow-2xl text-sm">
            <Link to="/profile" onClick={closeMenus} className="min-h-[var(--control-icon-size)] px-3 flex items-center gap-2 rounded-lg hover:bg-surface-hover"><User className="w-4 h-4" />Hồ sơ cá nhân</Link>
            {currentUser?.role === 'ADMIN' && <Link to="/permissions" onClick={closeMenus} className="min-h-[var(--control-icon-size)] px-3 flex items-center gap-2 rounded-lg hover:bg-surface-hover"><Shield className="w-4 h-4" />Phân quyền vai trò</Link>}
            <button onClick={() => signOut(false)} className="min-h-[var(--control-icon-size)] px-3 w-full flex items-center gap-2 rounded-lg text-danger hover:bg-rose-500/10"><LogOut className="w-4 h-4" />Đăng xuất</button>
            <button onClick={() => signOut(true)} className="min-h-[var(--control-icon-size)] px-3 w-full flex items-center gap-2 rounded-lg text-danger hover:bg-rose-500/10"><LogOut className="w-4 h-4" />Đăng xuất mọi thiết bị</button>
          </div>
        </details>
      </div>
    </header>
  );
};
