// Seed dữ liệu demo qua gateway thật. Chạy: node tools/seed/index.mjs (backend phải đang chạy).
import { login, loi, log } from './lib.mjs';
import { seedCore } from './core.mjs';

const admin = await login('admin', process.env.SEED_ADMIN_PASSWORD ?? 'admin123');
const ctx = await seedCore(admin);
const modules = (process.env.SEED_ONLY ?? '').split(',').filter(Boolean);
for (const name of ['cu-tru', 'cong-dong', 'thu-phi', 'an-ninh', 'tri-thuc', 'khan-cap']) {
  if (modules.length && !modules.includes(name)) continue;
  try {
    const mod = await import(`./${name}.mjs`);
    await mod.seed(admin, ctx);
  } catch (e) {
    if (e.code === 'ERR_MODULE_NOT_FOUND') continue;
    loi.push(`${name}: ${e.message}`);
  }
}
log(loi.length ? `\nXONG, ${loi.length} lỗi:\n- ${loi.join('\n- ')}` : '\nXONG, không lỗi.');
process.exitCode = loi.length ? 1 : 0;
