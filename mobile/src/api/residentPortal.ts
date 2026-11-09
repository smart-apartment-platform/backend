import { apiFetch } from './client';

export interface ResidentOverview { apartmentCode: string; visitorsToday: number; openRequests: number; unreadNotifications: number; householdMemberCount: number; vehicleCount: number }
export interface ResidentApartment { id: string; code: string; block: string; floor: number; areaSqm: number; bedrooms: number; bathrooms: number; status: string; monthlyFee: number; note: string | null; moveInDate: string | null }
export interface HouseholdMember { id: string; fullName: string; relation: string; dob: string; phone: string | null; job: string | null }
export type LicensePlateColor = 'WHITE' | 'YELLOW' | 'BLUE' | 'RED';
export interface ResidentVehicle { id: string; vehicleType: string; brand: string | null; color: string | null; licensePlate: string | null; licensePlateColor: LicensePlateColor | null; status: string }
export interface ResidentApartmentView { apartment: ResidentApartment; members: HouseholdMember[]; vehicles: ResidentVehicle[] }
export type RequestStatus = 'NEW' | 'PROCESSING' | 'DONE' | 'CANCELLED';
export interface RequestAttachment { url: string; kind: 'IMAGE' | 'VIDEO' }
export interface RequestHistoryEntry { status: RequestStatus; note: string | null; actorRole: string | null; createdAt: string }
export interface ResidentRequest { id: string; title: string; category: string; detail: string | null; createdAt: string; status: RequestStatus; attachments: RequestAttachment[]; history: RequestHistoryEntry[]; rating: number | null; ratingComment: string | null; ratedAt: string | null }
export interface RequestInput { title: string; category: string; detail: string; attachments: RequestAttachment[] }
export interface ResidentNotification { id: string; title: string; text: string; createdAt: string; type: string; read: boolean }
export interface ResidentFacility { id: string; name: string; description: string | null; location: string | null; openTime: string; closeTime: string; bookingRequired: boolean; imageUrl: string | null; active: boolean }
export interface FacilityInput { name: string; description: string; location: string; openTime: string; closeTime: string; bookingRequired: boolean; imageUrl: string | null }
export interface ResidentBooking { id: string; facilityId: string; facility: string; date: string; startTime: string; endTime: string; status: 'PENDING' | 'CONFIRMED' | 'CANCELLED' }
export interface BookingInput { date: string; startTime: string; endTime: string }

export const residentPortalApi = {
  overview: () => apiFetch<ResidentOverview>('/residence/resident/overview'),
  apartment: () => apiFetch<ResidentApartmentView>('/residence/resident/apartment'),
  createVehicle: (input: { vehicleType: string; brand: string; color: string; licensePlate: string | null; licensePlateColor: LicensePlateColor | null }) => apiFetch<ResidentVehicle>('/residence/resident/vehicles', { method: 'POST', body: input }),
  updateVehicle: (id: string, input: { vehicleType: string; brand: string; color: string; licensePlate: string | null; licensePlateColor: LicensePlateColor | null }) => apiFetch<ResidentVehicle>(`/residence/resident/vehicles/${id}`, { method: 'PATCH', body: input }),
  deleteVehicle: (id: string) => apiFetch<void>(`/residence/resident/vehicles/${id}`, { method: 'DELETE' }),
  requests: () => apiFetch<ResidentRequest[]>('/residence/resident/requests'),
  createRequest: (input: RequestInput) => apiFetch<ResidentRequest>('/residence/resident/requests', { method: 'POST', body: input }),
  cancelRequest: (id: string) => apiFetch<void>(`/residence/resident/requests/${id}`, { method: 'DELETE' }),
  rateRequest: (id: string, input: { rating: number; comment: string | null }) => apiFetch<ResidentRequest>(`/residence/resident/requests/${id}/rating`, { method: 'POST', body: input }),
  notifications: () => apiFetch<ResidentNotification[]>('/residence/resident/notifications'),
  markNotificationRead: (id: string) => apiFetch<void>(`/residence/resident/notifications/${id}/read`, { method: 'POST' }),
  markAllNotificationsRead: () => apiFetch<void>('/residence/resident/notifications/read-all', { method: 'POST' }),
  facilities: () => apiFetch<ResidentFacility[]>('/residence/resident/facilities'),
  adminFacilities: () => apiFetch<ResidentFacility[]>('/residence/resident/admin/facilities'),
  createFacility: (input: FacilityInput) => apiFetch<ResidentFacility>('/residence/resident/admin/facilities', { method: 'POST', body: input }),
  updateFacility: (id: string, input: FacilityInput) => apiFetch<ResidentFacility>(`/residence/resident/admin/facilities/${id}`, { method: 'PUT', body: input }),
  deactivateFacility: (id: string) => apiFetch<void>(`/residence/resident/admin/facilities/${id}`, { method: 'DELETE' }),
  activateFacility: (id: string) => apiFetch<void>(`/residence/resident/admin/facilities/${id}/activate`, { method: 'POST' }),
  bookings: () => apiFetch<ResidentBooking[]>('/residence/resident/bookings'),
  createBooking: (facilityId: string, input: BookingInput) => apiFetch<ResidentBooking>(`/residence/resident/facilities/${facilityId}/book`, { method: 'POST', body: input }),
  cancelBooking: (id: string) => apiFetch<void>(`/residence/resident/bookings/${id}`, { method: 'DELETE' }),
  assistant: (question: string) => apiFetch<{ answer: string }>('/residence/resident/assistant', { method: 'POST', body: { question } }),
};
