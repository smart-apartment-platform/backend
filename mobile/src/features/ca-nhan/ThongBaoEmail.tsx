import { useEffect, useState } from 'react';
import { Switch, Text, View } from 'react-native';
import { ApiError } from '../../api/client';
import { Alert, Button, LoadingState, Panel, colors, text, toast } from '../../ui';
import { notificationSettingsApi } from './notificationSettings';

/** Công tắc "Nhận thông báo qua email" ở hồ sơ cư dân (ProfileEmailNotification web). `email` = email hiện có của hồ sơ. */
export function ThongBaoEmail({ email, onDoiEmail }: { email: string | null | undefined; onDoiEmail?: () => void }) {
  const [bat, setBat] = useState<boolean | null>(null);
  const [loi, setLoi] = useState('');
  const [dangLuu, setDangLuu] = useState(false);

  useEffect(() => {
    let huy = false;
    notificationSettingsApi.get()
      .then(s => { if (!huy) setBat(s.emailEnabled); })
      .catch((err: unknown) => { if (!huy) setLoi(err instanceof ApiError ? err.detail : 'Không tải được cài đặt thông báo.'); });
    return () => { huy = true; };
  }, []);

  const doi = async (giaTri: boolean) => {
    const truoc = bat;
    setBat(giaTri);
    setDangLuu(true);
    try {
      const s = await notificationSettingsApi.update({ emailEnabled: giaTri });
      // PUT có thể trả thân rỗng (204) — khi đó giữ giá trị vừa chọn.
      if (s) setBat(s.emailEnabled);
      toast(giaTri ? 'Đã bật nhận thông báo qua email.' : 'Đã tắt nhận thông báo qua email.');
    } catch (err) {
      setBat(truoc);
      toast(err instanceof ApiError ? err.detail : 'Không lưu được cài đặt.', 'Lỗi');
    } finally {
      setDangLuu(false);
    }
  };

  const coEmail = !!email?.trim();

  return (
    <Panel title="Thông báo qua email" icon="notifications-outline">
      {loi ? <Alert tone="danger">{loi}</Alert> : bat === null ? <LoadingState /> : (
        <View style={{ gap: 8 }}>
          <View style={{ flexDirection: 'row', alignItems: 'center', gap: 12 }}>
            <View style={{ flex: 1, gap: 2 }}>
              <Text style={text.strong}>Nhận thông báo qua email</Text>
              <Text style={text.muted}>
                Gửi bản sao thông báo của ban quản lý, hóa đơn và nhắc phí tới {coEmail ? <Text style={{ fontWeight: '700' }}>{email}</Text> : 'email của bạn'}. Thông báo khẩn cấp luôn được gửi.
              </Text>
            </View>
            <Switch value={bat} disabled={dangLuu} onValueChange={v => void doi(v)} trackColor={{ true: colors.primary }}
              accessibilityLabel="Nhận thông báo qua email" />
          </View>
          {bat && !coEmail && <Alert tone="warning">Hồ sơ chưa có email nên chưa gửi được thư. Thêm email để bắt đầu nhận.</Alert>}
          {onDoiEmail && <Button variant="secondary" icon="mail-outline" title={coEmail ? 'Đổi email nhận thông báo' : 'Thêm email'} onPress={onDoiEmail} />}
        </View>
      )}
    </Panel>
  );
}
