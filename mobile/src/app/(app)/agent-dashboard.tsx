import { useEffect, useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';
import { router, type Href } from 'expo-router';
import Svg, { G, Line, Rect, Text as SvgText } from 'react-native-svg';
import {
  agentAdminApi, type AgentStats, type QuotaDefaults, type QuotaGroup, type QuotaValues,
} from '../../api/agentAdmin';
import { loiAgent } from '../../api/agent';
import { Alert, Badge, Button, EmptyState, Field, InfoRow, LoadingState, Panel, Screen, colors, confirm, space, text, toast } from '../../ui';
import { StatCard, StatGrid } from '../../features/quan-tri/StatCard';
import { isDateText } from '../../features/quan-tri/ngayGio';

const MAX_QUOTA = 1_000_000_000;
const NHOM: { key: QuotaGroup; label: string }[] = [{ key: 'RESIDENT', label: 'Cư dân' }, { key: 'STAFF', label: 'Nhân viên' }];
const O_SO: { key: keyof QuotaValues; label: string }[] = [
  { key: 'per5Min', label: 'Lượt / 5 phút' }, { key: 'dailyMessages', label: 'Tin / ngày' }, { key: 'dailyTokens', label: 'Token / ngày' },
];
const VAI_TRO: Record<string, string> = { ADMIN: 'Quản trị', MANAGER: 'Quản lý', SECURITY: 'Bảo vệ', RESIDENT: 'Cư dân' };

const so = (n: number) => n.toLocaleString('vi-VN');
const pct = (a: number, b: number) => (b > 0 ? `${(a / b * 100).toLocaleString('vi-VN', { maximumFractionDigits: 1 })}%` : '0%');
const thoiGian = (iso: string) =>
  new Date(iso).toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' });
const ngayVN = (d: Date) => new Date(d.getTime() + 7 * 3600_000).toISOString().slice(0, 10);
const lui = (n: number) => ngayVN(new Date(Date.now() - n * 86_400_000));

/** Biểu đồ cột lượt hỏi theo ngày, vẽ bằng SVG; phần từ chối chồng màu cảnh báo. */
function BieuDoNgay({ data }: { data: AgentStats['byDay'] }) {
  const W = 360, H = 180, PAD_B = 24, PAD_T = 14;
  const max = Math.max(1, ...data.map(d => d.turns));
  const slot = W / Math.max(1, data.length);
  const bw = Math.max(2, Math.min(28, slot * 0.7));
  const cao = (v: number) => (v / max) * (H - PAD_B - PAD_T);
  const buoc = Math.ceil(data.length / 7);
  const tong = data.reduce((a, d) => a + d.turns, 0);
  return (
    <Svg viewBox={`0 0 ${W} ${H}`} width="100%" height={H} accessibilityLabel={`Số lượt hỏi trợ lý AI theo ngày. Tổng ${tong} lượt trong ${data.length} ngày.`}>
      <Line x1={0} x2={W} y1={H - PAD_B} y2={H - PAD_B} stroke={colors.border} />
      {data.map((d, i) => {
        const x = i * slot + (slot - bw) / 2;
        const h = cao(d.turns), hr = Math.min(h, cao(d.refused));
        return (
          <G key={d.date}>
            <Rect x={x} y={H - PAD_B - h} width={bw} height={Math.max(h, d.turns ? 1 : 0)} rx={2} fill={colors.primary} />
            {hr > 0 && <Rect x={x} y={H - PAD_B - hr} width={bw} height={hr} fill="#d97706" />}
            {d.turns > 0 && data.length <= 31 && <SvgText x={x + bw / 2} y={H - PAD_B - h - 3} textAnchor="middle" fontSize={9} fill={colors.textSecondary}>{d.turns}</SvgText>}
            {i % buoc === 0 && <SvgText x={x + bw / 2} y={H - 8} textAnchor="middle" fontSize={9} fill={colors.textMuted}>{`${d.date.slice(8)}/${d.date.slice(5, 7)}`}</SvgText>}
          </G>
        );
      })}
    </Svg>
  );
}

type Form = Record<QuotaGroup, Record<keyof QuotaValues, string>>;
const toForm = (q: QuotaDefaults): Form => Object.fromEntries(NHOM.map(g => [g.key, {
  per5Min: String(q[g.key].per5Min), dailyMessages: String(q[g.key].dailyMessages), dailyTokens: String(q[g.key].dailyTokens),
}])) as Form;
const hopLe = (v: string) => /^\d+$/.test(v) && Number(v) >= 1 && Number(v) <= MAX_QUOTA;

function HanMucMacDinh() {
  const [q, setQ] = useState<QuotaDefaults | null>(null);
  const [form, setForm] = useState<Form | null>(null);
  const [loi, setLoi] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let huy = false;
    agentAdminApi.quotaDefaults()
      .then(r => { if (!huy) { setQ(r); setForm(toForm(r)); } })
      .catch((e: unknown) => { if (!huy) setLoi(loiAgent(e)); });
    return () => { huy = true; };
  }, []);

  const doi = (g: QuotaGroup) => !!q && !!form && O_SO.some(o => form[g][o.key] !== String(q[g][o.key]));
  const nhomDoi = NHOM.filter(g => doi(g.key));
  const sai = form ? NHOM.some(g => O_SO.some(o => !hopLe(form[g.key][o.key]))) : false;

  const luu = async () => {
    if (!form || sai || nhomDoi.length === 0) return;
    if (!(await confirm({ title: 'Lưu hạn mức mặc định?', message: 'Áp dụng cho mọi tài khoản chưa có hạn mức riêng (có hiệu lực trong vòng vài chục giây).', confirmText: 'Lưu' }))) return;
    setSaving(true);
    try {
      const body = Object.fromEntries(nhomDoi.map(g => [g.key, {
        per5Min: Number(form[g.key].per5Min), dailyMessages: Number(form[g.key].dailyMessages), dailyTokens: Number(form[g.key].dailyTokens),
      }])) as Partial<Record<QuotaGroup, QuotaValues>>;
      const r = await agentAdminApi.saveQuotaDefaults(body);
      setQ(r); setForm(toForm(r));
      toast('Đã lưu hạn mức mặc định');
    } catch (e) { toast(loiAgent(e), 'Lỗi'); }
    finally { setSaving(false); }
  };

  return (
    <Panel title="Hạn mức mặc định">
      {loi ? <Alert tone="danger">{loi}</Alert> : null}
      {!form && !loi && <LoadingState />}
      {form && q && NHOM.map(g => (
        <View key={g.key} style={{ gap: space.sm }}>
          <View style={s.wrap}>
            <Text style={text.strong}>{g.label}</Text>
            <Badge tone={q[g.key].source === 'DB' ? 'primary' : 'neutral'}>{q[g.key].source === 'DB' ? 'Đã chỉnh' : 'Cấu hình'}</Badge>
            {q[g.key].updatedBy && <Text style={text.muted}>Sửa bởi {q[g.key].updatedBy}{q[g.key].updatedAt && ` lúc ${thoiGian(q[g.key].updatedAt!)}`}</Text>}
          </View>
          {O_SO.map(o => {
            const v = form[g.key][o.key];
            return (
              <Field key={o.key} label={o.label} keyboardType="number-pad" value={v}
                error={hopLe(v) ? undefined : `Số nguyên từ 1 đến ${so(MAX_QUOTA)}`}
                onChangeText={t => setForm(f => f && ({ ...f, [g.key]: { ...f[g.key], [o.key]: t.trim() } }))} />
            );
          })}
        </View>
      ))}
      {form && <>
        <Text style={text.muted}>Giá trị từ 1 đến {so(MAX_QUOTA)}. Hạn mức riêng của từng tài khoản (nếu có) vẫn được ưu tiên.</Text>
        <Button title={saving ? 'Đang lưu…' : 'Lưu'} icon="save-outline" onPress={() => void luu()} disabled={sai || saving || nhomDoi.length === 0} />
      </>}
    </Panel>
  );
}

/** Thống kê dùng trợ lý AI + hạn mức mặc định (ADMIN). */
export default function AgentDashboardScreen() {
  const [from, setFrom] = useState(lui(6));
  const [to, setTo] = useState(lui(0));
  const [data, setData] = useState<AgentStats | null>(null);
  const [loading, setLoading] = useState(true);
  const [loi, setLoi] = useState('');
  const [lanTai, setLanTai] = useState(0);

  // Ô ngày gõ tay: sai dạng coi như rỗng (khoảng không hợp lệ).
  const fromOk = isDateText(from) ? from : '';
  const toOk = isDateText(to) ? to : '';
  const soNgay = fromOk && toOk ? Math.round((Date.parse(toOk) - Date.parse(fromOk)) / 86_400_000) + 1 : 0;
  const khoangSai = !fromOk || !toOk || fromOk > toOk || soNgay > 92;

  useEffect(() => {
    if (khoangSai) return;
    let huy = false;
    setLoading(true);
    setLoi('');
    agentAdminApi.stats(fromOk, toOk)
      .then(d => { if (!huy) setData(d); })
      .catch((e: unknown) => { if (!huy) setLoi(loiAgent(e)); })
      .finally(() => { if (!huy) setLoading(false); });
    return () => { huy = true; };
  }, [fromOk, toOk, lanTai, khoangSai]);

  const fb = data ? data.feedback.up + data.feedback.down : 0;

  return (
    <Screen onRefresh={khoangSai ? undefined : () => setLanTai(n => n + 1)} refreshing={false}>
      <Text style={text.muted}>Mức dùng, chất lượng trả lời và hạn mức mặc định</Text>
      <View style={{ flexDirection: 'row', gap: space.sm }}>
        <View style={{ flex: 1 }}><Field label="Từ ngày" value={from} onChangeText={setFrom} placeholder="YYYY-MM-DD" autoCapitalize="none" /></View>
        <View style={{ flex: 1 }}><Field label="Đến ngày" value={to} onChangeText={setTo} placeholder="YYYY-MM-DD" autoCapitalize="none" /></View>
      </View>

      {khoangSai && <Alert tone="warning">{!fromOk || !toOk || fromOk > toOk ? 'Khoảng ngày không hợp lệ: ngày bắt đầu phải trước hoặc bằng ngày kết thúc.' : 'Khoảng ngày quá dài: tối đa 92 ngày.'}</Alert>}
      {loi ? <Alert tone="danger" title="Không tải được thống kê" action={<Button title="Thử lại" variant="secondary" onPress={() => setLanTai(n => n + 1)} />}>{loi}</Alert> : null}
      {loading && !data && !khoangSai && <LoadingState />}

      {data && <>
        <StatGrid>
          <StatCard label="Lượt trả lời" value={so(data.turns)} hint={`${so(data.conversations)} hội thoại`} />
          <StatCard label="Người dùng" value={so(data.users)} />
          <StatCard label="Token (vào / ra)" value={so(data.tokensIn + data.tokensOut)} hint={`${so(data.tokensIn)} / ${so(data.tokensOut)}`} />
          <StatCard label="Độ trễ trung bình" value={`${so(Math.round(data.avgLatencyMs))} ms`} tone="warning" />
          <StatCard label="Tỷ lệ từ chối" value={pct(data.refused.total, data.turns)}
            hint={`${data.refused.total} (ngoài lề ${data.refused.NGOAI_LE}, vượt quyền ${data.refused.VUOT_QUYEN}, spam ${data.refused.SPAM})`} tone="danger" />
          <StatCard label="Đánh giá" value={`👍 ${data.feedback.up}   👎 ${data.feedback.down}`}
            hint={fb ? `${pct(data.feedback.up, fb)} hài lòng` : 'Chưa có đánh giá'} tone="success" />
        </StatGrid>

        <Panel title="Lượt hỏi theo ngày">
          <BieuDoNgay data={data.byDay} />
          <Text style={text.muted}>Cột xanh: lượt trả lời; phần cam: bị từ chối.</Text>
        </Panel>

        <Panel title="Theo vai trò">
          {data.byRole.length ? data.byRole.map(r => (
            <InfoRow key={r.role} label={VAI_TRO[r.role] ?? r.role} value={`${so(r.turns)} lượt · ${so(r.users)} người dùng`} />
          )) : <EmptyState title="Chưa có dữ liệu" />}
        </Panel>

        <Panel title="Công cụ đã gọi">
          {data.tools.length ? data.tools.map(t => (
            <View key={t.name} style={s.tool}>
              <Text style={[text.strong, { fontSize: 13 }]}>{t.name}</Text>
              <View style={s.wrap}>
                <Text style={text.muted}>{so(t.calls)} lượt gọi · TB {so(Math.round(t.avgMs))} ms · Lỗi</Text>
                {t.errors > 0 ? <Badge tone="danger">{pct(t.errors, t.calls)}</Badge> : <Text style={text.muted}>0%</Text>}
              </View>
            </View>
          )) : <EmptyState title="Chưa có công cụ nào được gọi" />}
        </Panel>

        <Panel title="Đánh giá 👎 gần đây" icon="thumbs-down-outline">
          {data.recentDown.length === 0 && <EmptyState title="Không có đánh giá chưa tốt trong khoảng này" />}
          {data.recentDown.map(r => (
            <View key={r.messageId} style={s.down}>
              <View style={s.wrap}>
                <Text style={[text.strong, { fontSize: 13 }]}>{r.username}</Text>
                <Text style={text.muted}>{thoiGian(r.at)}</Text>
              </View>
              <Text style={text.body}><Text style={{ fontWeight: '700' }}>Hỏi:</Text> {r.question}</Text>
              <Text style={{ fontSize: 15, color: colors.textSecondary }}><Text style={{ fontWeight: '700' }}>Trả lời:</Text> {r.answer}</Text>
              {r.comment && <Text style={{ fontSize: 14, color: colors.danger }}>Lý do: {r.comment}</Text>}
              <Button title="Mở hội thoại" variant="ghost" icon="chatbox-outline"
                onPress={() => router.push(`/agent-history?open=${encodeURIComponent(r.conversationId)}` as Href)} />
            </View>
          ))}
        </Panel>
      </>}

      <HanMucMacDinh />
    </Screen>
  );
}

const s = StyleSheet.create({
  wrap: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 6 },
  tool: { gap: 2, paddingVertical: 6, borderBottomWidth: 1, borderBottomColor: colors.border },
  down: { borderWidth: 1, borderColor: colors.border, borderRadius: 10, padding: space.md, gap: 4 },
});
