import { useEffect, useState } from 'react';
import { Text, View } from 'react-native';
import { usersApi, type Account } from '../../api/users';
import { agentAdminApi, type AiUsage } from '../../api/agentAdmin';
import { Alert, Button, Field, HopThoai, LoadingState, colors, text, toast } from '../../ui';
import { doiLoi } from './accountUtils';

/** Rỗng = null (theo vai trò); ngược lại phải là số nguyên ≥ 1. undefined = không hợp lệ. */
function docSo(v: string): number | null | undefined {
  const t = v.trim();
  if (t === '') return null;
  return /^\d+$/.test(t) && Number(t) >= 1 && Number(t) <= TOI_DA && Number.isSafeInteger(Number(t)) ? Number(t) : undefined;
}

const TOI_DA = 1_000_000_000;
const LOI_SO = 'Nhập số nguyên từ 1 đến 1.000.000.000, hoặc để trống.';
const NGUON: Record<AiUsage['limitSource'], string> = { ROLE: 'theo vai trò', ACCOUNT: 'riêng tài khoản' };

export function AiQuotaModal({ account, onClose, onSaved }: {
  account: Account;
  onClose: () => void;
  onSaved: (updated: Account) => void;
}) {
  const [usage, setUsage] = useState<AiUsage | null>(null);
  const [loading, setLoading] = useState(true);
  const [loiTai, setLoiTai] = useState('');
  const [msg, setMsg] = useState(account.aiDailyMessageLimit != null ? String(account.aiDailyMessageLimit) : '');
  const [tok, setTok] = useState(account.aiDailyTokenLimit != null ? String(account.aiDailyTokenLimit) : '');
  const [saving, setSaving] = useState(false);
  const [loiLuu, setLoiLuu] = useState('');

  useEffect(() => {
    let huy = false;
    agentAdminApi.usage(account.id)
      .then(u => { if (!huy) setUsage(u); })
      .catch(err => { if (!huy) setLoiTai(doiLoi(err)); })
      .finally(() => { if (!huy) setLoading(false); });
    return () => { huy = true; };
  }, [account.id]);

  const msgVal = docSo(msg);
  const tokVal = docSo(tok);
  const hopLe = msgVal !== undefined && tokVal !== undefined;
  // Placeholder = số hiệu lực khi trường đó KHÔNG bị ghi đè (lúc đó usage trả đúng mặc định của vai trò).
  const phMsg = usage && account.aiDailyMessageLimit == null ? String(usage.messageLimit) : 'Theo vai trò';
  const phTok = usage && account.aiDailyTokenLimit == null ? String(usage.tokenLimit) : 'Theo vai trò';

  const luu = async () => {
    if (!hopLe) return;
    setSaving(true);
    setLoiLuu('');
    try {
      const sau = await usersApi.setAiQuota(account.id, { aiDailyMessageLimit: msgVal, aiDailyTokenLimit: tokVal });
      onSaved(sau);
      toast('Đã lưu hạn mức trợ lý AI.');
      onClose();
    } catch (err) {
      setLoiLuu(doiLoi(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <HopThoai title={`Hạn mức AI — ${account.fullName || account.username}`} onClose={onClose}
      footer={<>
        <Button title="Đóng" variant="secondary" onPress={onClose} style={{ flex: 1 }} />
        <Button title={saving ? 'Đang lưu...' : 'Lưu'} icon="save-outline" loading={saving} disabled={!hopLe}
          onPress={() => void luu()} style={{ flex: 1 }} />
      </>}>
      <View style={{ gap: 4 }}>
        <Text style={{ fontSize: 12, fontWeight: '700', color: colors.textSecondary, textTransform: 'uppercase' }}>Mức dùng hôm nay</Text>
        {loading ? <LoadingState />
          : loiTai ? <Alert tone="danger" title="Không tải được mức dùng">{loiTai}</Alert>
          : usage && (
            <>
              <Text style={text.body}>Tin nhắn: <Text style={text.strong}>{usage.messagesToday}/{usage.messageLimit}</Text></Text>
              <Text style={text.body}>Token: <Text style={text.strong}>{usage.tokensToday}/{usage.tokenLimit}</Text></Text>
              <Text style={text.muted}>Hạn mức hiện áp dụng: {NGUON[usage.limitSource]}.</Text>
            </>
          )}
      </View>

      <Field label="Số tin mỗi ngày" keyboardType="number-pad" value={msg} placeholder={phMsg} onChangeText={setMsg}
        error={msgVal === undefined ? LOI_SO : undefined} hint="Để trống = theo vai trò." />
      <Field label="Số token mỗi ngày" keyboardType="number-pad" value={tok} placeholder={phTok} onChangeText={setTok}
        error={tokVal === undefined ? LOI_SO : undefined} hint="Để trống = theo vai trò." />

      {loiLuu ? <Alert tone="danger">{loiLuu}</Alert> : null}
    </HopThoai>
  );
}
