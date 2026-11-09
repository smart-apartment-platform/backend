import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { agentApi, loiAgent, type ActionCard } from '../../../api/agent';
import { Button, colors, radius, space } from '../../../ui';

/** `docLai`: thẻ nạp từ lịch sử — không còn nút, backend mới biết thẻ còn hiệu lực hay không. */
export function ActionCardView({ card, docLai = false }: { card: ActionCard; docLai?: boolean }) {
  const hetHan = new Date(card.hetHanLuc) < new Date();
  const [trangThai, setTrangThai] = useState<'cho' | 'dang' | 'xong'>(hetHan || docLai ? 'xong' : 'cho');
  const [ketQua, setKetQua] = useState<string | null>(
    docLai ? 'Thẻ từ cuộc trò chuyện cũ — nhắn lại nếu cần thực hiện' : hetHan ? 'Hết hạn, hãy nhắn lại.' : null);
  const [thatBai, setThatBai] = useState(false);

  const lam = async (xacNhan: boolean) => {
    setTrangThai('dang');
    try {
      if (xacNhan) {
        const r = await agentApi.confirm(card.actionId);
        setKetQua(r.message);
        setThatBai(!r.ok);
      } else { await agentApi.cancel(card.actionId); setKetQua('Đã hủy.'); }
    } catch (e) {
      setKetQua(loiAgent(e));
      setThatBai(true);
    } finally { setTrangThai('xong'); }
  };

  return (
    <View style={[s.card, trangThai === 'xong' && { opacity: 0.85 }]}>
      <Text style={s.title}>{card.tieuDe}</Text>
      {card.dongMoTa.map((d, i) => <Text key={i} style={s.line}>• {d}</Text>)}
      {ketQua ? <Text style={[s.result, thatBai && { color: colors.danger }]}>{ketQua}</Text> : (
        <View style={s.row}>
          <Button style={{ flex: 1 }} icon="checkmark-circle-outline" title="Xác nhận" disabled={trangThai !== 'cho'} onPress={() => void lam(true)} />
          <Button style={{ flex: 1 }} variant="secondary" icon="close-circle-outline" title="Hủy" disabled={trangThai !== 'cho'} onPress={() => void lam(false)} />
        </View>
      )}
    </View>
  );
}

const s = StyleSheet.create({
  card: { borderWidth: 1, borderColor: colors.primary, backgroundColor: colors.primaryLight, borderRadius: radius.md, padding: space.md, gap: 4, marginTop: space.sm },
  title: { fontWeight: '700', color: colors.text },
  line: { color: colors.textSecondary },
  result: { color: colors.success, fontWeight: '600', marginTop: 4 },
  row: { flexDirection: 'row', gap: space.sm, marginTop: space.sm },
});
