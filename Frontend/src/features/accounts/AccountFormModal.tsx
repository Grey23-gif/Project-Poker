import React, { useState } from 'react';
import { Modal } from '../../components/ui/Modal';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Select } from '../../components/ui/Select';
import { User, UserRole } from '../../types/auth';
import { useWrite } from '../../api/core';
import { syncPermissions } from '../../stores/authStore';

interface AccountFormModalProps {
  isOpen: boolean;
  onClose: () => void;
  userToEdit?: User | null;
}

export const AccountFormModal: React.FC<AccountFormModalProps> = ({
  isOpen,
  onClose,
  userToEdit,
}) => {
  const save = useWrite(['/users','/players']);

  const [fullName, setFullName] = useState(userToEdit?.fullName || '');
  const [username, setUsername] = useState(userToEdit?.username || '');
  const [email, setEmail] = useState(userToEdit?.email || '');
  const [phone, setPhone] = useState(userToEdit?.phone || '');
  const [role, setRole] = useState<UserRole>(userToEdit?.role || 'PLAYER');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    setError('');
    const fields = { fullName: fullName.trim(), email: email.trim(), phone: phone.trim() };
    let savedProfile = false;
    try {
      if (userToEdit) {
        const path = '/users/' + userToEdit.id;
        if (Object.entries(fields).some(([key,value])=>userToEdit[key as keyof typeof fields] !== value)) {
          await save.mutateAsync({ path, method: 'PATCH', body: fields });
          savedProfile = true;
        }
        if (role !== userToEdit.role) {
          await save.mutateAsync({ path: path + '/role', method: 'PUT', body: { role } });
          await syncPermissions();
        }
      } else {
        await save.mutateAsync({path: '/users', method: 'POST', body: {...fields, username, role, password}});
      }
      onClose();
    } catch (cause) { setError((savedProfile ? 'Đã lưu thông tin liên hệ. ' : '') + String(cause)); }
  };
  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      maxWidth="md"
      title={userToEdit ? 'Chỉnh Sửa Thông Tin Tài Khoản' : 'Tạo Mới Tài Khoản Hệ Thống'}
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-[var(--component-gap)]">
          <Input
            label="Họ và tên *"
            value={fullName}
            onChange={(e) => setFullName(e.target.value)}
            placeholder="Nguyễn Văn A..."
          />
          <Input
            label="Tên đăng nhập (Username) *"
            value={username}
            disabled={!!userToEdit}
            onChange={(e) => setUsername(e.target.value)}
            placeholder="nguyenvana..."
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-[var(--component-gap)]">
          <Input
            label="Số điện thoại"
            value={phone}
            onChange={(e) => setPhone(e.target.value)}
            placeholder="0912345678"
          />
          <Input
            label="Email"
            type="email"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="member@pokerclub.vn"
          />
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-[var(--component-gap)]">
          <Select
            label="Vai trò (Role) *"
            value={role}
            onChange={(e) => setRole(e.target.value as UserRole)}
          >
            <option value="PLAYER">Người chơi (Player / Hội viên)</option>
            <option value="CASHIER">Thu ngân (Cashier)</option>
            <option value="ADMIN">Quản trị viên (Admin)</option>
          </Select>

          {!userToEdit && <Input label="Mật khẩu ban đầu" type="password" autoComplete="new-password" required minLength={12} value={password} onChange={e => setPassword(e.target.value)} />}
        </div>
        {error && <p className="text-xs text-danger font-medium">{error}</p>}

        <div className="flex items-center justify-end gap-2 pt-3 border-t border-line">
          <Button variant="secondary" type="button" onClick={onClose}>
            Hủy Bỏ
          </Button>
          <Button variant="primary" type="submit" disabled={save.isPending}>
            {userToEdit ? 'Lưu Thay Đổi' : 'Tạo Tài Khoản'}
          </Button>
        </div>
      </form>
    </Modal>
  );
};

