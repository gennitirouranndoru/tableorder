import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver, VantResolver } from 'unplugin-vue-components/resolvers'

// 顧客側は Vant、店舗側は Element Plus。使用するコンポーネントだけを取り込む（技術設計書 6.1）
export default defineConfig({
  plugins: [
    vue(),
    Components({
      resolvers: [VantResolver(), ElementPlusResolver()],
      dts: false,
    }),
  ],
  server: {
    // スマートフォン実機から PC の IP アドレスでアクセスできるようにする（技術設計書 3.2）
    host: true,
    port: 5173,
    // 本番と同じく同一オリジンで動かすため、/api、/images、/ws を Spring Boot に転送する。
    // /images はローカルに保存した商品画像（技術設計書 3.2）
    proxy: {
      '/api': 'http://localhost:8080',
      '/images': 'http://localhost:8080',
      '/ws': {
        target: 'http://localhost:8080',
        ws: true,
      },
    },
  },
})
