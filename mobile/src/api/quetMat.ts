import { apiFetch, ApiError, BASE } from './client';
import { tokens } from './tokens';
import type { TepChon } from './files';

/** Quyết định của backend cho MỘT khuôn mặt trong khung hình. */
export type FaceDecision = 'ALLOWED' | 'DENIED' | 'PENDING';

/** Chiều đi qua cổng. */
export type Direction = 'IN' | 'OUT';

/** Nguyên văn `AccessDto.FaceResult` của access-service. */
export interface FaceResult {
  /**
   * `[x, y, w, h]` tính theo PIXEL CỦA ẢNH GỬI LÊN, không phải theo kích thước
   * thẻ `<video>` đang hiển thị. Muốn vẽ khung phải tự quy đổi tỉ lệ.
   */
  bbox: number[];
  residentId: string | null;
  similarity: number;
  liveness: number;
  decision: FaceDecision;
  /** Lý do khi bị từ chối hoặc cần hỏi (tiếng Việt không dấu) — hiện nguyên văn. */
  reason: string | null;
  /** Chỉ khác null khi `decision === 'PENDING'`; dùng được đúng MỘT lần. */
  pendingId: string | null;
  /**
   * Tên, căn hộ và trạng thái cư dân. Backend CHỈ tra cho lượt PENDING (kiosk bắn
   * 2 khung/giây, tra mọi khung thì quá tốn) — ALLOWED/DENIED luôn null.
   *
   * Ba trường này có thể vắng mặt (`undefined`) ở bản backend cũ, và null ngay cả
   * ở PENDING khi tra tên hỏng — fail-soft có chủ ý, thiếu tên vẫn phải chốt được
   * bằng ảnh khuôn mặt.
   */
  subjectName?: string | null;
  apartmentCode?: string | null;
  /**
   * Backend cố ý TRẢ CẢ cư dân đã chuyển đi thay vì lọc bỏ, vì người đã chuyển đi
   * mà đang đứng trước cổng chính là ca bảo vệ cần biết nhất — giao diện phải
   * hiện rõ `MOVED_OUT`, đừng để chìm sau cái tên.
   */
  residentStatus?: 'ACTIVE' | 'MOVED_OUT' | null;
  /**
   * Khung này vừa ghi một dòng nhật ký mới (và mở cửa nếu ALLOWED). `false` = khung lặp
   * của lượt đã ghi, ví dụ trong 60 giây nghỉ sau khi đã cho vào. Vắng ở backend cũ.
   */
  recorded?: boolean;
}

/**
 * Một lượt quét từ camera RTSP đang chờ bảo vệ chốt (contract C5/C6): cùng dạng cho
 * WS `face.pending` và `GET /security/face/pending`.
 */
export interface FacePending {
  pendingId: string;
  cameraId: string;
  cameraName: string | null;
  gate: string | null;
  direction: Direction | null;
  subjectName: string | null;
  apartmentCode: string | null;
  residentStatus: 'ACTIVE' | 'MOVED_OUT' | null;
  similarity: number;
  liveness: number;
  taoLuc: string;
}

/** WS `face.decided`: một lượt đã được chốt (ở màn này hoặc máy khác). */
export interface FaceDecided {
  pendingId: string;
  decision: FaceDecision;
}

export const quetMatApi = {
  /**
   * Các lượt đang chờ từ camera RTSP — để màn mở sau vẫn thấy lượt đã phát qua WS trước đó.
   *
   * Gọi: GET /api/v1/access/security/face/pending
   */
  pending: () => apiFetch<FacePending[]>('/access/security/face/pending'),

  /**
   * Gửi một khung hình để nhận diện. Trả về một phần tử cho MỖI mặt thấy được,
   * mảng rỗng nếu khung hình không có mặt nào.
   *
   * Khi ai-service chết, backend trả 503 (fail-closed, không tự cho qua) — ném
   * `ApiError(503)` để giao diện báo bảo vệ chuyển sang kiểm tra tay.
   *
   * Gọi: POST /api/v1/access/security/face/identify (multipart/form-data)
   *
   * Dùng `fetch` thẳng thay vì `apiFetch` vì thân là FormData: `apiFetch` luôn
   * `JSON.stringify` thân và đặt Content-Type JSON. Đánh đổi: KHÔNG có bước tự
   * gia hạn token của `apiFetch`, nên 401 phải để màn hình xử lý.
   *
   * Mobile: khung hình là file ảnh tạm của expo-camera, RN gửi multipart bằng `{uri,name,type}`.
   */
  identify: async (khungHinh: TepChon, gate: string, direction: Direction): Promise<FaceResult[]> => {
    const formData = new FormData();
    formData.append('image', { uri: khungHinh.uri, name: khungHinh.name, type: khungHinh.type } as unknown as Blob);
    formData.append('gate', gate);
    formData.append('direction', direction);

    const headers: Record<string, string> = {};
    const token = tokens.access();
    if (token) headers.Authorization = `Bearer ${token}`;

    const res = await fetch(`${BASE}/access/security/face/identify`, {
      method: 'POST',
      headers,
      body: formData,
    });

    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      throw new ApiError(res.status, data.detail || 'Nhận diện khuôn mặt thất bại');
    }

    return res.json() as Promise<FaceResult[]>;
  },

  /**
   * Bảo vệ chốt một lượt quét rơi vào vùng giữa (PENDING).
   *
   * Một `pendingId` chỉ dùng được MỘT lần — gọi lại lần hai backend trả 404.
   *
   * Gọi: POST /api/v1/access/security/face/confirm
   */
  confirm: (pendingId: string, allow: boolean): Promise<FaceResult> =>
    apiFetch<FaceResult>('/access/security/face/confirm', {
      method: 'POST',
      body: { pendingId, allow },
    }),
};
