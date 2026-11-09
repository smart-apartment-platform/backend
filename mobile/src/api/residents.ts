import { apiFetch } from './client';
import type { TepChon } from './files';
import { tatCaTrang, type Trang } from './trang';

export type VerificationStatus =
  | 'NOT_VERIFIED'
  | 'PENDING_VERIFICATION'
  | 'VERIFIED'
  | 'VERIFICATION_FAILED';

/** Nguyên văn `ResidentResponse` của residence-service. */
interface ResidentResponse {
  id: string;
  fullName: string;
  block: string;
  apartmentCode: string;
  phone: string | null;
  email: string | null;
  idCard: string;
  gender: 'MALE' | 'FEMALE';
  status: 'ACTIVE' | 'MOVED_OUT';
  joinDate: string;
  avatarUrl: string | null;
  userId: string | null;
  verificationStatus: VerificationStatus;
  dateOfBirth: string | null;   // YYYY-MM-DD
  nationality: string | null;
  hometown: string | null;
  address: string | null;
  issueDate: string | null;     // YYYY-MM-DD
  expiryDate: string | null;    // YYYY-MM-DD
  verifiedAt: string | null;    // ISO-8601
}

/** Hồ sơ cư dân trả về từ residence-service (GET /residents/me). (Same as ResidentResponse but exported) */
export type ResidentProfile = ResidentResponse;

/**
 * Dạng cư dân màn hình danh bạ đang dùng.
 *
 * Tên trường khác backend ở ba chỗ (`name`/`fullName`, `apartment`/`apartmentCode`,
 * `avatar`/`avatarUrl`) — giữ tên cũ để không phải sửa toàn bộ giao diện, việc đổi tên
 * gói gọn trong file này.
 */
export interface Resident {
  id: string;
  name: string;
  block: string;
  apartment: string;
  phone: string;
  email: string;
  idCard: string;
  gender: 'MALE' | 'FEMALE';
  status: 'ACTIVE' | 'MOVED_OUT';
  joinDate: string;
  avatar: string;
  userId: string | null;
  verificationStatus: VerificationStatus;
  dateOfBirth: string | null;
  nationality: string | null;
  hometown: string | null;
  address: string | null;
  issueDate: string | null;
  expiryDate: string | null;
  verifiedAt: string | null;
}

function toResident(r: ResidentResponse): Resident {
  return {
    id: r.id,
    name: r.fullName,
    block: r.block,
    apartment: r.apartmentCode,
    phone: r.phone ?? '',
    email: r.email ?? '',
    idCard: r.idCard,
    gender: r.gender,
    status: r.status,
    joinDate: r.joinDate,
    avatar: r.avatarUrl ?? '',
    userId: r.userId,
    verificationStatus: r.verificationStatus,
    dateOfBirth: r.dateOfBirth,
    nationality: r.nationality,
    hometown: r.hometown,
    address: r.address,
    issueDate: r.issueDate,
    expiryDate: r.expiryDate,
    verifiedAt: r.verifiedAt,
  };
}

export type ResidentInput = Omit<Resident, 'id' | 'userId' | 'verificationStatus' | 'dateOfBirth' | 'nationality' | 'hometown' | 'address' | 'issueDate' | 'expiryDate' | 'verifiedAt'>;

/** Kết quả kiểm tra hồ sơ trước khi ban quản lý ghi nhận tạm trú. */
export interface TemporaryResidenceReadiness {
  residentId: string;
  userId: string | null;
  residentName: string;
  block: string;
  apartment: string;
  verificationStatus: VerificationStatus;
  profileComplete: boolean;
  registered: boolean;
  missingFields: string[];
  householdId: string | null;
}

export interface TemporaryResidenceRegistration {
  residentId: string;
  householdId: string;
  apartment: string;
  status: 'APPROVED' | 'PENDING' | 'MOVED_OUT';
  moveInDate: string;
  message: string;
}

/** Chuỗi rỗng bỏ hẳn khỏi payload: backend đánh @Email/@Pattern, gửi "" sẽ trượt validate. */
function toPayload(input: Partial<ResidentInput>) {
  const rong = (v?: string) => (v && v.trim() ? v.trim() : undefined);
  return {
    ...(input.name !== undefined && { fullName: input.name }),
    ...(input.block !== undefined && { block: input.block }),
    ...(input.apartment !== undefined && { apartmentCode: input.apartment }),
    ...(input.phone !== undefined && { phone: rong(input.phone) }),
    ...(input.email !== undefined && { email: rong(input.email) }),
    ...(input.gender !== undefined && { gender: input.gender }),
    ...(input.status !== undefined && { status: input.status }),
    ...(input.joinDate !== undefined && { joinDate: input.joinDate }),
    ...(input.avatar !== undefined && { avatarUrl: rong(input.avatar) }),
  };
}

/** Kết quả OCR trả về để cư dân kiểm tra trước khi xác nhận. */
export interface CccdOcrResult {
  citizenId: string | null;
  fullName: string | null;
  dateOfBirth: string | null;   // YYYY-MM-DD
  gender: string | null;
  nationality: string | null;
  hometown: string | null;
  address: string | null;
  issueDate: string | null;     // YYYY-MM-DD
  expiryDate: string | null;    // YYYY-MM-DD
}

/** Dữ liệu gửi lên khi cư dân xác nhận thông tin CCCD. */
export interface ConfirmCccdRequest {
  citizenId: string;
  fullName: string;
  dateOfBirth: string | null;
  gender: string | null;
  nationality: string | null;
  hometown: string | null;
  address: string | null;
  issueDate: string | null;
  expiryDate: string | null;
}

export const residentsApi = {
  list: async (): Promise<Resident[]> =>
    tatCaTrang<ResidentResponse>((page, size) =>
      apiFetch<Trang<ResidentResponse>>(`/residence/residents?page=${page}&size=${size}`)
    ).then(ds => ds.map(toResident)),

  create: async (input: ResidentInput): Promise<Resident> =>
    toResident(
      await apiFetch<ResidentResponse>('/residence/residents', {
        method: 'POST',
        // CCCD chỉ gửi lúc tạo — backend không cho đổi, vì đổi CCCD nghĩa là một người khác.
        body: { ...toPayload(input), idCard: input.idCard },
      })
    ),

  update: async (id: string, input: Partial<ResidentInput>): Promise<Resident> =>
    toResident(
      await apiFetch<ResidentResponse>(`/residence/residents/${id}`, {
        method: 'PATCH',
        body: toPayload(input),
      })
    ),

  remove: (id: string): Promise<void> =>
    apiFetch<void>(`/residence/residents/${id}`, { method: 'DELETE' }),

  /**
   * Cư dân xem hồ sơ của mình.
   * Gọi: GET /api/v1/residence/residents/me
   */
  getMe: (): Promise<ResidentProfile> =>
    apiFetch<ResidentProfile>('/residence/residents/me'),

  updateMe: (input: Partial<Pick<ResidentInput, 'name' | 'phone' | 'email' | 'avatar'>>): Promise<ResidentProfile> =>
    apiFetch<ResidentProfile>('/residence/residents/me', {
      method: 'PATCH',
      body: toPayload(input),
    }),

  /**
   * Bước 1 xác thực CCCD: upload đủ ảnh mặt trước và mặt sau để OCR.
   * Mặt trước lấy thông tin định danh; mặt sau lấy ngày cấp/ngày hết hạn.
   * Backend gọi dịch vụ OCR và trả về kết quả đã gộp để cư dân kiểm tra.
   * CHƯA lưu chính thức vào hồ sơ.
   * Gọi: POST /api/v1/residence/residents/me/verify-cccd (multipart/form-data)
   */
  verifyCccd: async (frontImage: TepChon, backImage: TepChon): Promise<CccdOcrResult> => {
    // React Native gửi tệp multipart bằng đối tượng {uri, name, type}.
    const formData = new FormData();
    formData.append('frontImage', { uri: frontImage.uri, name: frontImage.name, type: frontImage.type } as unknown as Blob);
    formData.append('backImage', { uri: backImage.uri, name: backImage.name, type: backImage.type } as unknown as Blob);
    return apiFetch<CccdOcrResult>('/residence/residents/me/verify-cccd', {
      method: 'POST',
      body: formData,
    });
  },

  /**
   * Bước 2 xác thực CCCD: cư dân xác nhận thông tin sau khi kiểm tra.
   * Backend lưu chính thức và chuyển verificationStatus = VERIFIED.
   * Gọi: POST /api/v1/residence/residents/me/confirm-cccd
   */
  confirmCccd: (req: ConfirmCccdRequest): Promise<ResidentProfile> =>
    apiFetch<ResidentProfile>('/residence/residents/me/confirm-cccd', {
      method: 'POST',
      body: req,
    }),

  /** Trạng thái đầy đủ/thiếu của hồ sơ để quản lý quyết định đăng ký tạm trú. */
  temporaryResidenceReadiness: (): Promise<TemporaryResidenceReadiness[]> =>
    apiFetch<TemporaryResidenceReadiness[]>('/residence/residents/admin/temporary-residence/readiness'),

  /** Ghi nhận một cư dân vào sổ tạm trú nội bộ của căn hộ. */
  registerTemporaryResidence: (residentId: string, moveInDate: string): Promise<TemporaryResidenceRegistration> =>
    apiFetch<TemporaryResidenceRegistration>(`/residence/residents/${residentId}/temporary-residence`, {
      method: 'POST',
      body: { moveInDate },
    }),
};
