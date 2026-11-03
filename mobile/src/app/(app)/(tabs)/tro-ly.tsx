import { useRef, useState } from 'react';
import { ActivityIndicator, FlatList, KeyboardAvoidingView, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useHeaderHeight } from 'expo-router/react-navigation';
import { agentApi, loiAgent, type ActionCard, type ChatUsage, type Citation, type ConversationSummary, type Rating } from '../../../api/agent';
import { useAuth } from '../../../auth/useAuth';
import { ActionCardView } from '../../../features/ca-nhan/agent/ActionCardView';
import { FeedbackButtons } from '../../../features/ca-nhan/agent/FeedbackButtons';
import { RenderText } from '../../../features/ca-nhan/agent/RenderText';
import { Button, EmptyState, ListItem, Screen, colors, radius, space, text } from '../../../ui';

type Msg = {
  key: string;
  from: 'user' | 'bot' | 'system';
  text: string;
  cards?: ActionCard[];
  citations?: Citation[];
  tools?: string[];
  docLai?: boolean;
  /** id tin ASSISTANT đã lưu; có thì mới hiện nút đánh giá. */
  messageId?: string;
  feedback?: Rating | null;
  feedbackComment?: string | null;
  /** Đang chờ trả lời (bản mobile không dùng stream — RN fetch không có ReadableStream ổn định). */
  streaming?: boolean;
};

const GOI_Y: Record<string, string[]> = {
  RESIDENT: ['Tháng này tôi còn nợ bao nhiêu?', 'Đăng ký khách cho tôi tối nay 7h', 'Hồ bơi mấy giờ mở cửa?'],
  SECURITY: ['Hôm nay có bao nhiêu lượt vào?', 'Có cảnh báo nào chưa xử lý?', 'Tra cứu biển số 51A-12345'],
  MANAGER: ['Căn nào còn nợ phí?', 'Có yêu cầu nào quá hạn?', 'Hợp đồng nào sắp hết hạn?'],
  ADMIN: ['Doanh thu kỳ này thế nào?', 'Tài khoản nào đang bị khóa?', 'Hôm qua ai xóa cư dân?'],
};
const UU_TIEN = ['ADMIN', 'MANAGER', 'SECURITY', 'RESIDENT'];
const MAX_CHAR = 1000;

let seq = 0;
const nextKey = () => `m${++seq}`;

/** Trợ lý cư dân — port AgentChatPanel (web) dạng toàn màn hình; hội thoại giữ trong state của tab. */
export default function TroLyScreen() {
  const { user } = useAuth();
  if (user?.aiAgentEnabled === false) {
    return <Screen><EmptyState icon="lock-closed-outline" title="Tài khoản của bạn đã bị khóa trợ lý AI." /></Screen>;
  }
  return <ChatPanel />;
}

function ChatPanel() {
  const { user } = useAuth();
  const vaiTro = UU_TIEN.find(r => user?.roles.includes(r)) ?? 'RESIDENT';
  const headerHeight = useHeaderHeight();
  const [messages, setMessages] = useState<Msg[]>([]);
  const [conversationId, setConversationId] = useState<string | null>(null);
  const [sending, setSending] = useState(false);
  const [usage, setUsage] = useState<ChatUsage | null>(null);
  const [input, setInput] = useState('');
  const [showList, setShowList] = useState(false);
  const [list, setList] = useState<ConversationSummary[] | null>(null);
  const [listError, setListError] = useState<string | null>(null);
  /** Mỗi lần đổi cuộc trò chuyện tăng một nấc; phản hồi mang token cũ bị bỏ. */
  const token = useRef(0);
  const listRef = useRef<FlatList<Msg>>(null);

  const gui = async (noiDung: string) => {
    const text = noiDung.trim();
    if (!text || sending) return;
    const tok = ++token.current;
    setInput('');
    setShowList(false);
    const botKey = nextKey();
    setMessages(cur => [...cur, { key: nextKey(), from: 'user', text }, { key: botKey, from: 'bot', text: '', streaming: true }]);
    setSending(true);
    try {
      const r = await agentApi.chat(conversationId, text);
      if (tok !== token.current) return;
      setConversationId(r.conversationId);
      if (r.usage) setUsage(r.usage);
      setMessages(cur => cur.map(m => m.key === botKey
        ? { key: botKey, from: 'bot', text: r.reply, cards: r.cards, citations: r.citations, tools: r.toolsUsed, messageId: r.messageId ?? undefined }
        : m));
    } catch (e) {
      if (tok !== token.current) return;
      // Bỏ bong bóng chờ, chỉ hiện bong bóng lỗi.
      setMessages(cur => cur.filter(m => m.key !== botKey).concat({ key: nextKey(), from: 'system', text: loiAgent(e) }));
    } finally { if (tok === token.current) setSending(false); }
  };

  const moiMoi = () => { token.current++; setSending(false); setConversationId(null); setMessages([]); setShowList(false); };

  const moDanhSach = async () => {
    const mo = !showList;
    setShowList(mo);
    if (!mo) return;
    setListError(null);
    try { setList(await agentApi.conversations()); } catch (e) { setListError(loiAgent(e)); }
  };

  const moCuoc = async (id: string) => {
    const tok = ++token.current;
    setSending(false);
    setListError(null);
    try {
      const { messages: ms } = await agentApi.conversation(id);
      if (tok !== token.current) return;
      setConversationId(id);
      setMessages(ms.map((m): Msg => ({
        key: nextKey(),
        from: m.role === 'USER' ? 'user' : 'bot',
        text: m.content,
        cards: m.cards ?? undefined,
        docLai: true,
        messageId: m.role === 'ASSISTANT' && !m.kind ? m.id : undefined,
        feedback: m.feedback,
        feedbackComment: m.feedbackComment,
      })));
      setShowList(false);
    } catch (e) {
      if (tok !== token.current) return;
      setListError(loiAgent(e));
    }
  };

  const renderMsg = ({ item: m }: { item: Msg }) => (
    <View style={[s.msg, m.from === 'user' ? s.msgUser : s.msgBot]}>
      {m.streaming ? (
        <View style={[s.bubble, s.bubbleBot, s.status]} accessibilityRole="progressbar">
          <ActivityIndicator size="small" color={colors.textMuted} />
          <Text style={text.muted}>Trợ lý đang soạn…</Text>
        </View>
      ) : (
        <View style={[s.bubble, m.from === 'user' ? s.bubbleUser : m.from === 'system' ? s.bubbleSystem : s.bubbleBot]}>
          <RenderText text={m.text} style={{ color: m.from === 'user' ? '#fff' : m.from === 'system' ? colors.danger : colors.text, fontSize: 15 }} />
        </View>
      )}
      {m.cards?.map(c => <ActionCardView key={c.actionId} card={c} docLai={m.docLai} />)}
      {!!m.citations?.length && m.citations.map((c, i) => <Text key={i} style={s.meta}>Theo: {c.headingPath}</Text>)}
      {!!m.tools?.length && <Text style={s.meta}>Đã tra: {m.tools.join(', ')}</Text>}
      {m.messageId && !m.streaming && <FeedbackButtons messageId={m.messageId} rating={m.feedback ?? null} comment={m.feedbackComment ?? null} />}
    </View>
  );

  return (
    <KeyboardAvoidingView style={s.root} behavior={Platform.OS === 'ios' ? 'padding' : undefined} keyboardVerticalOffset={headerHeight}>
      <View style={s.toolbar}>
        <Ionicons name="sparkles" size={16} color={colors.primary} />
        <Text style={[text.strong, { flex: 1 }]}>Trợ lý AI</Text>
        <Pressable onPress={moiMoi} disabled={sending} hitSlop={8} accessibilityLabel="Cuộc trò chuyện mới" style={{ opacity: sending ? 0.4 : 1 }}>
          <Ionicons name="add" size={24} color={colors.primary} />
        </Pressable>
        <Pressable onPress={() => void moDanhSach()} disabled={sending} hitSlop={8} accessibilityLabel="Lịch sử trò chuyện"
          accessibilityState={{ expanded: showList }} style={{ opacity: sending ? 0.4 : 1 }}>
          <Ionicons name={showList ? 'chatbubbles' : 'time-outline'} size={22} color={colors.primary} />
        </Pressable>
      </View>

      {showList ? (
        <FlatList
          style={s.flex}
          contentContainerStyle={s.listPad}
          data={list ?? []}
          keyExtractor={c => c.id}
          ListHeaderComponent={<View style={{ gap: space.sm }}>
            <Button icon="add" title="Cuộc trò chuyện mới" onPress={moiMoi} disabled={sending} />
            {listError && <Text style={{ color: colors.danger }}>{listError}</Text>}
            {list === null && !listError && <Text style={text.muted}>Đang tải…</Text>}
            {list?.length === 0 && <Text style={text.muted}>Chưa có cuộc trò chuyện nào.</Text>}
          </View>}
          renderItem={({ item: c }) => (
            <ListItem title={c.title || 'Cuộc trò chuyện'} subtitle={`${new Date(c.updatedAt).toLocaleString('vi-VN')} · ${c.messageCount} tin`}
              onPress={sending ? undefined : () => void moCuoc(c.id)} chevron />
          )}
        />
      ) : (
        <FlatList
          ref={listRef}
          style={s.flex}
          contentContainerStyle={s.listPad}
          data={messages}
          keyExtractor={m => m.key}
          renderItem={renderMsg}
          keyboardShouldPersistTaps="handled"
          // Tin mới luôn nằm cuối khung.
          onContentSizeChange={() => listRef.current?.scrollToEnd({ animated: true })}
          ListEmptyComponent={
            <View style={s.empty}>
              <Text style={[text.body, { textAlign: 'center' }]}>Xin chào! Hỏi tôi về dữ liệu của bạn hoặc nội quy tòa nhà.</Text>
              <Text style={[text.muted, { textAlign: 'center' }]}>Hỏi về hóa đơn, khách, yêu cầu dịch vụ hoặc nội quy tòa nhà. Thao tác ghi dữ liệu luôn cần bạn xác nhận.</Text>
              {GOI_Y[vaiTro].map(g => (
                <Pressable key={g} style={s.chip} onPress={() => void gui(g)}><Text style={s.chipText}>{g}</Text></Pressable>
              ))}
            </View>
          }
        />
      )}

      <View style={s.form}>
        <View style={s.inputRow}>
          <TextInput
            accessibilityLabel="Tin nhắn cho trợ lý"
            style={s.input}
            multiline
            maxLength={MAX_CHAR}
            value={input}
            onChangeText={setInput}
            placeholder="Nhập câu hỏi…"
            placeholderTextColor={colors.textMuted}
          />
          <Pressable onPress={() => void gui(input)} disabled={sending || !input.trim()} accessibilityLabel="Gửi tin nhắn"
            style={[s.send, (sending || !input.trim()) && { opacity: 0.4 }]}>
            <Ionicons name="send" size={18} color="#fff" />
          </Pressable>
        </View>
        <View style={s.foot}>
          <Text style={s.meta}>{usage ? `Hôm nay: ${usage.messagesToday}/${usage.messageLimit} lượt` : ''}</Text>
          <Text style={s.meta}>{input.length}/{MAX_CHAR}</Text>
        </View>
      </View>
    </KeyboardAvoidingView>
  );
}

const s = StyleSheet.create({
  root: { flex: 1, backgroundColor: colors.bg },
  flex: { flex: 1 },
  toolbar: { flexDirection: 'row', alignItems: 'center', gap: space.md, paddingHorizontal: space.lg, paddingVertical: space.sm, backgroundColor: colors.surface, borderBottomWidth: 1, borderBottomColor: colors.border },
  listPad: { padding: space.lg, gap: space.md, flexGrow: 1 },
  empty: { flex: 1, justifyContent: 'center', alignItems: 'center', gap: space.sm, paddingVertical: space.xl },
  chip: { borderWidth: 1, borderColor: colors.primary, backgroundColor: colors.primaryLight, borderRadius: 999, paddingHorizontal: space.md, paddingVertical: space.sm },
  chipText: { color: colors.primary, fontWeight: '600' },
  msg: { maxWidth: '88%', gap: 4 },
  msgUser: { alignSelf: 'flex-end', alignItems: 'flex-end' },
  msgBot: { alignSelf: 'flex-start' },
  bubble: { borderRadius: radius.lg, paddingHorizontal: space.md, paddingVertical: 10 },
  bubbleUser: { backgroundColor: colors.primary },
  bubbleBot: { backgroundColor: colors.surface, borderWidth: 1, borderColor: colors.border },
  bubbleSystem: { backgroundColor: colors.dangerLight, borderWidth: 1, borderColor: colors.danger },
  status: { flexDirection: 'row', alignItems: 'center', gap: space.sm },
  meta: { fontSize: 12, color: colors.textMuted },
  form: { backgroundColor: colors.surface, borderTopWidth: 1, borderTopColor: colors.border, paddingHorizontal: space.md, paddingTop: space.sm, paddingBottom: space.xs, gap: 2 },
  inputRow: { flexDirection: 'row', alignItems: 'flex-end', gap: space.sm },
  input: { flex: 1, minHeight: 42, maxHeight: 120, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, paddingTop: 10, paddingBottom: 10, fontSize: 15, color: colors.text, backgroundColor: colors.bg },
  send: { width: 42, height: 42, borderRadius: 21, backgroundColor: colors.primary, alignItems: 'center', justifyContent: 'center' },
  foot: { flexDirection: 'row', justifyContent: 'space-between' },
});
