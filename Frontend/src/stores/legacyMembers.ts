import { create } from 'zustand';
import { INITIAL_USERS } from '../mocks/initialData';
import type { User } from '../types/auth';

// Local projection used by the pending shift, tournament and points integrations.
export const useLegacyMembers = create<{users:User[]}>(() => {
  try {
    const users = JSON.parse(localStorage.getItem('poker_cafe_users') || 'null');
    if (Array.isArray(users)) return { users };
  } catch { /* Old demo storage can be unavailable. */ }
  return { users: INITIAL_USERS };
});
