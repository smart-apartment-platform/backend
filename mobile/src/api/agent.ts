import { ApiError, apiFetch, apiFetchStream } from './client';

/** Lời nhắn hiển thị khi lỗi từ trợ lý; detail rỗng (504/502 không phải problem+json) thì dùng câu mặc định. */
export const loiAgent = (e: unknown) =>
  e instanceof ApiError ? (e.detail || 'Trợ lý tạm thời không phản hồi, bạn thử lại sau.') : 'Không kết nối được trợ lý.';

export interface ActionCard { actionId: string; tieuDe: string; dongMoTa: string[]; hetHanLuc: string }
export interface Citation { headingPath: string; score: number }
export interface ChatUsage { messagesToday: number; messageLimit: number; tokensToday: number; tokenLimit: number }
export interface ChatReply {
  conversationId: string; reply: string; cards: ActionCard[]; citations: Citation[]; toolsUsed: string[]; refused: boolean;
  usage?: ChatUsage | null; messageId?: string | null;
}
export interface ConversationSummary {
  id: string; userId?: string; username?: string; roles?: string[];
  title: string; createdAt?: string; updatedAt: string; messageCount: number; refusedCount: number;
}
export interface ConversationMessage {
  id: string; conversationId?: string; at: string; role: 'USER' | 'ASSISTANT'; content: string; kind?: string | null;
  toolCalls?: unknown; cards?: ActionCard[] | null; refused?: boolean | string | null;
  feedback?: Rating | null; feedbackComment?: string | null;
}
export type Rating = 'UP' | 'DOWN';
export interface ActionResult { ok: boolean; message: string; data?: unknown }

export interface StreamHandlers {
  onStart?: (conversationId: string) => void;
  onTool?: (name: string, label: string) => void;
  onDelta?: (text: string) => void;
}

/** Tách luồng SSE: gom `event:`/`data:` theo dòng, phát khi gặp dòng trống; chịu được chunk cắt giữa dòng. */
export async function readSse(body: ReadableStream<Uint8Array>, onEvent: (event: string, data: string) => void) {
  const reader = body.getReader();
  const dec = new TextDecoder();
  let buf = '';
  let event = 'message';
  let data: string[] = [];
  const dong = (line: string) => {
    if (line === '') {
      if (data.length) onEvent(event, data.join('\n'));
      event = 'message'; data = [];
    } else if (line.startsWith(':')) { /* comment / keep-alive */ }
    else if (line.startsWith('event:')) event = line.slice(6).trim();
    else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''));
  };
  for (;;) {
    const { done, value } = await reader.read();
    buf += dec.decode(value, { stream: !done });
    let i: number;
    while ((i = buf.search(/\r\n|\n|\r/)) >= 0) {
      const nl = buf[i] === '\r' && buf[i + 1] === '\n' ? 2 : 1;
      // '\r' đứng cuối buffer có thể là nửa của '\r\n' — chờ chunk sau.
      if (buf[i] === '\r' && i === buf.length - 1 && !done) break;
      dong(buf.slice(0, i));
      buf = buf.slice(i + nl);
    }
    if (done) { if (buf) dong(buf); dong(''); return; }
  }
}

export const streamSupported = () => typeof ReadableStream !== 'undefined' && typeof TextDecoder !== 'undefined';

export const agentApi = {
  /**
   * Chat dạng stream. Trả `ChatReply` từ sự kiện `done`; sự kiện `error` hoặc luồng đứt trước `done` → ném.
   * Trình duyệt không hỗ trợ ReadableStream → rơi về `chat`.
   */
  chatStream: async (conversationId: string | null, message: string, h: StreamHandlers, signal?: AbortSignal): Promise<ChatReply> => {
    const res = streamSupported() ? await apiFetchStream('/agent/chat/stream', { conversationId, message }, signal) : null;
    if (!res?.body) return agentApi.chat(conversationId, message);
    let reply: ChatReply | null = null;
    let err: ApiError | null = null;
    await readSse(res.body, (ev, raw) => {
      let d: any; // eslint-disable-line @typescript-eslint/no-explicit-any
      try { d = JSON.parse(raw); } catch { return; }
      if (ev === 'start') h.onStart?.(d.conversationId);
      else if (ev === 'tool') h.onTool?.(d.name, d.label);
      else if (ev === 'delta') h.onDelta?.(d.text ?? '');
      else if (ev === 'done') reply = d as ChatReply;
      else if (ev === 'error') err = new ApiError(d.status ?? 503, d.detail ?? '');
    });
    if (err) throw err;
    if (!reply) throw new ApiError(503, '');
    return reply;
  },
  feedback: (messageId: string, rating: Rating | null, comment?: string) =>
    apiFetch<void>(`/agent/messages/${messageId}/feedback`, { method: 'POST', body: rating ? { rating, comment: comment || undefined } : { rating: null } }),
  chat: (conversationId: string | null, message: string) =>
    apiFetch<ChatReply>('/agent/chat', { method: 'POST', body: { conversationId, message } }),
  confirm: (id: string) => apiFetch<ActionResult>(`/agent/actions/${id}/confirm`, { method: 'POST' }),
  cancel: (id: string) => apiFetch<void>(`/agent/actions/${id}/cancel`, { method: 'POST' }),
  conversations: () => apiFetch<ConversationSummary[]>('/agent/conversations'),
  conversation: (id: string) =>
    apiFetch<{ conversation: ConversationSummary; messages: ConversationMessage[] }>(`/agent/conversations/${id}`),
};
