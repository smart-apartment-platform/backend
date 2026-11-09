import { Fragment, type ReactNode } from 'react';
import { Text, type StyleProp, type TextStyle } from 'react-native';

/** **đậm**, dòng bắt đầu "- " thành gạch đầu dòng, xuống dòng giữ nguyên. */
export function RenderText({ text, style }: { text: string; style?: StyleProp<TextStyle> }) {
  const lines = text.split('\n');
  const out: ReactNode[] = [];
  lines.forEach((l, i) => {
    const laDanhSach = /^\s*[-*]\s+/.test(l);
    const noiDung = laDanhSach ? l.replace(/^\s*[-*]\s+/, '') : l;
    out.push(<Fragment key={i}>{laDanhSach ? '• ' : ''}{inline(noiDung)}{i < lines.length - 1 ? '\n' : ''}</Fragment>);
  });
  return <Text style={style}>{out}</Text>;
}

function inline(s: string) {
  return s.split(/(\*\*[^*]+\*\*)/g).map((p, i) => p.startsWith('**') && p.endsWith('**') && p.length > 4
    ? <Text key={i} style={{ fontWeight: '700' }}>{p.slice(2, -2)}</Text>
    : <Fragment key={i}>{p}</Fragment>);
}
