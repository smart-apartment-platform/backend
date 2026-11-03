import { apiFetch } from './client';
import type { Trang } from './trang';

/** Đơn hàng ship bảo vệ nhận hộ (residence `/parcels`, spec 2026-10-04 đơn hàng ship). */
export type ParcelStatus = 'WAITING' | 'REQUESTED' | 'PICKED_UP' | 'CANCELLED';

export interface Parcel {
  id: string;
  residentId: string;
  recipientUserId: string;
  residentName: string;
  apartmentCode: string;
  quantity: number;
  note: string | null;
  status: ParcelStatus;
  receivedAt: string;
  requestedAt: string | null;
  closedAt: string | null;
}

/** Cư dân ACTIVE có tài khoản — chỉ những người này mới nhận được đơn. */
export interface ParcelRecipient {
  residentId: string;
  fullName: string;
  phone: string | null;
  apartmentCode: string;
  block: string | null;
}

export interface ParcelQuery {
  status?: ParcelStatus[];
  query?: string;
}

function qs(q: ParcelQuery, page: number, size: number) {
  const p = new URLSearchParams({ page: String(page), size: String(size) });
  if (q.status?.length) p.set('status', q.status.join(','));
  if (q.query?.trim()) p.set('query', q.query.trim());
  return p.toString();
}

export const parcelsApi = {
  recipients: (query: string) =>
    apiFetch<ParcelRecipient[]>(`/residence/parcels/recipients?query=${encodeURIComponent(query)}`),
  create: (input: { residentId: string; quantity: number; note: string | null }) =>
    apiFetch<Parcel>('/residence/parcels', { method: 'POST', body: input }),
  list: (q: ParcelQuery = {}, page = 0, size = 50) => apiFetch<Trang<Parcel>>(`/residence/parcels?${qs(q, page, size)}`),
  requestPickup: (id: string) => apiFetch<Parcel>(`/residence/parcels/${id}/request-pickup`, { method: 'POST' }),
  handOver: (id: string) => apiFetch<Parcel>(`/residence/parcels/${id}/hand-over`, { method: 'POST' }),
  cancel: (id: string) => apiFetch<Parcel>(`/residence/parcels/${id}/cancel`, { method: 'POST' }),
};
