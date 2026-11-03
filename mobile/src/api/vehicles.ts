import { apiFetch } from './client';

export type VehicleType = 'CAR' | 'MOTORBIKE' | 'BICYCLE';
export type VehicleStatus = 'PENDING' | 'APPROVED' | 'REJECTED';
export type LicensePlateColor = 'WHITE' | 'YELLOW' | 'BLUE' | 'RED';

/** Mô hình màn hình quản lý phương tiện, được ánh xạ từ AdminVehicle của residence-service. */
export interface Vehicle {
  id: string;
  userId: string;
  licensePlate: string | null;
  licensePlateColor: LicensePlateColor | null;
  type: VehicleType;
  brand: string;
  color: string;
  ownerName: string;
  apartment: string;
  status: VehicleStatus;
  registerDate: string;
}

export interface VehicleInput {
  userId: string;
  vehicleType: VehicleType;
  brand: string;
  color: string;
  licensePlate: string | null;
  status: VehicleStatus;
  licensePlateColor: LicensePlateColor | null;
}

interface AdminVehicleResponse {
  id: string;
  userId: string;
  ownerName: string;
  apartmentCode: string;
  vehicleType: VehicleType;
  brand: string | null;
  color: string | null;
  licensePlate: string | null;
  status: VehicleStatus;
  createdAt: string;
  licensePlateColor: LicensePlateColor | null;
}

function toVehicle(value: AdminVehicleResponse): Vehicle {
  return {
    id: value.id,
    userId: value.userId,
    licensePlate: value.licensePlate,
    licensePlateColor: value.licensePlateColor ?? (value.licensePlate ? 'WHITE' : null),
    type: value.vehicleType,
    brand: value.brand ?? '',
    color: value.color ?? '',
    ownerName: value.ownerName,
    apartment: value.apartmentCode,
    status: value.status,
    registerDate: value.createdAt.slice(0, 10),
  };
}

export const vehiclesApi = {
  list: async (): Promise<Vehicle[]> =>
    (await apiFetch<AdminVehicleResponse[]>('/residence/resident/admin/vehicles')).map(toVehicle),

  create: async (input: VehicleInput): Promise<Vehicle> =>
    toVehicle(await apiFetch<AdminVehicleResponse>('/residence/resident/admin/vehicles', {
      method: 'POST',
      body: input,
    })),

  update: async (id: string, input: VehicleInput): Promise<Vehicle> =>
    toVehicle(await apiFetch<AdminVehicleResponse>(`/residence/resident/admin/vehicles/${id}`, {
      method: 'PATCH',
      body: input,
    })),

  updateStatus: async (id: string, status: VehicleStatus, reason?: string): Promise<Vehicle> =>
    toVehicle(await apiFetch<AdminVehicleResponse>(`/residence/resident/admin/vehicles/${id}/status`, {
      method: 'PATCH',
      body: { status, reason },
    })),

  remove: (id: string): Promise<void> =>
    apiFetch<void>(`/residence/resident/admin/vehicles/${id}`, { method: 'DELETE' }),
};
