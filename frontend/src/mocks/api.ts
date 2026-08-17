export interface UserProfile {
  id: string;
  name: string;
  email: string;
  phone: string;
  apartment: string;
  avatar: string;
  role: string;
}

export interface Account {
  id: string;
  username: string;
  role: 'ADMIN' | 'MANAGER' | 'RESIDENT' | 'SECURITY';
  status: 'ACTIVE' | 'LOCKED';
  createdAt: string;
}

// Giả lập dữ liệu cá nhân
let currentUserProfile: UserProfile = {
  id: 'u-101',
  name: 'Nguyễn Văn A',
  email: 'nguyenvana@example.com',
  phone: '0901234567',
  apartment: 'A1-1205',
  avatar: 'https://i.pravatar.cc/150?u=a042581f4e29026704d',
  role: 'MANAGER'
};

// Giả lập danh sách tài khoản
let accounts: Account[] = [
  { id: 'acc-1', username: 'admin', role: 'ADMIN', status: 'ACTIVE', createdAt: '2023-01-15' },
  { id: 'acc-2', username: 'manager1', role: 'MANAGER', status: 'ACTIVE', createdAt: '2023-02-10' },
  { id: 'acc-3', username: 'resident_A1', role: 'RESIDENT', status: 'ACTIVE', createdAt: '2023-05-20' },
  { id: 'acc-4', username: 'security1', role: 'SECURITY', status: 'LOCKED', createdAt: '2023-06-01' },
  { id: 'acc-5', username: 'resident_B2', role: 'RESIDENT', status: 'ACTIVE', createdAt: '2023-07-11' },
];

// Hàm delay để mô phỏng mạng
const delay = (ms: number) => new Promise(resolve => setTimeout(resolve, ms));

export const api = {
  // --- Profile API ---
  getProfile: async (): Promise<UserProfile> => {
    await delay(600);
    return { ...currentUserProfile };
  },
  
  updateProfile: async (data: Partial<UserProfile>): Promise<UserProfile> => {
    await delay(800);
    currentUserProfile = { ...currentUserProfile, ...data };
    return { ...currentUserProfile };
  },

  // --- Account API ---
  getAccounts: async (): Promise<Account[]> => {
    await delay(600);
    return [...accounts];
  },

  createAccount: async (data: Omit<Account, 'id' | 'createdAt'>): Promise<Account> => {
    await delay(800);
    const newAccount: Account = {
      ...data,
      id: `acc-${Date.now()}`,
      createdAt: new Date().toISOString().split('T')[0]
    };
    accounts = [newAccount, ...accounts];
    return newAccount;
  },

  toggleAccountStatus: async (id: string): Promise<Account> => {
    await delay(500);
    const index = accounts.findIndex(a => a.id === id);
    if (index === -1) throw new Error('Account not found');
    accounts[index] = { ...accounts[index], status: accounts[index].status === 'ACTIVE' ? 'LOCKED' : 'ACTIVE' };
    return accounts[index];
  },

  updateAccount: async (id: string, data: Partial<Omit<Account, 'id' | 'createdAt'>>): Promise<Account> => {
    await delay(600);
    const index = accounts.findIndex(a => a.id === id);
    if (index === -1) throw new Error('Account not found');
    accounts[index] = { ...accounts[index], ...data };
    return { ...accounts[index] };
  },

  deleteAccount: async (id: string): Promise<void> => {
    await delay(500);
    accounts = accounts.filter(a => a.id !== id);
  },
};
