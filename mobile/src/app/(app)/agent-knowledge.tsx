import { useCallback, useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import * as DocumentPicker from 'expo-document-picker';
import { agentAdminApi, type KnowledgeHit, type KnowledgeOverview } from '../../api/agentAdmin';
import { loiAgent } from '../../api/agent';
import type { TepChon } from '../../api/files';
import {
  Alert, Badge, Button, EmptyState, Field, InfoRow, LoadingState, Panel, Screen, colors, confirm, space, text, toast,
} from '../../ui';
import { doiLoi } from '../../features/quan-tri/accountUtils';

const MAX_BYTES = 1024 * 1024;

const thoiGian = (iso: string) =>
  new Date(iso).toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/** Kho tri thức của trợ lý AI (ADMIN): nạp file nội quy .md, hỏi thử, xem lịch sử nạp. */
export default function AgentKnowledgeScreen() {
  const [data, setData] = useState<KnowledgeOverview | null>(null);
  const [loading, setLoading] = useState(true);
  const [loi, setLoi] = useState('');
  const [file, setFile] = useState<TepChon | null>(null);
  const [loiFile, setLoiFile] = useState('');
  const [dangNap, setDangNap] = useState(false);
  const [q, setQ] = useState('');
  const [dangHoi, setDangHoi] = useState(false);
  const [ketQua, setKetQua] = useState<KnowledgeHit[] | null>(null);

  const tai = useCallback(async () => {
    setLoading(true);
    setLoi('');
    try {
      setData(await agentAdminApi.knowledge());
    } catch (err) {
      setLoi(doiLoi(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { void tai(); }, [tai]);

  const chonFile = (f: TepChon | null) => {
    setLoiFile('');
    if (f && !f.name.toLowerCase().endsWith('.md')) {
      setLoiFile('Chỉ nhận file .md (Markdown).');
      f = null;
    } else if (f && f.size != null && f.size > MAX_BYTES) {
      setLoiFile('File vượt quá 1 MB.');
      f = null;
    }
    setFile(f);
  };

  /** Thay `<input type="file" accept=".md">`: nhiều máy không nhận MIME text/markdown nên cho chọn mọi tệp rồi kiểm đuôi. */
  const moChon = async () => {
    const r = await DocumentPicker.getDocumentAsync({ type: '*/*', copyToCacheDirectory: true });
    if (r.canceled || !r.assets[0]) return;
    const a = r.assets[0];
    chonFile({ uri: a.uri, name: a.name, type: a.mimeType ?? 'text/markdown', size: a.size });
  };

  const nap = async () => {
    if (!file) return;
    if (!(await confirm({
      title: 'Nạp file tri thức mới?',
      message: 'Nạp file này sẽ THAY TOÀN BỘ kho tri thức hiện tại. Tiếp tục?',
      confirmText: 'Nạp và thay thế',
      danger: true,
    }))) return;
    setDangNap(true);
    try {
      const r = await agentAdminApi.upload(file);
      toast(`Đã nạp ${r.chunkCount} đoạn`);
      chonFile(null);
      setKetQua(null);
      await tai();
    } catch (err) {
      chonFile(null);
      toast(loiAgent(err), 'Lỗi');
    } finally {
      setDangNap(false);
    }
  };

  const hoiThu = async () => {
    const tuKhoa = q.trim();
    if (!tuKhoa) return;
    setDangHoi(true);
    try {
      setKetQua(await agentAdminApi.search(tuKhoa));
    } catch (err) {
      setKetQua(null);
      toast(loiAgent(err), 'Lỗi');
    } finally {
      setDangHoi(false);
    }
  };

  const hienTai = data?.current[0];

  return (
    <Screen onRefresh={() => void tai()} refreshing={false}>
      <Text style={text.muted}>Nội quy và hướng dẫn mà trợ lý AI dùng để trả lời cư dân</Text>

      {loi ? (
        <Alert tone="danger" title="Không tải được kho tri thức"
          action={<Button title="Thử lại" variant="secondary" onPress={() => void tai()} />}>
          {loi}
        </Alert>
      ) : null}

      <Panel title="Bản đang dùng">
        {loading && !data ? <LoadingState /> : hienTai ? (
          <View>
            <InfoRow label="Tên file" value={hienTai.file_name} />
            <InfoRow label="Người nạp" value={hienTai.uploaded_by} />
            <InfoRow label="Nạp lúc" value={thoiGian(hienTai.uploaded_at)} />
            <InfoRow label="Số đoạn" value={hienTai.chunk_count} />
          </View>
        ) : (
          !loi && <EmptyState icon="book-outline" title="Chưa nạp nội quy"
            description="Nạp file .md bên dưới để trợ lý AI có căn cứ trả lời." />
        )}
      </Panel>

      <Panel title="Nạp file mới" icon="cloud-upload-outline">
        {dangNap ? <LoadingState label="Đang tách đoạn và tạo vector, vui lòng chờ…" /> : <>
          <Button title={file ? file.name : 'Chọn file nội quy .md'} variant="secondary" icon="document-text-outline" onPress={() => void moChon()} />
          <Button title="Nạp file" icon="cloud-upload-outline" disabled={!file} onPress={() => void nap()} />
          <Text style={text.muted}>Chỉ nhận file .md, tối đa 1 MB. Nạp mới sẽ thay toàn bộ kho tri thức hiện tại.</Text>
          {loiFile ? <Text style={{ color: colors.danger }} accessibilityRole="alert">{loiFile}</Text> : null}
        </>}
      </Panel>

      <Panel title="Hỏi thử" icon="search-outline">
        <Field label="Câu hỏi thử" value={q} onChangeText={setQ} placeholder="Ví dụ: giờ yên tĩnh trong chung cư"
          returnKeyType="search" onSubmitEditing={() => void hoiThu()} />
        <Button title="Tìm" variant="secondary" icon="search-outline" disabled={dangHoi || !q.trim()} onPress={() => void hoiThu()} />
        {dangHoi && <LoadingState label="Đang tìm…" />}
        {ketQua && !dangHoi && (ketQua.length === 0 ? (
          <EmptyState title="Không có đoạn nào phù hợp" />
        ) : ketQua.map((h, i) => (
          <View key={i} style={s.hit}>
            <View style={s.row}>
              <Text style={[text.strong, { flex: 1 }]}>{h.headingPath || '(không có mục)'}</Text>
              <Badge tone="primary">Điểm {h.score.toFixed(2)}</Badge>
            </View>
            <Text style={{ fontSize: 14, color: colors.textSecondary }}>
              {h.content.length > 200 ? `${h.content.slice(0, 200)}…` : h.content}
            </Text>
          </View>
        )))}
      </Panel>

      <Panel title="Lịch sử nạp">
        {data && data.history.length > 0 ? data.history.map(h => (
          <View key={h.id} style={s.hit}>
            <View style={s.row}>
              <Text style={[text.strong, { flex: 1 }]}>{h.file_name}</Text>
              <Badge tone={h.active ? 'success' : 'neutral'}>{h.active ? 'Đang dùng' : 'Đã thay'}</Badge>
            </View>
            <Text style={text.muted}>{h.uploaded_by} · {thoiGian(h.uploaded_at)} · {h.chunk_count} đoạn</Text>
          </View>
        )) : <EmptyState title="Chưa có lần nạp nào" />}
      </Panel>
    </Screen>
  );
}

const s = StyleSheet.create({
  hit: { borderWidth: 1, borderColor: colors.border, borderRadius: 10, padding: space.md, gap: 4 },
  row: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
});
