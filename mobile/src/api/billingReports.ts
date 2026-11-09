import { apiFetchBlob } from './client';
import { luuFile } from './phiCuaToi';

export const billingReportsApi = {
  /** Báo cáo thu phí theo kỳ hóa đơn `from`..`to` (YYYY-MM, gồm hai đầu). */
  taiDoanhThu: async (from: string, to: string) => {
    const q = new URLSearchParams({ from, to });
    await luuFile(await apiFetchBlob(`/billing/reports/revenue.xlsx?${q}`), `bao-cao-thu-phi_${from}_${to}.xlsx`);
  },
};
