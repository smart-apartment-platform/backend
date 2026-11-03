import { apiFetch, apiFetchBlob } from './client';
import type { TepChon } from './files';
import { luuFile } from './luuFile';

/** Một lỗi của file nhập: dòng trong Excel (tính cả dòng tiêu đề), cột theo tiêu đề. */
export interface ImportRowError { row: number; column: string | null; message: string }

/** Kết quả nhập Excel chung của residence/billing. Có lỗi ở bất kỳ dòng nào ⇒ backend không ghi gì. */
export interface ImportResult {
  total: number;
  created: number;
  updated: number;
  skipped: number;
  errors: ImportRowError[];
  dryRun: boolean;
}

function withQuery(path: string, params?: Record<string, string>): string {
  const q = new URLSearchParams(params ?? {}).toString();
  if (!q) return path;
  return `${path}${path.includes('?') ? '&' : '?'}${q}`;
}

export const excelApi = {
  /** Tải file .xlsx (xuất dữ liệu hoặc file mẫu) qua `apiFetchBlob` — cùng token/refresh như mọi API. */
  tai: async (path: string, tenFile: string, params?: Record<string, string>) => {
    await luuFile(await apiFetchBlob(withQuery(path, params)), tenFile);
  },

  /**
   * Gửi file nhập (multipart, field `file`). `apiFetch` đã nhận FormData: bỏ Content-Type để
   * RN tự gắn boundary, vẫn gắn token và tự gia hạn khi 401. RN gửi tệp bằng `uri`.
   */
  nhap: (path: string, file: TepChon, dryRun: boolean, params?: Record<string, string>): Promise<ImportResult> => {
    const form = new FormData();
    form.append('file', { uri: file.uri, name: file.name, type: file.type } as unknown as Blob);
    return apiFetch<ImportResult>(withQuery(path, { ...params, dryRun: String(dryRun) }), { method: 'POST', body: form });
  },
};
