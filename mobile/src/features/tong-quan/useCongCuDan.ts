import { useCallback, useEffect, useState } from 'react';
import { residentsApi, type ResidentProfile } from '../../api/residents';

/**
 * Khung tải chung của các mục cổng cư dân (web ResidentPortalPage): tải hồ sơ (cho dòng chào)
 * + dữ liệu của mục. Hồ sơ lỗi thì bỏ qua; chỉ dữ liệu của mục lỗi mới báo.
 */
export function useCongCuDan<T>(taiMuc: () => Promise<T>) {
  const [profile, setProfile] = useState<ResidentProfile | null>(null);
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState('');

  const tai = useCallback((keo: boolean) => {
    if (keo) setRefreshing(true); else setLoading(true);
    setError('');
    return Promise.allSettled([residentsApi.getMe(), taiMuc()]).then(([p, s]) => {
      if (p.status === 'fulfilled') setProfile(p.value);
      if (s.status === 'fulfilled') setData(s.value);
      else setError(s.reason instanceof Error ? s.reason.message : 'Không thể tải dữ liệu cư dân.');
      setLoading(false); setRefreshing(false);
    });
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => { void tai(false); }, [tai]);

  return { profile, data, setData, loading, refreshing, error, reload: () => tai(false), refresh: () => tai(true) };
}
