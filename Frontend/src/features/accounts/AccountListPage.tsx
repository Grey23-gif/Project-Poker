import { CoreManager } from '../core/CoreManager';
import { Page, useRead, useWrite, useDebounce } from '../../api/core';
import { api } from '../../api/client';
import { toast } from 'sonner';
import React, { useState } from 'react';
import { useAuthStore } from '../../stores/authStore';
import { Card, CardContent } from '../../components/ui/Card';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { StatusBadge } from '../../components/ui/Badge';
import { AccountFormModal } from './AccountFormModal';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { Modal } from '../../components/ui/Modal';
import { User } from '../../types/auth';
import { formatDate, formatNumber } from '../../utils/formatters';
import {
  Plus,
  Search,
  KeyRound,
  Edit2,
  Lock,
  Unlock,
  Check,
  Copy,
} from 'lucide-react';

export const AccountListPage: React.FC = () => {
  const { currentUser, hasPermission } = useAuthStore();
  const canManage = currentUser?.role === 'ADMIN' && hasPermission('ACCOUNT_MANAGE');
  const write = useWrite(['/users','/players']);
  const [management,setManagement] = useState<"players"|"tables"|null>(null);
  const [detailId,setDetailId] = useState<string | null>(null);
  const detail = useRead<User>('/users/' + detailId,{},!!detailId);
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState('username,asc');

  const [searchTerm, setSearchTerm] = useState('');
  const [roleFilter, setRoleFilter] = useState<string>('ALL');
  const [statusFilter, setStatusFilter] = useState<string>('ALL');

  const [isFormModalOpen, setIsFormModalOpen] = useState(false);
  const [userToEdit, setUserToEdit] = useState<User | null>(null);
  const [userToToggle, setUserToToggle] = useState<User | null>(null);
  const [resetPasswordResult, setResetPasswordResult] = useState<{ user: User; pass: string } | null>(null);
  const [copied, setCopied] = useState(false);

  type Row = User & {active: boolean; avatarUrl?: string};
  const toUser = (row: Row): User => ({ ...row, avatar: row.avatarUrl, status: row.active ? 'ACTIVE' : 'INACTIVE' });
  const list = useRead<Page<Row>>('/users', { page: String(page), size:'20', sort, q: useDebounce(searchTerm),
    role: roleFilter === 'ALL' ? '' : roleFilter, active: statusFilter === 'ALL' ? '' : String(statusFilter === 'ACTIVE') });
  const filteredUsers = list.isSuccess ? list.data.items.map(toUser) : [];
  const handleResetPassword = async (user: User) => {
    const pass = crypto.randomUUID();
    try {
      await write.mutateAsync({path: '/users/' + user.id + '/password-reset', method: 'POST', body:{newPassword: pass}});
      setResetPasswordResult({ user, pass });
    } catch (error) { toast.error(String(error)); }
  };

  const copyToClipboard = (text: string) => {
    navigator.clipboard.writeText(text);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="space-y-[var(--section-gap)] max-w-7xl mx-auto">
      {/* Title & Action */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-[var(--component-gap)]">
        <div>
          <h1 className="page-title text-2xl font-semibold text-content flex flex-wrap items-center gap-2">
            Quản Lý Tài Khoản Hệ Thống
          </h1>
          <p className="text-xs sm:text-sm text-muted">
            Quản lý danh sách Quản trị viên, Thu ngân và Hội viên câu lạc bộ Poker
          </p>
        </div>

        <Button
          disabled={!canManage} variant="gold"
          leftIcon={<Plus className="w-4 h-4" />}
          onClick={() => {
            setUserToEdit(null);
            setIsFormModalOpen(true);
          }}
        >
          Thêm Tài Khoản Mới
        </Button>
      </div>

      {/* Search and Filters */}
      <div className="flex flex-wrap items-center justify-between gap-3 bg-surface p-3.5 rounded-2xl border border-line">
        <div className="min-w-0 w-full sm:w-72 sm:flex-1">
          <Input
            aria-label="Tìm theo họ tên, username, SĐT, email..."
              placeholder="Tìm theo họ tên, username, SĐT, email..."
            value={searchTerm}
            onChange={(e) => { setPage(0); setSearchTerm(e.target.value); }}
            leftIcon={<Search className="w-4 h-4" />}
          />
        </div>

        <div className="flex flex-wrap items-center gap-3 self-end sm:self-auto text-xs">
          <div className="flex flex-wrap items-center gap-1.5 max-w-full">
            <span className="text-muted">Vai trò:</span>
            <select
              aria-label="Lọc theo vai trò"
              value={roleFilter}
              onChange={(e) => { setPage(0); setRoleFilter(e.target.value); }}
              className="bg-raised border border-line-strong text-content text-xs rounded-lg px-2.5 py-1.5 focus:outline-none"
            >
              <option value="ALL">Tất cả vai trò</option>
              <option value="ADMIN">Quản trị viên</option>
              <option value="CASHIER">Thu ngân</option>
              <option value="PLAYER">Hội viên người chơi</option>
            </select>
          </div>

          <div className="flex flex-wrap items-center gap-1.5 max-w-full">
            <span className="text-muted">Trạng thái:</span>
            <select
              aria-label="Lọc theo trạng thái"
              value={statusFilter}
              onChange={(e) => { setPage(0); setStatusFilter(e.target.value); }}
              className="bg-raised border border-line-strong text-content text-xs rounded-lg px-2.5 py-1.5 focus:outline-none"
            >
              <option value="ALL">Tất cả</option>
              <option value="ACTIVE">Đang hoạt động</option>
              <option value="INACTIVE">Đã khóa</option>
            </select>
          </div>
        </div>
      </div>

      <div className="flex gap-2"><Button onClick={()=>setManagement('players')}>Hồ sơ hội viên</Button>{(currentUser?.role==='ADMIN' || (currentUser?.role==='CASHIER' && hasPermission('TOUR_VIEW'))) && <Button onClick={()=>setManagement('tables')}>Bàn Poker</Button>}</div>
      {management && <CoreManager resources={[management]} onClose={()=>setManagement(null)}/>}
      <Modal isOpen={!!detailId} onClose={()=>setDetailId(null)} title="Chi tiết tài khoản">{detail.error ? String(detail.error) : detail.data ? <dl>{[detail.data.username,detail.data.fullName,detail.data.email,detail.data.phone,detail.data.role].map((value,i)=><dd key={i}>{value}</dd>)}</dl> : 'Đang tải…'}</Modal>
      {/* Account Table */}
      <Card>
        <CardContent className="p-0">
          <div tabIndex={0} role="region" aria-label="Bảng tài khoản có thể cuộn" className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-surface text-muted font-semibold border-b border-line">
                <tr>
                  <th className="py-3 px-4">Tài khoản & Họ tên</th>
                  <th className="py-3 px-4">Liên hệ</th>
                  <th className="py-3 px-4">Vai trò</th>
                  <th className="py-3 px-4">Thông tin hội viên</th>
                  <th className="py-3 px-4 text-center">Trạng thái</th>
                  <th className="py-3 px-4">Ngày tạo</th>
                  <th className="py-3 px-4 text-center">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-line/60">
                {filteredUsers.length === 0 ? (
                  <tr>
                    <td colSpan={7} className="py-12 text-center text-muted">
                      {list.isPending ? 'Đang tải…' : list.error ? String(list.error) : 'Không tìm thấy tài khoản nào phù hợp.'}
                    </td>
                  </tr>
                ) : (
                  filteredUsers.map((user) => (
                    <tr key={user.id} className="hover:bg-raised/30 transition-colors">
                      <td className="py-3 px-4">
                        <div className="flex items-center gap-2.5">
                          <img
                            src={user.avatar || 'https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=100'}
                            alt={user.fullName}
                            className="w-8 h-8 rounded-full object-cover border border-line-strong"
                          />
                          <div>
                            <button className="font-bold text-content" onClick={()=>setDetailId(user.id)}>{user.fullName}</button>
                            <div className="font-mono text-xs text-muted">@{user.username}</div>
                          </div>
                        </div>
                      </td>

                      <td className="py-3 px-4">
                        <div className="text-secondary">{user.phone}</div>
                        <div className="text-xs text-muted">{user.email}</div>
                      </td>

                      <td className="py-3 px-4">
                        <StatusBadge status={user.role} />
                      </td>

                      <td className="py-3 px-4">
                        {user.role === 'PLAYER' && user.playerStats ? (
                          <div className="space-y-0.5">
                            <div className="flex items-center gap-1.5">
                              <StatusBadge status={user.playerStats.rankTier} />
                              <span className="font-mono font-bold text-warning">
                                {formatNumber(user.playerStats.currentPoints)} điểm
                              </span>
                            </div>
                            <div className="text-xs text-muted">
                              Tour: {user.playerStats.toursWon} vô địch / {user.playerStats.totalToursPlayed} tham gia
                            </div>
                          </div>
                        ) : (
                          <span className="text-muted">{user.role === 'PLAYER' ? 'Hội viên' : 'Nhân viên nội bộ'}</span>
                        )}
                      </td>

                      <td className="py-3 px-4 text-center">
                        <StatusBadge status={user.status} />
                      </td>

                      <td className="py-3 px-4 text-muted">
                        {formatDate(user.createdAt)}
                      </td>

                      <td className="py-3 px-4 text-center">
                        <div className="flex items-center justify-center gap-1.5">
                          <button
                            disabled={!canManage} onClick={async () => {
                              try { setUserToEdit(toUser(await api<Row>('/users/' + user.id))); } catch (error) { toast.error(String(error)); return; }
                              setIsFormModalOpen(true);
                            }}
                            className="p-1.5 rounded-lg bg-raised hover:bg-raised text-secondary hover:text-content transition-colors"
                            title="Chỉnh sửa thông tin"
                          >
                            <Edit2 className="w-3.5 h-3.5" />
                          </button>

                          <button
                            disabled={!canManage || write.isPending} onClick={() => handleResetPassword(user)}
                            className="p-1.5 rounded-lg bg-amber-500/10 hover:bg-amber-500/20 text-warning border border-amber-500/30 transition-colors"
                            title="Cấp lại mật khẩu mới"
                          >
                            <KeyRound className="w-3.5 h-3.5" />
                          </button>

                          {canManage && user.id !== currentUser?.id && (
                            <button
                              onClick={() => setUserToToggle(user)}
                              className={`p-1.5 rounded-lg border transition-colors ${
                                user.status === 'ACTIVE'
                                  ? 'bg-rose-500/10 hover:bg-rose-500/20 text-danger border-rose-500/30'
                                  : 'bg-emerald-500/10 hover:bg-emerald-500/20 text-success border-emerald-500/30'
                              }`}
                              title={user.status === 'ACTIVE' ? 'Khóa tài khoản' : 'Mở khóa tài khoản'}
                            >
                              {user.status === 'ACTIVE' ? (
                                <Lock className="w-3.5 h-3.5" />
                              ) : (
                                <Unlock className="w-3.5 h-3.5" />
                              )}
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>

      {/* Account Create / Edit Modal */}
      <div className="flex gap-3 items-center"><select aria-label="Sắp xếp tài khoản" value={sort} onChange={e => { setSort(e.target.value); setPage(0); }}><option value="username,asc">Tên đăng nhập ↑</option><option value="username,desc">Tên đăng nhập ↓</option><option value="createdAt,desc">Mới nhất</option></select><Button disabled={!page} onClick={() => setPage(page - 1)}>Trước</Button>{page+1}<Button disabled={(page+1)*20 >= (list.data?.totalElements || 0)} onClick={() => setPage(page+1)}>Sau</Button></div>
      {isFormModalOpen && <AccountFormModal
        isOpen={isFormModalOpen}
        onClose={() => {
          setIsFormModalOpen(false);
          setUserToEdit(null);
        }}
        userToEdit={userToEdit}
      />}

      {/* Toggle Status Confirmation Dialog */}
      <ConfirmDialog
        isOpen={!!userToToggle}
        onClose={() => setUserToToggle(null)}
        onConfirm={async () => {
          if (!userToToggle || write.isPending) return;
          try { await write.mutateAsync({path: "/users/" + userToToggle.id + "/status", method:"PUT", body:{active:userToToggle.status !== "ACTIVE"}}); } catch (error) {toast.error(String(error));}
        }}
        title={userToToggle?.status === 'ACTIVE' ? 'Khóa Tài Khoản' : 'Kích Hoạt Tài Khoản'}
        message={
          userToToggle?.status === 'ACTIVE'
            ? `Bạn có chắc muốn khóa tài khoản của ${userToToggle?.fullName}? Người dùng này sẽ không thể đăng nhập vào hệ thống.`
            : `Kích hoạt lại quyền truy cập cho tài khoản ${userToToggle?.fullName}?`
        }
        confirmText={userToToggle?.status === 'ACTIVE' ? 'Khóa Ngay' : 'Kích Hoạt'}
        variant={userToToggle?.status === 'ACTIVE' ? 'danger' : 'info'}
      />

      {/* Reset Password Modal Result */}
      <Modal
        isOpen={!!resetPasswordResult}
        onClose={() => setResetPasswordResult(null)}
        maxWidth="sm"
        title="Cấp Lại Mật Khẩu Thành Công"
      >
        <div className="space-y-4 text-center py-2">
          <div className="w-12 h-12 rounded-full bg-amber-500/20 text-warning flex items-center justify-center mx-auto">
            <KeyRound className="w-6 h-6" />
          </div>
          <div>
            <h4 className="font-bold text-content">
              {resetPasswordResult?.user.fullName}
            </h4>
            <p className="text-xs text-muted mt-1">
              Mật khẩu tạm thời mới đã được tạo cho tài khoản{' '}
              <strong>@{resetPasswordResult?.user.username}</strong>
            </p>
          </div>

          <div className="p-3 bg-field border border-line-strong rounded-xl flex items-center justify-between font-mono text-base font-bold text-success">
            <span>{resetPasswordResult?.pass}</span>
            <button
              onClick={() => copyToClipboard(resetPasswordResult?.pass || '')}
              className="text-muted hover:text-content p-1"
              title="Sao chép mật khẩu"
            >
              {copied ? <Check className="w-4 h-4 text-success" /> : <Copy className="w-4 h-4" />}
            </button>
          </div>

          <p className="text-xs text-muted">
            Vui lòng gửi mật khẩu này cho người dùng và yêu cầu đổi mật khẩu sau khi đăng nhập.
          </p>

          <Button variant="primary" className="w-full" onClick={() => setResetPasswordResult(null)}>
            Đã Lưu & Hoàn Tất
          </Button>
        </div>
      </Modal>
    </div>
  );
};

