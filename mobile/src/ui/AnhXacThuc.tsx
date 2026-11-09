import { useState } from 'react';
import { Image, type ImageStyle, type StyleProp } from 'react-native';
import { API_URL } from '../api/client';
import { tokens } from '../api/tokens';

const ORIGIN = /^[a-z][a-z0-9+.-]*:\/\/[^/?#]+/i;
const apiOrigin = ORIGIN.exec(API_URL)?.[0].toLowerCase() ?? '';

/**
 * Thay `AuthenticatedImage` của web: ảnh cùng origin API được tải kèm Bearer token; URL
 * tương đối ghép với API_URL; URL khác origin (ảnh ngoài hệ thống) không gắn token.
 * Lỗi tải thì không hiện gì (như mặc định của web).
 */
export function AnhXacThuc({ src, style }: { src: string; style?: StyleProp<ImageStyle> }) {
  const [failed, setFailed] = useState(false);
  if (!src || failed) return null;
  if (src.startsWith('data:')) return <Image source={{ uri: src }} style={style} onError={() => setFailed(true)} />;

  const origin = ORIGIN.exec(src)?.[0].toLowerCase();
  const uri = origin ? src : `${API_URL}${src.startsWith('/') ? '' : '/'}${src}`;
  const token = tokens.access();
  const ganToken = (!origin || origin === apiOrigin) && token;
  return <Image
    source={{ uri, headers: ganToken ? { Authorization: `Bearer ${token}` } : undefined }}
    style={style}
    onError={() => setFailed(true)}
  />;
}
