// Kho tri thức cho trợ lý AI (RAG): nạp nội quy mẫu nếu kho đang trống — mỗi lần nạp tốn hạn mức embedding.
import { readFile } from 'node:fs/promises';
import { log } from './lib.mjs';

export async function seed(admin) {
  const kho = await admin.get('/agent/admin/knowledge');
  if (kho.current?.length) return;
  const form = new FormData();
  form.append('file', new Blob([await readFile(new URL('./noi-quy-mau.md', import.meta.url))], { type: 'text/markdown' }), 'noi-quy-mau.md');
  const r = await admin.post('/agent/admin/knowledge', form);
  log(`+ kho tri thức noi-quy-mau.md (${r.chunk_count ?? r.chunkCount ?? '?'} đoạn)`);
}
