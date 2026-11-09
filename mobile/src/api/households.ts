import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

export type HouseholdStatus = 'APPROVED' | 'PENDING' | 'MOVED_OUT';

/** Dữ liệu đúng từ bảng `residence.household`, không gom lại từ danh bạ cư dân. */
export interface HouseholdMember {
  id: string;
  name: string;
  relation: string;
  dob: string;
  phone: string | null;
  job: string | null;
  residentId?: string | null;
}

export interface Household {
  id: string;
  apartment: string;
  headName: string;
  moveInDate: string;
  status: HouseholdStatus;
  members: HouseholdMember[];
}

export type HouseholdMemberInput = Omit<HouseholdMember, 'id'>;
export interface HouseholdInput {
  apartment: string;
  moveInDate: string;
  status: HouseholdStatus;
  members: HouseholdMemberInput[];
}

function toHousehold(response: Household): Household {
  return {
    ...response,
    members: response.members.map(member => ({ ...member, phone: member.phone ?? null, job: member.job ?? null })),
  };
}

export const householdsApi = {
  list: async (): Promise<Household[]> =>
    tatCaTrang<Household>((page, size) =>
      apiFetch<Trang<Household>>(`/residence/households?page=${page}&size=${size}`),
    ).then(items => items.map(toHousehold)),

  create: async (input: HouseholdInput): Promise<Household> =>
    toHousehold(await apiFetch<Household>('/residence/households', { method: 'POST', body: input })),

  update: async (id: string, input: Partial<HouseholdInput>): Promise<Household> =>
    toHousehold(await apiFetch<Household>(`/residence/households/${id}`, { method: 'PATCH', body: input })),

  remove: (id: string): Promise<void> =>
    apiFetch<void>(`/residence/households/${id}`, { method: 'DELETE' }),
};
