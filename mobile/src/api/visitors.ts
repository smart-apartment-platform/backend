import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

/** Hệ khách mới (residence `/visitors`, spec 2026-10-02 khách thăm hợp nhất). */
export type VisitorStatus = 'CHO_DUYET' | 'HIEU_LUC' | 'TU_CHOI' | 'DA_HUY';

export interface Visitor {
  id: string;
  code: string;
  fullName: string;
  phone: string | null;
  plateNumber: string | null;
  apartmentCode: string;
  createdBy: 'CU_DAN' | 'BAO_VE';
  validFrom: string;
  validTo: string;
  status: VisitorStatus;
  note: string | null;
  approvalMethod: 'QUAN_LY' | 'CU_DAN' | 'BAO_VE_GOI_DIEN' | null;
  approvedAt: string | null;
  rejectReason: string | null;
  expired: boolean;
  quaDem: boolean;
  soDem: number;
  cccdKhach: string | null;
}

export interface VisitorQuery {
  apartmentCode?: string;
  status?: VisitorStatus;
  createdBy?: 'CU_DAN' | 'BAO_VE';
  from?: string;
  to?: string;
}

export interface CreateVisitorInput {
  fullName: string;
  phone: string | null;
  plateNumber: string | null;
  apartmentCode: string | null;
  validFrom: string;
  validTo: string;
  note: string | null;
  quaDem?: boolean;
  cccdKhach?: string | null;
}

export interface DecideInput {
  decision: 'DUYET' | 'TU_CHOI';
  reason?: string;
  note?: string;
}

function qs(q: VisitorQuery, page: number, size: number) {
  const p = new URLSearchParams({ page: String(page), size: String(size) });
  for (const [k, v] of Object.entries(q)) if (v) p.set(k, v);
  return p.toString();
}

export const visitorsApi = {
  list: (q: VisitorQuery, page = 0, size = 50) => apiFetch<Trang<Visitor>>(`/residence/visitors?${qs(q, page, size)}`),
  listAll: (q: VisitorQuery) => tatCaTrang((page, size) => visitorsApi.list(q, page, size)),
  /** RESIDENT: lượt mình mời cộng lượt vãng lai của căn mình. */
  mine: () => tatCaTrang((page, size) => apiFetch<Trang<Visitor>>(`/residence/visitors/toi?page=${page}&size=${size}`)),
  create: (input: CreateVisitorInput) => apiFetch<Visitor>('/residence/visitors', { method: 'POST', body: input }),
  decide: (id: string, input: DecideInput) => apiFetch<Visitor>(`/residence/visitors/${id}/decision`, { method: 'PATCH', body: input }),
  cancel: (id: string) => apiFetch<void>(`/residence/visitors/${id}/huy`, { method: 'PATCH' }),
};
