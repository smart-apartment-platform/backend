import { useState } from 'react';
import { Text, View } from 'react-native';
import { ChonMot, Field, text } from '../../ui';

const TOI_DA = 30;

/**
 * Thay `<select>` danh sách dài của web (căn hộ, cư dân): ô lọc + chip chọn một. Chỉ hiện
 * tối đa 30 chip; mục đang chọn luôn được giữ trong danh sách.
 */
export function ChonCoTim({ label, value, options, onChange, hint }: {
  label: string; value: string; options: { value: string; label: string }[];
  onChange: (v: string) => void; hint?: string;
}) {
  const [loc, setLoc] = useState('');
  const q = loc.trim().toLowerCase();
  const khop = options.filter(o => !q || o.label.toLowerCase().includes(q) || o.value === value);
  const hien = khop.slice(0, TOI_DA);
  const dangChon = khop.find(o => o.value === value);
  if (dangChon && !hien.includes(dangChon)) hien.push(dangChon);

  return (
    <View style={{ gap: 6 }}>
      <Field label={label} value={loc} onChangeText={setLoc} placeholder="Gõ để lọc…" hint={hint} />
      <ChonMot label="" value={value} options={hien} onChange={onChange} />
      {khop.length > TOI_DA && <Text style={text.muted}>Còn {khop.length - TOI_DA} mục — gõ để lọc thêm.</Text>}
    </View>
  );
}
