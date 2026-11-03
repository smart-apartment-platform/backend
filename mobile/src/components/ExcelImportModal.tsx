import { useState, type ReactNode } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import * as DocumentPicker from 'expo-document-picker';
import { ApiError } from '../api/client';
import { excelApi, type ImportResult } from '../api/excel';
import type { TepChon } from '../api/files';
import { Alert, Badge, Button, HopThoai, colors, radius, space, text, toast } from '../ui';

const MAX_BYTES = 5 * 1024 * 1024;
const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';

function loiApi(err: unknown): string {
  if (!(err instanceof ApiError)) return 'Không kết nối được máy chủ.';
  if (err.status === 413) return 'File vượt quá 5 MB.';
  return err.detail;
}

/** Đổi kết quả nhập thành một câu ngắn cho toast/ô tóm tắt. */
function tomTatNhap(r: ImportResult): string {
  const phan = [`${r.created} tạo mới`, `${r.updated} cập nhật`];
  if (r.skipped) phan.push(`${r.skipped} bỏ qua`);
  return `${r.total} dòng: ${phan.join(', ')}`;
}

type TepExcel = TepChon & { lastModified: number };

type Props = {
  title: string;
  /** Đường API nhập (sau /api/v1), vd `/residence/residents/import`. */
  importPath: string;
  /** Đường API file mẫu, vd `/residence/residents/import-template.xlsx`. */
  templatePath: string;
  templateFileName: string;
  /** Tham số query phụ gửi kèm cả file mẫu lẫn lệnh nhập (vd `{ period }`). */
  params?: Record<string, string>;
  /** Có giá trị = chưa cho tải mẫu/kiểm tra (vd chưa chọn kỳ hợp lệ). */
  blockedReason?: string;
  description?: ReactNode;
  /** Ô nhập phụ đặt trên ô chọn file (vd chọn kỳ). */
  extra?: ReactNode;
  onClose: () => void;
  /** Gọi sau khi nhập thật thành công (để trang tải lại danh sách). */
  onDone: (r: ImportResult) => void;
};

/**
 * Hộp thoại nhập Excel dùng chung: tải mẫu → chọn file → "Kiểm tra" (dryRun=true) → chỉ khi
 * không có lỗi mới bật "Nhập dữ liệu". Kết quả kiểm tra gắn với đúng file + tham số lúc kiểm:
 * đổi file hoặc đổi kỳ là phải kiểm lại.
 */
export function ExcelImportModal({ title, importPath, templatePath, templateFileName, params, blockedReason, description, extra, onClose, onDone }: Props) {
  const [file, setFile] = useState<TepExcel | null>(null);
  const [fileErr, setFileErr] = useState('');
  const [busy, setBusy] = useState<'template' | 'check' | 'import' | null>(null);
  const [loi, setLoi] = useState('');
  const [ketQua, setKetQua] = useState<{ sig: string; r: ImportResult } | null>(null);

  const sig = file ? `${file.name}:${file.size}:${file.lastModified}|${JSON.stringify(params ?? {})}` : '';
  const kq = ketQua && ketQua.sig === sig ? ketQua.r : null;
  const coTheNhap = !!kq && kq.errors.length === 0 && !blockedReason && busy === null;

  const chonFile = (f: TepExcel | null) => {
    setLoi('');
    setKetQua(null);
    if (f && !f.name.toLowerCase().endsWith('.xlsx')) { setFile(null); setFileErr('Chỉ nhận file Excel .xlsx.'); return; }
    if (f && f.size != null && f.size > MAX_BYTES) { setFile(null); setFileErr('File vượt quá 5 MB.'); return; }
    setFileErr('');
    setFile(f);
  };

  const moChonFile = async () => {
    const r = await DocumentPicker.getDocumentAsync({ type: [XLSX_MIME, 'application/octet-stream'], copyToCacheDirectory: true });
    if (r.canceled) return;
    const a = r.assets[0];
    chonFile({ uri: a.uri, name: a.name, type: a.mimeType ?? XLSX_MIME, size: a.size, lastModified: a.lastModified });
  };

  const taiMau = async () => {
    setBusy('template'); setLoi('');
    try { await excelApi.tai(templatePath, templateFileName, params); }
    catch (e) { setLoi(loiApi(e)); }
    finally { setBusy(null); }
  };

  const kiemTra = async () => {
    if (!file) return;
    setBusy('check'); setLoi('');
    try { setKetQua({ sig, r: await excelApi.nhap(importPath, file, true, params) }); }
    catch (e) { setKetQua(null); setLoi(loiApi(e)); }
    finally { setBusy(null); }
  };

  const nhap = async () => {
    if (!file || !coTheNhap) return;
    setBusy('import'); setLoi('');
    try {
      const r = await excelApi.nhap(importPath, file, false, params);
      if (r.errors.length) {
        // Dữ liệu đổi giữa lần kiểm và lần nhập: backend không ghi gì, hiện lỗi mới.
        setKetQua({ sig, r });
        toast('Dữ liệu có lỗi, chưa nhập dòng nào. Xem bảng lỗi.', 'Lỗi');
        return;
      }
      toast(`Đã nhập ${tomTatNhap(r)}.`);
      onDone(r);
      onClose();
    } catch (e) {
      setLoi(loiApi(e));
    } finally {
      setBusy(null);
    }
  };

  return (
    <HopThoai title={title}
      onClose={() => { if (busy !== 'import') onClose(); }}
      footer={<View style={{ flex: 1, gap: space.sm }}>
        <View style={s.row}>
          <Button title="Kiểm tra" variant="secondary" icon="search" style={{ flex: 1 }}
            onPress={() => void kiemTra()} disabled={!file || !!blockedReason || busy !== null} loading={busy === 'check'} />
          <Button title="Nhập dữ liệu" icon="cloud-upload-outline" style={{ flex: 1 }}
            onPress={() => void nhap()} disabled={!coTheNhap} loading={busy === 'import'} />
        </View>
        <Button title="Đóng" variant="ghost" onPress={onClose} disabled={busy === 'import'} />
      </View>}>
      <Text style={text.muted}>
        {description ?? 'Dòng đầu là tiêu đề cột theo file mẫu. Tối đa 2000 dòng, file ≤ 5 MB.'}{' '}
        Có lỗi ở bất kỳ dòng nào thì không dòng nào được nhập.
      </Text>

      {extra}

      <Button title="Tải file mẫu" variant="secondary" icon="download-outline" style={{ alignSelf: 'flex-start' }}
        onPress={() => void taiMau()} disabled={!!blockedReason || busy !== null} loading={busy === 'template'} />

      <View style={{ gap: 6 }}>
        <Text style={s.label}>File Excel (.xlsx)</Text>
        <Button title={file ? 'Chọn file khác' : 'Chọn file'} variant="secondary" icon="document-outline"
          onPress={() => void moChonFile()} disabled={busy !== null} />
        {fileErr
          ? <Text style={s.error}>{fileErr}</Text>
          : file ? <Text style={text.muted}>{file.name}{file.size != null ? ` · ${(file.size / 1024).toFixed(0)} KB` : ''}</Text> : null}
      </View>

      {blockedReason && <Alert tone="warning">{blockedReason}</Alert>}
      {loi && <Alert tone="danger" title="Không xử lý được file">{loi}</Alert>}

      {kq && (
        <>
          <View style={[s.row, { flexWrap: 'wrap' }]}>
            <Badge tone="neutral">Tổng {kq.total} dòng</Badge>
            <Badge tone="success">Tạo mới {kq.created}</Badge>
            <Badge tone="primary">Cập nhật {kq.updated}</Badge>
            {kq.skipped > 0 && <Badge tone="warning">Bỏ qua {kq.skipped}</Badge>}
            {kq.errors.length > 0 && <Badge tone="danger">{kq.errors.length} lỗi</Badge>}
          </View>
          {kq.errors.length === 0
            ? <Alert tone="success">File hợp lệ. Bấm "Nhập dữ liệu" để ghi.</Alert>
            : (
              <View style={s.loiKhung}>
                {kq.errors.map((e, i) => (
                  <View key={`${e.row}-${e.column ?? ''}-${i}`} style={[s.loiDong, i > 0 && s.loiVien]}>
                    <Text style={text.muted}>Dòng {e.row} · {e.column || '—'}</Text>
                    <Text style={text.body}>{e.message}</Text>
                  </View>
                ))}
              </View>
            )}
        </>
      )}
    </HopThoai>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', gap: space.sm },
  label: { fontSize: 13, fontWeight: '600', color: colors.textSecondary },
  error: { fontSize: 12, color: colors.danger },
  loiKhung: { borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, backgroundColor: colors.surface },
  loiDong: { padding: space.md, gap: 2 },
  loiVien: { borderTopWidth: 1, borderTopColor: colors.border },
});
