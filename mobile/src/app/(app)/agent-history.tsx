import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useLocalSearchParams } from 'expo-router';
import {
  agentAdminApi, type AgentConversation, type AgentConversationDetail, type AgentConversationPage, type AgentToolCall,
} from '../../api/agentAdmin';
import { loiAgent as doiLoi } from '../../api/agent';
import { Alert, Badge, Button, ChonMot, EmptyState, Field, HopThoai, LoadingState, Panel, Screen, colors, space, text } from '../../ui';
import { OChon } from '../../features/quan-tri/OChon';
import { PhanTrang } from '../../features/quan-tri/PhanTrang';
import { isDateText } from '../../features/quan-tri/ngayGio';

const PAGE_SIZE = 20;
const VAI_TRO = ['ADMIN', 'MANAGER', 'SECURITY', 'RESIDENT'];

const thoiGian = (iso: string) =>
  new Date(iso).toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });

/** `date` (yyyy-mm-dd) → đầu ngày / cuối ngày theo giờ Việt Nam (+07:00); rỗng → undefined. */
const dauNgay = (v: string) => (v ? `${v}T00:00:00+07:00` : undefined);
const cuoiNgay = (v: string) => (v ? `${v}T23:59:59.999+07:00` : undefined);
/** Ô ngày gõ tay: chỉ lấy khi đủ và đúng dạng. */
const ngayHopLe = (v: string) => (isDateText(v.trim()) ? v.trim() : '');

const TOOL_TONE = { OK: 'success', LOI: 'danger', TU_CHOI: 'warning' } as const;
const TOOL_NHAN = { OK: 'Thành công', LOI: 'Lỗi', TU_CHOI: 'Từ chối' } as const;

function ToolCall({ t }: { t: AgentToolCall }) {
  return (
    <View style={s.wrap}>
      <Text style={[s.mono, { fontWeight: '700' }]}>{t.name}</Text>
      <Badge tone={TOOL_TONE[t.status] ?? 'neutral'}>{TOOL_NHAN[t.status] ?? t.status}</Badge>
      <Text style={text.muted}>{t.ms} ms</Text>
      {t.resultSummary ? <Text style={{ fontSize: 12, color: colors.textSecondary }}>{t.resultSummary}</Text> : null}
    </View>
  );
}

function ChiTiet({ id, onClose }: { id: string; onClose: () => void }) {
  const [d, setD] = useState<AgentConversationDetail | null>(null);
  const [loi, setLoi] = useState('');

  useEffect(() => {
    let huy = false;
    agentAdminApi.conversation(id)
      .then(r => { if (!huy) setD(r); })
      .catch((err: unknown) => { if (!huy) setLoi(doiLoi(err)); });
    return () => { huy = true; };
  }, [id]);

  return (
    <HopThoai title={d ? d.conversation.title || 'Hội thoại' : 'Hội thoại'} onClose={onClose}
      footer={<Button title="Đóng" variant="secondary" onPress={onClose} style={{ flex: 1 }} />}>
      {loi ? <Alert tone="danger">{loi}</Alert> : null}
      {!d && !loi && <LoadingState />}
      {d && <>
        <Text style={text.muted}>
          {d.conversation.username} · {d.conversation.roles.join(', ')} · {d.conversation.messageCount} tin nhắn
        </Text>
        {d.messages.map(m => (
          <View key={m.id} style={s.card}>
            <View style={s.wrap}>
              <Badge tone={m.role === 'USER' ? 'primary' : 'neutral'}>{m.role === 'USER' ? 'Người dùng' : 'Trợ lý'}</Badge>
              <Text style={text.muted}>{thoiGian(m.at)}</Text>
              {m.refused && <Badge tone="danger">Bị từ chối</Badge>}
            </View>
            <Text style={text.body} selectable>{m.content}</Text>
            {m.refused && <Text style={{ fontSize: 12, color: colors.danger }}>Lý do: {m.refused}</Text>}
            {m.toolCalls && m.toolCalls.length > 0 && (
              <View style={{ gap: 4 }} accessibilityLabel="Công cụ đã gọi">
                {m.toolCalls.map((t, i) => <ToolCall key={i} t={t} />)}
              </View>
            )}
            {m.cards && m.cards.length > 0 && m.cards.map(c => (
              <View key={c.actionId} style={s.subCard}>
                <Text style={[text.strong, { fontSize: 13 }]}>Thẻ xác nhận: {c.tieuDe}</Text>
                {c.dongMoTa.map((l, i) => <Text key={i} style={{ fontSize: 12, color: colors.textSecondary }}>{l}</Text>)}
                <Text style={text.muted}>Hết hạn: {thoiGian(c.hetHanLuc)}</Text>
              </View>
            ))}
            {m.role === 'ASSISTANT' && m.feedback && (
              <View style={s.wrap}>
                <Badge tone={m.feedback === 'UP' ? 'success' : 'danger'}>{m.feedback === 'UP' ? '👍 Hữu ích' : '👎 Chưa tốt'}</Badge>
                {m.feedbackComment ? <Text style={{ color: colors.textSecondary }}>“{m.feedbackComment}”</Text> : null}
              </View>
            )}
            {m.role === 'ASSISTANT' && (m.model || m.tokensIn != null || m.tokensOut != null) && (
              <Text style={text.muted}>
                {m.model ?? '—'} · {m.tokensIn ?? 0} token vào / {m.tokensOut ?? 0} token ra
                {m.latencyMs != null && ` · ${m.latencyMs} ms`}
              </Text>
            )}
          </View>
        ))}
      </>}
    </HopThoai>
  );
}

/** Lịch sử trò chuyện với trợ lý AI của mọi người dùng (ADMIN, chỉ xem). */
export default function AgentHistoryScreen() {
  const params = useLocalSearchParams<{ open?: string }>();
  const [role, setRole] = useState('');
  const [refused, setRefused] = useState(false);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<AgentConversationPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [loi, setLoi] = useState('');
  const [lanTai, setLanTai] = useState(0);
  const [xem, setXem] = useState<string | null>(params.open ?? null);

  // Mở từ màn thống kê (?open=…) khi màn đã nằm sẵn trong ngăn xếp.
  useEffect(() => { if (params.open) setXem(params.open); }, [params.open]);

  const fromOk = ngayHopLe(from);
  const toOk = ngayHopLe(to);

  useEffect(() => {
    let huy = false;
    setLoading(true);
    setLoi('');
    agentAdminApi.conversations({
      role: role || undefined, refused, from: dauNgay(fromOk), to: cuoiNgay(toOk), page, size: PAGE_SIZE,
    })
      .then(d => { if (!huy) setData(d); })
      .catch((err: unknown) => { if (!huy) setLoi(doiLoi(err)); })
      .finally(() => { if (!huy) setLoading(false); });
    return () => { huy = true; };
  }, [role, refused, fromOk, toOk, page, lanTai]);

  const total = data?.total ?? 0;
  const dangLoc = !!(role || refused || from || to);
  const xoaLoc = () => { setRole(''); setRefused(false); setFrom(''); setTo(''); setPage(0); };
  const saiNgay = (v: string) => (v.trim() && !ngayHopLe(v) ? 'Nhập dạng YYYY-MM-DD.' : undefined);

  const the = (c: AgentConversation) => (
    <Pressable key={c.id} onPress={() => setXem(c.id)} accessibilityLabel={`Xem hội thoại ${c.title || c.username}`}
      style={({ pressed }) => [s.card, pressed && { opacity: 0.8 }]}>
      <View style={s.rowBetween}>
        <Text style={text.strong}>{c.username}</Text>
        <Text style={text.muted}>{c.roles.join(', ')}</Text>
      </View>
      <Text style={text.body} numberOfLines={2}>{c.title || '—'}</Text>
      <View style={s.wrap}>
        <Text style={text.muted}>{c.messageCount} tin</Text>
        {c.refusedCount > 0 && <Badge tone="danger">{`${c.refusedCount} bị từ chối`}</Badge>}
        <Text style={[text.muted, { flex: 1, textAlign: 'right' }]}>{thoiGian(c.updatedAt)}</Text>
        <Ionicons name="chevron-forward" size={16} color={colors.textMuted} />
      </View>
    </Pressable>
  );

  return (
    <Screen onRefresh={() => setLanTai(n => n + 1)} refreshing={false}>
      {xem && <ChiTiet id={xem} onClose={() => setXem(null)} />}

      <Text style={text.muted}>Các cuộc trò chuyện của người dùng với trợ lý AI</Text>

      {loi ? (
        <Alert tone="danger" title="Không tải được lịch sử"
          action={<Button title="Thử lại" variant="secondary" onPress={() => setLanTai(n => n + 1)} />}>
          {loi}
        </Alert>
      ) : null}

      <Panel>
        <ChonMot label="Vai trò" value={role} onChange={v => { setRole(v); setPage(0); }}
          options={[{ value: '', label: 'Tất cả vai trò' }, ...VAI_TRO.map(r => ({ value: r, label: r }))]} />
        <OChon checked={refused} onChange={() => { setRefused(v => !v); setPage(0); }} label="Chỉ bị từ chối" />
        <View style={{ flexDirection: 'row', gap: space.sm }}>
          <View style={{ flex: 1 }}>
            <Field label="Từ ngày" value={from} placeholder="YYYY-MM-DD" autoCapitalize="none" error={saiNgay(from)}
              onChangeText={v => { setFrom(v); setPage(0); }} />
          </View>
          <View style={{ flex: 1 }}>
            <Field label="Đến ngày" value={to} placeholder="YYYY-MM-DD" autoCapitalize="none" error={saiNgay(to)}
              onChangeText={v => { setTo(v); setPage(0); }} />
          </View>
        </View>
        {dangLoc && <Button title="Xóa bộ lọc" variant="secondary" onPress={xoaLoc} />}
        <PhanTrang page={page} size={PAGE_SIZE} total={total} donVi="hội thoại" loading={loading} onChange={setPage} />
      </Panel>

      {loading && !data ? <LoadingState />
        : data && data.items.length > 0 ? data.items.map(the)
        : !loi && (
          <EmptyState icon="search-outline"
            title={dangLoc ? 'Không có hội thoại nào khớp bộ lọc' : 'Chưa có hội thoại nào'}
            action={dangLoc ? <Button title="Xóa bộ lọc" variant="secondary" onPress={xoaLoc} /> : undefined} />
        )}

      {data && data.items.length > 0 && <PhanTrang page={page} size={PAGE_SIZE} total={total} donVi="hội thoại" loading={loading} onChange={setPage} />}
    </Screen>
  );
}

const s = StyleSheet.create({
  card: { backgroundColor: colors.surface, borderRadius: 14, borderWidth: 1, borderColor: colors.border, padding: space.md, gap: 6 },
  subCard: { borderWidth: 1, borderColor: colors.border, borderRadius: 10, padding: space.sm, gap: 2 },
  wrap: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 6 },
  rowBetween: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', gap: space.sm },
  mono: { fontSize: 12, color: colors.text },
});
