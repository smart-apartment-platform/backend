import { ApiError, BASE } from './client';
import { tokens } from './tokens';

const MAX_IMAGE_SIZE = 10 * 1024 * 1024;
const MAX_VIDEO_SIZE = 50 * 1024 * 1024;
export const VIDEO_TYPES = ['video/mp4', 'video/webm', 'video/quicktime'];

/** Tệp chọn từ thư viện/camera (expo-image-picker) — RN gửi multipart bằng `uri`, không có File/Blob. */
export interface TepChon { uri: string; name: string; type: string; size?: number }

export const filesApi = {
  /** Upload ảnh/video lên máy chủ và nhận về đường dẫn lưu trữ vĩnh viễn */
  upload: async (file: TepChon): Promise<string> => {
    const video = VIDEO_TYPES.includes(file.type);
    if (!video && !file.type.startsWith('image/')) {
      throw new ApiError(400, 'Chỉ chấp nhận file hình ảnh hoặc video (mp4, webm, mov).');
    }
    if (file.size != null && !video && file.size > MAX_IMAGE_SIZE) {
      throw new ApiError(413, 'Ảnh không được lớn hơn 10 MB.');
    }
    if (file.size != null && video && file.size > MAX_VIDEO_SIZE) {
      throw new ApiError(413, 'Video không được lớn hơn 50 MB.');
    }

    const formData = new FormData();
    formData.append('file', { uri: file.uri, name: file.name, type: file.type } as unknown as Blob);

    const headers: Record<string, string> = {};
    const token = tokens.access();
    if (token) headers.Authorization = `Bearer ${token}`;

    const res = await fetch(`${BASE}/residence/files/upload`, { method: 'POST', headers, body: formData });
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      throw new ApiError(res.status, data.detail || 'Upload failed');
    }
    const data = await res.json();
    return data.url;
  },
};
