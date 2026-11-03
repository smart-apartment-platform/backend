import { apiFetch } from './client';

export type LeaseStatus = 'ACTIVE' | 'ENDED' | 'TERMINATED';

/** Nguyên văn `Lease` của residence-service. Tiền là VND đầy đủ; ngày dạng YYYY-MM-DD. */
export interface Lease {
  id: string;
  apartmentCode: string;
  tenantResidentId: string | null;
  tenantName: string;
  tenantPhone: string | null;
  startDate: string;
  endDate: string;
  monthlyRent: number;
  deposit: number;
  status: LeaseStatus;
  terminatedAt: string | null;
  note: string | null;
  daysLeft: number;
  expiringSoon: boolean;
}

export interface LeaseInput {
  apartmentCode: string;
  tenantResidentId?: string | null;
  tenantName: string;
  tenantPhone?: string | null;
  startDate: string;
  endDate: string;
  monthlyRent: number;
  deposit?: number;
  note?: string | null;
}

export interface LeaseFilter {
  status?: LeaseStatus;
  apartmentCode?: string;
  expiringWithinDays?: number;
  q?: string;
}

export const leasesApi = {
  list: (f: LeaseFilter = {}): Promise<Lease[]> => {
    const p = new URLSearchParams();
    if (f.status) p.set('status', f.status);
    if (f.apartmentCode) p.set('apartmentCode', f.apartmentCode);
    if (f.expiringWithinDays !== undefined) p.set('expiringWithinDays', String(f.expiringWithinDays));
    if (f.q?.trim()) p.set('q', f.q.trim());
    const qs = p.toString();
    return apiFetch<Lease[]>(`/residence/leases${qs ? `?${qs}` : ''}`);
  },
  get: (id: string): Promise<Lease> => apiFetch<Lease>(`/residence/leases/${id}`),
  create: (input: LeaseInput): Promise<Lease> =>
    apiFetch<Lease>('/residence/leases', { method: 'POST', body: input }),
  update: (id: string, input: LeaseInput): Promise<Lease> =>
    apiFetch<Lease>(`/residence/leases/${id}`, { method: 'PUT', body: input }),
  terminate: (id: string, terminatedAt: string, note: string): Promise<Lease> =>
    apiFetch<Lease>(`/residence/leases/${id}/terminate`, { method: 'POST', body: { terminatedAt, note } }),
};
