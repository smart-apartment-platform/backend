import { useEvent } from 'expo';
import { useVideoPlayer, VideoView } from 'expo-video';
import { ActivityIndicator, Text, View, type StyleProp, type ViewStyle } from 'react-native';
import { API_URL } from '../../api/client';
import { tokens } from '../../api/tokens';
import { colors, text } from '../../ui';

/**
 * Phát video kèm Bearer token: expo-video (SDK 58) cho gắn `headers` vào nguồn trên Android/iOS
 * nên không phải tải cả file về rồi tạo object URL như web. URL tương đối ghép với API_URL.
 */
export function AuthenticatedVideo({ src, style }: { src: string; style?: StyleProp<ViewStyle> }) {
  const uri = src.startsWith('/') ? `${API_URL}${src}` : src;
  const token = tokens.access();
  const player = useVideoPlayer({
    uri,
    headers: uri.startsWith(API_URL) && token ? { Authorization: `Bearer ${token}` } : undefined,
  });
  const { status } = useEvent(player, 'statusChange', { status: player.status });

  if (status === 'error') return <Text style={{ color: colors.danger }} accessibilityRole="alert">Không tải được video.</Text>;
  return (
    <View style={style}>
      <VideoView player={player} nativeControls contentFit="contain" style={{ flex: 1 }} />
      {status === 'loading' && (
        <View style={{ position: 'absolute', left: 0, right: 0, bottom: 4, alignItems: 'center' }}>
          <ActivityIndicator color="#fff" />
          <Text style={[text.muted, { color: '#fff' }]}>Đang tải video…</Text>
        </View>
      )}
    </View>
  );
}
