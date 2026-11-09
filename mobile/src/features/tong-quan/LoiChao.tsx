import { Text } from 'react-native';
import type { ResidentProfile } from '../../api/residents';
import { useAuth } from '../../auth/useAuth';
import { colors, text } from '../../ui';

/** Dòng "Xin chào … · Căn hộ …" thay cho subtitle của PageHeader web. */
export function LoiChao({ profile }: { profile: ResidentProfile | null }) {
  const { user } = useAuth();
  const displayName = profile?.fullName ?? user?.username ?? 'Cư dân';
  const apartment = profile?.apartmentCode ?? '—';
  return <Text style={text.muted}>Xin chào <Text style={{ fontWeight: '700', color: colors.primary }}>{displayName}</Text> · Căn hộ {apartment}</Text>;
}
