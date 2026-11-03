import { File, Paths } from 'expo-file-system';
import * as Sharing from 'expo-sharing';

/** Blob → base64 (bỏ tiền tố data URI). RN không có Blob.arrayBuffer nhưng có FileReader.readAsDataURL. */
function base64Cua(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(String(r.result).replace(/^data:[^,]*,/, ''));
    r.onerror = () => reject(r.error ?? new Error('Không đọc được tệp.'));
    r.readAsDataURL(blob);
  });
}

/**
 * Bản mobile của `luuFile` web (thẻ <a download>): ghi Blob vào bộ nhớ đệm của app rồi mở
 * bảng chia sẻ hệ thống để người dùng lưu vào Tệp, gửi qua Zalo/mail…
 */
export async function luuFile(blob: Blob, tenFile: string) {
  const f = new File(Paths.cache, tenFile);
  if (f.exists) f.delete();
  f.create();
  f.write(await base64Cua(blob), { encoding: 'base64' });
  await Sharing.shareAsync(f.uri, { mimeType: blob.type || undefined, dialogTitle: tenFile });
}
