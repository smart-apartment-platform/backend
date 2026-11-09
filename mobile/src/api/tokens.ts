import * as SecureStore from 'expo-secure-store';

const ACCESS_KEY = 'srp.accessToken';
const REFRESH_KEY = 'srp.refreshToken';

/**
 * Token lưu trong SecureStore (Keychain/Keystore) thay cho localStorage của web.
 *
 * SecureStore là bất đồng bộ nhưng `apiFetch` (chép từ web) đọc token đồng bộ, nên giữ một
 * bản trong bộ nhớ: `load()` nạp một lần lúc mở app, `save`/`clear` ghi cả hai nơi.
 */
let access: string | null = null;
let refresh: string | null = null;

export const tokens = {
  access: () => access,
  refresh: () => refresh,

  async load() {
    [access, refresh] = await Promise.all([
      SecureStore.getItemAsync(ACCESS_KEY),
      SecureStore.getItemAsync(REFRESH_KEY),
    ]);
  },

  save(accessToken: string, refreshToken: string) {
    access = accessToken;
    refresh = refreshToken;
    void SecureStore.setItemAsync(ACCESS_KEY, accessToken);
    void SecureStore.setItemAsync(REFRESH_KEY, refreshToken);
  },

  clear() {
    access = null;
    refresh = null;
    void SecureStore.deleteItemAsync(ACCESS_KEY);
    void SecureStore.deleteItemAsync(REFRESH_KEY);
  },
};
