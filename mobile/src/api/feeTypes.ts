import { apiFetch } from './client';
import type { FeeType } from './invoices';

export type { FeeType };

/** Thân PUT: cả bốn trường bắt buộc (unitPrice ≥ 0, name ≤ 100, unit ≤ 20). */
export interface FeeTypeInput { name: string; unit: string; unitPrice: number; active: boolean }

export const feeTypesApi = {
  list: () => apiFetch<FeeType[]>('/billing/fee-types'),
  update: (code: string, input: FeeTypeInput) =>
    apiFetch<FeeType>(`/billing/fee-types/${encodeURIComponent(code)}`, { method: 'PUT', body: input }),
};
