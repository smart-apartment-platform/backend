import { apiFetch } from './client';

export interface SecurityDashboard {
  totalEvents: number;
  allowedEvents: number;
  deniedEvents: number;
  openIncidents: number;
  activePeople: number;
}

/** Số liệu "hôm nay" cho bảng điều khiển của ban quản lý — chỉ đếm lượt được cho phép. */
export interface TodayOverview {
  entriesToday: number;
  exitsToday: number;
  visitorsInside: number;
}

export interface AccessEvent {
  id: string;
  subjectType: string;
  subjectName: string;
  identifier: string;
  apartmentCode: string | null;
  accessMethod: string;
  direction: 'IN' | 'OUT';
  decision: 'ALLOWED' | 'DENIED';
  note: string | null;
  occurredAt: string;
}

export interface SecurityResident {
  id: string;
  fullName: string;
  idCard: string;
  block: string;
  apartmentCode: string;
  phone: string | null;
  status: string;
  verificationStatus: string;
}

export interface SecurityVehicle {
  id: string;
  licensePlate: string;
  vehicleType: string;
  brand: string | null;
  color: string | null;
  ownerName: string;
  apartmentCode: string;
  status: string;
  createdAt: string;
  licensePlateColor: 'WHITE' | 'YELLOW' | 'BLUE' | 'RED' | null;
}

export interface VerifyAccessInput {
  subjectType: string;
  subjectName: string;
  identifier: string;
  apartmentCode: string;
  accessMethod: string;
  direction: 'IN' | 'OUT';
  decision: 'ALLOWED' | 'DENIED';
  note: string;
}

export interface SecurityIncident {
  id: string;
  title: string;
  incidentType: string;
  severity: string;
  location: string;
  description: string;
  status: 'OPEN' | 'INVESTIGATING' | 'RESOLVED' | 'DISMISSED';
  createdAt: string;
  updatedAt: string;
}

export interface CreateIncidentInput {
  title: string;
  incidentType: string;
  severity: string;
  location: string;
  description: string;
}

/** POST /access/security/gate/scan — tu choi KHONG phai loi HTTP, luon 200 kem ly do. */
export interface GateScanResult { allowed: boolean; reason: string | null; fullName: string | null; apartmentCode: string | null }
export interface InsideVisitor { code: string; fullName: string; apartmentCode: string | null; enteredAt: string; validTo: string | null; overdue: boolean; quaDem: boolean }

export const accessApi = {
  dashboard: () => apiFetch<SecurityDashboard>('/access/security/dashboard'),
  // Gateway mở riêng đường này cho ADMIN/MANAGER; phần còn lại của /access chỉ dành cho bảo vệ.
  today: () => apiFetch<TodayOverview>('/access/security/today'),
  events: (query = '') => apiFetch<AccessEvent[]>(`/access/security/access-events${query ? `?query=${encodeURIComponent(query)}` : ''}`),
  residents: (query: string) => apiFetch<SecurityResident[]>(`/access/security/residents?query=${encodeURIComponent(query)}`),
  vehicles: (query: string) => apiFetch<SecurityVehicle[]>(`/access/security/vehicles?query=${encodeURIComponent(query)}`),
  verify: (input: VerifyAccessInput) => apiFetch<AccessEvent>('/access/security/access-events/verify', { method: 'POST', body: input }),
  incidents: () => apiFetch<SecurityIncident[]>('/access/security/incidents'),
  createIncident: (input: CreateIncidentInput) => apiFetch<SecurityIncident>('/access/security/incidents', { method: 'POST', body: input }),
  updateIncident: (id: string, status: SecurityIncident['status']) => apiFetch<SecurityIncident>(`/access/security/incidents/${id}`, { method: 'PATCH', body: { status } }),
  gateScan: (code: string, direction: 'IN' | 'OUT') => apiFetch<GateScanResult>('/access/security/gate/scan', { method: 'POST', body: { code, direction, gate: 'CONG_CHINH' } }),
  gateInside: () => apiFetch<InsideVisitor[]>('/access/security/gate/inside'),
};
