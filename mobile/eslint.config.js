// https://docs.expo.dev/guides/using-eslint/
const { defineConfig } = require('eslint/config');
const expoConfig = require('eslint-config-expo/flat');

module.exports = defineConfig([
  expoConfig,
  {
    ignores: ['dist/*'],
  },
  {
    // Màn hình port từ web giữ mẫu "useEffect gọi API rồi setState" như bản web (web lint
    // bằng oxlint, không có hai luật React Compiler này) — để cảnh báo, không chặn.
    rules: {
      'react-hooks/set-state-in-effect': 'warn',
      'react-hooks/purity': 'warn',
      // Luật của JSX web (HTML entity); <Text> của RN in dấu " bình thường.
      'react/no-unescaped-entities': 'off',
    },
  },
]);
