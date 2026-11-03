import { useState } from 'react';
import { Pressable, StyleSheet, TextInput, View } from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { agentApi, loiAgent, type Rating } from '../../../api/agent';
import { Button, colors, radius, space, toast } from '../../../ui';

const MAX_LY_DO = 500;

/** 👍/👎 dưới câu trả lời: bấm lại để bỏ; 👎 hỏi lý do (tùy chọn) rồi mới gửi. Cập nhật lạc quan, lỗi thì hoàn lại + báo. */
export function FeedbackButtons({ messageId, rating, comment }: { messageId: string; rating: Rating | null; comment: string | null }) {
  const [cur, setCur] = useState<Rating | null>(rating);
  const [hoiLyDo, setHoiLyDo] = useState(false);
  const [lyDo, setLyDo] = useState(comment ?? '');
  const [busy, setBusy] = useState(false);

  const gui = async (next: Rating | null, ghiChu?: string) => {
    const truoc = cur;
    setCur(next);
    setHoiLyDo(false);
    setBusy(true);
    try { await agentApi.feedback(messageId, next, ghiChu); }
    catch (e) { setCur(truoc); toast(loiAgent(e), 'Lỗi'); }
    finally { setBusy(false); }
  };

  const bamUp = () => { if (!busy) void gui(cur === 'UP' ? null : 'UP'); };
  const bamDown = () => {
    if (busy) return;
    if (cur === 'DOWN') { setHoiLyDo(false); void gui(null); } else setHoiLyDo(v => !v);
  };

  return (
    <View style={{ gap: space.sm, marginTop: 4 }}>
      <View style={s.row}>
        <Pressable onPress={bamUp} hitSlop={6} accessibilityLabel="Câu trả lời hữu ích" accessibilityState={{ selected: cur === 'UP' }}>
          <Ionicons name={cur === 'UP' ? 'thumbs-up' : 'thumbs-up-outline'} size={18} color={cur === 'UP' ? colors.primary : colors.textMuted} />
        </Pressable>
        <Pressable onPress={bamDown} hitSlop={6} accessibilityLabel="Câu trả lời chưa tốt" accessibilityState={{ selected: cur === 'DOWN' }}>
          <Ionicons name={cur === 'DOWN' ? 'thumbs-down' : 'thumbs-down-outline'} size={18} color={cur === 'DOWN' ? colors.danger : colors.textMuted} />
        </Pressable>
      </View>
      {hoiLyDo && (
        <View style={s.row}>
          <TextInput style={s.input} maxLength={MAX_LY_DO} value={lyDo} onChangeText={setLyDo} placeholder="Lý do (không bắt buộc)"
            placeholderTextColor={colors.textMuted} accessibilityLabel="Lý do chưa hài lòng" autoFocus />
          <Button title="Gửi" disabled={busy} onPress={() => void gui('DOWN', lyDo.trim())} />
        </View>
      )}
    </View>
  );
}

const s = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: space.md },
  input: { flex: 1, minHeight: 40, borderWidth: 1, borderColor: colors.border, borderRadius: radius.md, paddingHorizontal: space.md, color: colors.text, backgroundColor: colors.surface },
});
