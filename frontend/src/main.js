import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { Locale } from 'vant'
import jaJP from 'vant/es/locale/lang/ja-JP'
import App from './App.vue'
import router from './router'

// Vant の組み込みの文言（ダイアログのボタンなど）を日本語にする。既定は中国語のため必ず設定する
Locale.use('ja-JP', jaJP)

const app = createApp(App)

app.use(createPinia())
app.use(router)

app.mount('#app')
