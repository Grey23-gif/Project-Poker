import { api, login as authenticate, refresh, endSession, onSessionEnd } from '../api/client';
import { create } from 'zustand';
import { User } from '../types/auth';
import { queryClient } from '../api/client';

interface AuthState {
  currentUser: User | null;
  isAuthenticated: boolean;
  permissions: string[];
  restoring: boolean;
  login: (username: string, password: string) => Promise<void>;
  logout: (all?: boolean) => Promise<void>;
  updateProfile: (updated: Partial<User>) => Promise<void>;
  changePassword: (oldPass: string, newPass: string) => Promise<void>;
  hasPermission: (permissionCode: string) => boolean;
}

type AccountView = Omit<User, 'status' | 'avatar'> & { active: boolean; avatarUrl?: string };
async function loadIdentity() {
  const [identity, profile] = await Promise.all([
    api<{id: string; permissions: string[]}>('/auth/me'),
    api<AccountView>('/users/me/profile'),
  ]);
  if (identity.id !== profile.id) throw new Error('Phiên đăng nhập đã thay đổi');
  const currentUser: User = { ...profile, avatar: profile.avatarUrl, status: profile.active ? 'ACTIVE' : 'INACTIVE' };
  useAuthStore.setState({ currentUser, permissions: identity.permissions, isAuthenticated: true });
}

export const useAuthStore = create<AuthState>((_set, get) => {
  return {
    currentUser: null,
    isAuthenticated: false,
    permissions: [],
    restoring: true,

    login: async (username, password) => {
      await authenticate(username, password);
      await loadIdentity();
    },
    logout: (all = false) => endSession(all ? 'logout-all' : 'logout'),
    changePassword: (currentPassword, newPassword) =>
      endSession('change-password', { currentPassword, newPassword }),
    updateProfile: async ({ fullName, email, phone, avatar }) => {
      await api('/users/me/profile', { method: 'PATCH', body: JSON.stringify({
        fullName, email: email || undefined, phone, avatarUrl: avatar,
      }) });
      await loadIdentity();
    },
    hasPermission: (code) => get().permissions.includes(code),

  };
});


onSessionEnd(() => useAuthStore.setState({ currentUser: null, permissions: [], isAuthenticated: false }));
export async function restoreSession() {
  try {
    await refresh();
    await loadIdentity();
  } finally {
    useAuthStore.setState({ restoring: false });
  }
}

export async function syncPermissions() {
  const user = useAuthStore.getState().currentUser;
  if (!user) return;
  const identity = await api<{id:string;permissions:string[]}>('/auth/me');
  if (identity.id !== useAuthStore.getState().currentUser?.id) return;
  if (identity.permissions.join() !== useAuthStore.getState().permissions.join()) {
    useAuthStore.setState({permissions: identity.permissions});
    queryClient.removeQueries({queryKey:['core', identity.id]});
    queryClient.removeQueries({queryKey:['reports', identity.id]});
  }
}
