import { apiFetch } from './client';
import { tatCaTrang, type Trang } from './trang';

/** Nguyên văn `ApartmentResponse` của residence-service. */
interface ApartmentResponse {
  id: string;
  code: string;
  block: string;
  floor: number;
  areaSqm: number;
  bedrooms: number;
  bathrooms: number;
  status: 'OCCUPIED' | 'VACANT' | 'MAINTENANCE';
  monthlyFee: number;   // VND
  note: string | null;
  residentNames: string[];
}

/**
 * Dạng căn hộ màn hình đang dùng.
 *
 * Hai chỗ khác backend, gói gọn việc quy đổi trong file này:
 * - `number`/`code`, `area`/`areaSqm`
 * - `monthlyFee`: backend lưu **VND đầy đủ**, giao diện hiển thị theo **nghìn đồng**
 *   (nhãn "k"). Đơn vị ngầm là nguồn lỗi kinh điển nên backend lưu đủ, đổi ở đây.
 *
 * `residentName` là danh sách người **đang cư trú** do backend suy ra từ bảng cư dân,
 * không phải chuỗi chép tay — xóa một cư dân là thẻ căn hộ cập nhật theo.
 */
export interface Apartment {
  id: string;
  number: string;
  block: string;
  floor: number;
  area: number;
  bedrooms: number;
  bathrooms: number;
  status: 'OCCUPIED' | 'VACANT' | 'MAINTENANCE';
  residentName?: string;
  monthlyFee: number;   // nghìn đồng
  note?: string;
}

function toApartment(a: ApartmentResponse): Apartment {
  return {
    id: a.id,
    number: a.code,
    block: a.block,
    floor: a.floor,
    area: a.areaSqm,
    bedrooms: a.bedrooms,
    bathrooms: a.bathrooms,
    status: a.status,
    residentName: a.residentNames.length ? a.residentNames.join(', ') : undefined,
    monthlyFee: Math.round(a.monthlyFee / 1000),
    note: a.note ?? undefined,
  };
}

export type ApartmentInput = Omit<Apartment, 'id' | 'residentName'>;

function toPayload(input: Partial<ApartmentInput>) {
  return {
    ...(input.block !== undefined && { block: input.block }),
    ...(input.floor !== undefined && { floor: input.floor }),
    ...(input.area !== undefined && { areaSqm: input.area }),
    ...(input.bedrooms !== undefined && { bedrooms: input.bedrooms }),
    ...(input.bathrooms !== undefined && { bathrooms: input.bathrooms }),
    ...(input.status !== undefined && { status: input.status }),
    ...(input.monthlyFee !== undefined && { monthlyFee: input.monthlyFee * 1000 }),
    ...(input.note !== undefined && { note: input.note?.trim() || undefined }),
  };
}

export const apartmentsApi = {
  list: async (): Promise<Apartment[]> =>
    tatCaTrang<ApartmentResponse>((page, size) =>
      apiFetch<Trang<ApartmentResponse>>(`/residence/apartments?page=${page}&size=${size}`),
    ).then(ds => ds.map(toApartment)),

  create: async (input: ApartmentInput): Promise<Apartment> =>
    toApartment(
      await apiFetch<ApartmentResponse>('/residence/apartments', {
        method: 'POST',
        // `code` chỉ gửi lúc tạo — backend không cho đổi vì cư dân, hóa đơn và phương
        // tiện đều tham chiếu tới mã căn hộ.
        body: { ...toPayload(input), code: input.number },
      }),
    ),

  update: async (id: string, input: Partial<ApartmentInput>): Promise<Apartment> =>
    toApartment(
      await apiFetch<ApartmentResponse>(`/residence/apartments/${id}`, {
        method: 'PATCH',
        body: toPayload(input),
      }),
    ),

  remove: (id: string): Promise<void> =>
    apiFetch<void>(`/residence/apartments/${id}`, { method: 'DELETE' }),
};
