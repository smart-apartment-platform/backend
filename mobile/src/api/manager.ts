import { apiFetch } from './client';
import type { RequestAttachment, RequestHistoryEntry } from './residentPortal';

export interface ManagerOverview {
  residentCount: number;
  pendingVisitors: number;
  openRequests: number;
  activeFacilities: number;
  generalNotifications: number;
}

/** Tien tu billing-service la VND day du, khong phai gia tri hien thi theo nghin. */
export interface ManagerRevenueSummary {
  totalInvoices: number;
  paidInvoices: number;
  unpaidInvoices: number;
  processingInvoices: number;
  overdueInvoices: number;
  cancelledInvoices: number;
  billedAmount: number;
  collectedAmount: number;
  outstandingAmount: number;
}

export type ManagerRequestStatus = 'NEW' | 'PROCESSING' | 'DONE' | 'CANCELLED';
export type RequestPriority = 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT';
/** `AdminServiceRequest` của residence-service. */
export interface ManagerRequest {
  id: string;
  title: string;
  category: string;
  detail: string | null;
  apartmentCode: string;
  createdAt: string;
  updatedAt: string;
  status: ManagerRequestStatus;
  attachments: RequestAttachment[];
  history: RequestHistoryEntry[];
  rating: number | null;
  ratingComment: string | null;
  ratedAt: string | null;
  assigneeId: string | null;
  assigneeName: string | null;
  priority: RequestPriority;
  /** ISO-8601 UTC. */
  dueAt: string | null;
  /** dueAt < now và chưa DONE/CANCELLED — backend tính. */
  overdue: boolean;
}
export type AdminServiceRequest = ManagerRequest;

export const PRIORITY_LABEL: Record<RequestPriority, string> = { URGENT: 'Khẩn', HIGH: 'Cao', NORMAL: 'Bình thường', LOW: 'Thấp' };

/** assigneeId null = bỏ phân công. */
export interface RequestAssignmentInput {
  assigneeId: string | null;
  assigneeName: string | null;
  priority: RequestPriority;
  dueAt: string | null;
}

export type ManagerBookingStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED';
export interface ManagerBooking {
  id: string;
  facilityId: string;
  userId: string;
  facility: string;
  apartmentCode: string;
  date: string;
  startTime: string;
  endTime: string;
  status: ManagerBookingStatus;
  createdAt: string;
}

export type NotificationAudience = 'GENERAL' | 'PERSONAL';
export interface ManagerNotificationInput {
  audience: NotificationAudience;
  userId?: string;
  apartmentCode?: string;
  title: string;
  content: string;
  type: string;
}

export const managerApi = {
  overview: () => apiFetch<ManagerOverview>('/residence/resident/admin/overview'),
  revenue: () => apiFetch<ManagerRevenueSummary>('/billing/invoices/summary'),
  requests: () => apiFetch<ManagerRequest[]>('/residence/resident/admin/requests'),
  updateRequestStatus: (id: string, status: ManagerRequestStatus, note?: string) =>
    apiFetch<ManagerRequest>(`/residence/resident/admin/requests/${id}`, { method: 'PATCH', body: { status, note: note || undefined } }),
  assignRequest: (id: string, input: RequestAssignmentInput) =>
    apiFetch<ManagerRequest>(`/residence/resident/admin/requests/${id}/assignment`, { method: 'PATCH', body: input }),
  bookings: () => apiFetch<ManagerBooking[]>('/residence/resident/admin/bookings'),
  updateBookingStatus: (id: string, status: ManagerBookingStatus) =>
    apiFetch<ManagerBooking>(`/residence/resident/admin/bookings/${id}`, { method: 'PATCH', body: { status } }),
  createNotification: (input: ManagerNotificationInput) =>
    apiFetch('/residence/resident/admin/notifications', { method: 'POST', body: input }),
};

export type LoaiLich = 'BAO_TRI' | 'CAT_DIEN' | 'CAT_NUOC' | 'KHAC';
export type PhamViLich = 'TOAN_TOA' | 'TOA' | 'CAN_HO';
export interface LichBaoTri {
  id: string;
  loai: LoaiLich;
  tieuDe: string;
  noiDung: string | null;
  batDau: string;
  ketThuc: string;
  phamVi: PhamViLich;
  toa: string | null;
  apartmentCode: string | null;
  taoLuc: string;
  huyLuc: string | null;
}
export interface LichBaoTriInput {
  loai: LoaiLich;
  tieuDe: string;
  noiDung?: string;
  batDau: string;
  ketThuc: string;
  phamVi: PhamViLich;
  toa?: string;
  apartmentCode?: string;
}

export const lichBaoTriApi = {
  /** Quản lý: mọi lịch, kể cả đã hủy. */
  danhSach: () => apiFetch<LichBaoTri[]>('/residence/resident/admin/schedules'),
  tao: (input: LichBaoTriInput) => apiFetch<LichBaoTri>('/residence/resident/admin/schedules', { method: 'POST', body: input }),
  huy: (id: string) => apiFetch<LichBaoTri>(`/residence/resident/admin/schedules/${id}/cancel`, { method: 'POST' }),
  /** Cư dân: lịch chưa hủy, chưa kết thúc, thuộc phạm vi của mình. */
  cuaToi: () => apiFetch<LichBaoTri[]>('/residence/resident/schedules'),
};
