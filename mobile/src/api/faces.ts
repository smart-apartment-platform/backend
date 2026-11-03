import { apiFetch, ApiError, BASE } from './client';
import { tokens } from './tokens';
import type { TepChon } from './files';

/** RN không có Blob từ file: phần multipart là `{uri,name,type}`. */
const phanAnh = (anh: TepChon, ten: string) => ({ uri: anh.uri, name: ten, type: anh.type }) as unknown as Blob;

/** Số ảnh backend chấp nhận cho một lần đăng ký (ai-service: `SO_ANH_TOI_THIEU`/`SO_ANH_TOI_DA`). */
export const ANH_TOI_THIEU = 3;
export const ANH_TOI_DA = 5;

/**
 * Ngưỡng độ sáng tối thiểu của ảnh khuôn mặt, thang 0–1.
 *
 * TRÙNG với ngưỡng backend dùng để loại ảnh quá tối. Giao diện đo độ sáng ngay trong
 * trình duyệt bằng đúng con số này để người dùng biết mình tối TRƯỚC khi bấm chụp,
 * chứ không phải đợi máy chủ trả lời. Đổi ngưỡng thì đổi ở đây và ở backend cùng lúc.
 */
export const NGUONG_DO_SANG = 0.25;

/**
 * Mốc yaw ai-service dùng để xếp một ảnh vào GIUA / TRAI / PHAI:
 * GIUA khi `NGUONG_YAW_GIUA_MIN ≤ yaw ≤ NGUONG_YAW_GIUA_MAX`, TRAI khi `yaw ≥ NGUONG_YAW_TRAI`,
 * PHAI khi `yaw ≤ NGUONG_YAW_PHAI`, còn lại là `CHUA_DU`.
 *
 * PHẢI KHỚP `NGUONG_YAW_*` trong `ai-service/face_routes.py` — ngưỡng TẠM, chưa hiệu chỉnh
 * bằng ảnh quay đầu thật. Đổi thì phải đổi CẢ HAI chỗ.
 *
 * Giao diện chỉ dùng mấy số này để NÓI cho người dùng còn thiếu bao nhiêu; quyết định
 * đạt hay không vẫn theo `angle` backend trả về.
 */
export const NGUONG_YAW_GIUA_MIN = 0.45;
export const NGUONG_YAW_GIUA_MAX = 0.55;
export const NGUONG_YAW_TRAI = 0.60;
export const NGUONG_YAW_PHAI = 0.40;

/**
 * Góc quay đầu ai-service đọc được từ một ảnh.
 *
 * `CHUA_DU` nghĩa là đã quay nhưng chưa đủ sâu để tính là TRAI/PHAI.
 */
export type GocMat = 'TRAI' | 'PHAI' | 'GIUA' | 'CHUA_DU';

/**
 * Kết quả soi thử MỘT ảnh trước khi đăng ký.
 *
 * `ok` CHỈ nói về chất lượng ảnh (thấy đúng một mặt, đủ nét, đủ sáng). Góc mặt có khớp
 * bước đang hướng dẫn hay không là việc của giao diện — backend không dùng `angle` để
 * quyết `ok`.
 *
 * `yaw`, `angle`, `brightness`, `quality` = null khi không thấy mặt nào.
 */
export interface FaceCheckResult {
  ok: boolean;
  /** Lý do ảnh không dùng được, tiếng Việt KHÔNG dấu, hiện nguyên văn. Null khi `ok`. */
  reason: string | null;
  faces: number;
  yaw: number | null;
  angle: GocMat | null;
  brightness: number | null;
  quality: number | null;
}

/**
 * Một ảnh bị loại khi đăng ký.
 *
 * `index` là vị trí trong danh sách ảnh gửi lên, ĐẾM TỪ 0 — backend giữ nguyên thứ tự
 * để giao diện đánh dấu đúng tấm ảnh nào hỏng.
 */
export interface FaceRejected {
  index: number;
  reason: string;
}

/** Nguyên văn `FaceEnrollResult` của residence-service. */
export interface FaceEnrollResult {
  enrolled: number;
  rejected: FaceRejected[];
  /**
   * CHỈ có ý nghĩa ở kết quả POST. Với GET, backend không lưu lại điểm chất lượng nên
   * luôn trả 0.0 — đừng hiển thị giá trị này ở màn xem trạng thái, người dùng sẽ tưởng
   * ảnh của mình chất lượng bằng 0.
   */
  qualityAvg: number;
  enrolledAt: string | null;
}

/**
 * Lỗi 422 khi đăng ký khuôn mặt: thân lỗi RFC 7807 có thêm trường `rejected` cho biết
 * ảnh nào bị loại và vì sao (xem `ApiExceptionHandler` của residence-service).
 */
export class FaceEnrollError extends ApiError {
  readonly rejected: FaceRejected[];

  constructor(status: number, detail: string, rejected: FaceRejected[]) {
    super(status, detail);
    this.name = 'FaceEnrollError';
    this.rejected = rejected;
  }
}

/**
 * API khuôn mặt cho chính mình (`memberId` bỏ trống → `/residents/me/faces`) hoặc cho một
 * thành viên trong sổ hộ (`/resident/household/members/{memberId}/faces` — chủ hộ hoặc
 * chính thành viên). Với thành viên, backend bắt buộc `dongY=true` khi đăng ký.
 */
export function facesApiFor(memberId?: string) {
  const duong = memberId ? `/residence/resident/household/members/${memberId}/faces` : '/residence/residents/me/faces';
  return {
    /**
     * Xem trạng thái đăng ký khuôn mặt của chính mình.
     * Gọi: GET /api/v1/residence/residents/me/faces
     */
    getMine: (): Promise<FaceEnrollResult> =>
      apiFetch<FaceEnrollResult>(duong),

    /**
     * Đăng ký khuôn mặt: gửi nhiều ảnh cùng tên phần `images`.
     *
     * Cần TỐI THIỂU `ANH_TOI_THIEU` ảnh ĐẠT YÊU CẦU, nếu không backend trả 422 và giữ
     * nguyên đăng ký cũ (nó chỉ ghi đè khi đủ ảnh tốt).
     *
     * Gọi: POST /api/v1/residence/residents/me/faces (multipart/form-data)
     */
    enroll: async (images: TepChon[]): Promise<FaceEnrollResult> => {
      const formData = new FormData();
      // Đặt tên file tường minh: phần multipart không có filename bị Spring coi là chuỗi
      // chứ không phải MultipartFile.
      images.forEach((anh, i) => formData.append('images', phanAnh(anh, `khuon-mat-${i + 1}.jpg`)));
      if (memberId) formData.append('dongY', 'true');

      const headers: Record<string, string> = {};
      const token = tokens.access();
      if (token) headers.Authorization = `Bearer ${token}`;

      const res = await fetch(`${BASE}${duong}`, {
        method: 'POST',
        headers,
        body: formData,
      });

      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        throw new FaceEnrollError(
          res.status,
          data.detail || 'Đăng ký khuôn mặt thất bại',
          data.rejected ?? []
        );
      }

      return res.json() as Promise<FaceEnrollResult>;
    },

    /**
     * Soi thử một ảnh trước khi đăng ký: có thấy mặt không, đủ sáng/đủ nét không, quay góc nào.
     *
     * KHÔNG lưu gì cả, gọi bao nhiêu lần cũng được — dùng cho luồng chụp có hướng dẫn.
     *
     * Gọi: POST /api/v1/residence/residents/me/faces/check (multipart/form-data, field `image`)
     */
    check: async (image: TepChon): Promise<FaceCheckResult> => {
      const formData = new FormData();
      // Có filename thì Spring mới coi là MultipartFile — giống hệt `enroll`.
      formData.append('image', phanAnh(image, 'kiem-tra.jpg'));

      const headers: Record<string, string> = {};
      const token = tokens.access();
      if (token) headers.Authorization = `Bearer ${token}`;

      const res = await fetch(`${BASE}${duong}/check`, {
        method: 'POST',
        headers,
        body: formData,
      });

      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        throw new ApiError(res.status, data.detail || moTaLoiKiemTra(res.status));
      }

      return res.json() as Promise<FaceCheckResult>;
    },

    /**
     * Xóa toàn bộ đăng ký khuôn mặt của chính mình.
     * Gọi: DELETE /api/v1/residence/residents/me/faces
     */
    remove: (): Promise<{ deleted: number }> =>
      apiFetch<{ deleted: number }>(duong, { method: 'DELETE' }),
  };
}

export const facesApi = facesApiFor();

/**
 * Câu tiếng Việt cho những mã lỗi `/check` hay gặp khi thân lỗi không có `detail`:
 * tài khoản chưa gắn hồ sơ cư dân, hoặc ai-service đang chết.
 */
function moTaLoiKiemTra(status: number): string {
  if (status === 404) return 'Tài khoản này chưa gắn với hồ sơ cư dân nào nên chưa kiểm tra được ảnh.';
  if (status === 502 || status === 503) return 'Dịch vụ nhận diện khuôn mặt đang không phản hồi. Hãy thử lại sau giây lát.';
  return 'Không kiểm tra được ảnh vừa chụp.';
}
