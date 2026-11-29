import js from '@eslint/js'
import globals from 'globals'
import pluginVue from 'eslint-plugin-vue'
import prettierConfig from 'eslint-config-prettier'

export default [
  {
    ignores: ['dist/**', 'node_modules/**'],
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
      },
    },
  },
  {
    files: ['vite.config.js', 'eslint.config.js'],
    languageOptions: {
      globals: {
        ...globals.node,
      },
    },
  },
  {
    rules: {
      // 用語集の名前が 1 単語のコンポーネント（会計伝票 = Receipt）は例外にする
      'vue/multi-word-component-names': ['error', { ignores: ['Receipt'] }],
    },
  },
  // 書式は Prettier に任せ、ESLint の書式ルールを無効にする
  prettierConfig,
]
