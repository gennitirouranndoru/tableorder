import { createRouter, createWebHistory } from 'vue-router'

// 画面のルートは技術設計書 6.2 に従い、実装時に追加する。
// 各画面は遅延読み込みにし、顧客側に店舗側のコードを読み込ませない（技術設計書 6.1）。
// 店舗側の画面のうち、ログインが必要なものは meta.requiresAdminAuth を付ける。
const routes = [
  {
    // サイトのトップは店舗側に振り分ける（顧客は QR コードの /t/:tableToken から入る）
    path: '/',
    redirect: '/admin',
  },
  {
    // QR コードの読み取り先。テーブルの状態を確認し、人数入力またはメニューに振り分ける
    path: '/t/:tableToken',
    name: 'customer-entry',
    component: () => import('../views/customer/EntryView.vue'),
  },
  {
    path: '/t/:tableToken/guests',
    name: 'customer-guests',
    component: () => import('../views/customer/GuestsView.vue'),
  },
  {
    path: '/t/:tableToken/menu',
    name: 'customer-menu',
    component: () => import('../views/customer/MenuView.vue'),
  },
  {
    path: '/t/:tableToken/cart',
    name: 'customer-cart',
    component: () => import('../views/customer/CartView.vue'),
  },
  {
    path: '/t/:tableToken/orders',
    name: 'customer-orders',
    component: () => import('../views/customer/OrdersView.vue'),
  },
  {
    // 利用終了・エラー（SC-C-07）。?reason=invalid のときは無効な QR コードの表示にする
    path: '/t/:tableToken/closed',
    name: 'customer-closed',
    component: () => import('../views/customer/ClosedView.vue'),
  },
  {
    path: '/admin/login',
    name: 'admin-login',
    component: () => import('../views/admin/LoginView.vue'),
  },
  {
    // ログイン後の店舗側の画面は共通レイアウトの中に表示する。meta.title はヘッダーの見出し
    path: '/admin',
    component: () => import('../components/admin/AdminLayout.vue'),
    meta: { requiresAdminAuth: true },
    children: [
      {
        path: '',
        name: 'admin-dashboard',
        component: () => import('../views/admin/DashboardView.vue'),
        meta: { title: 'ダッシュボード' },
      },
      {
        path: 'orders',
        name: 'admin-orders',
        component: () => import('../views/admin/OrdersView.vue'),
        meta: { title: '注文一覧' },
      },
      {
        // sessionId は数字だけを受け付ける。それ以外はどのルートにも一致しない
        path: 'sessions/:sessionId(\\d+)',
        name: 'admin-session',
        component: () => import('../views/admin/SessionView.vue'),
        meta: { title: 'テーブル詳細' },
      },
      {
        path: 'menu',
        name: 'admin-menu',
        component: () => import('../views/admin/MenuView.vue'),
        meta: { title: 'メニュー管理' },
      },
      {
        path: 'tables',
        name: 'admin-tables',
        component: () => import('../views/admin/TablesView.vue'),
        meta: { title: 'テーブル管理' },
      },
      {
        path: 'stats',
        name: 'admin-stats',
        component: () => import('../views/admin/StatsView.vue'),
        meta: { title: '売上統計' },
      },
      {
        path: 'settings',
        name: 'admin-settings',
        component: () => import('../views/admin/SettingsView.vue'),
        meta: { title: '設定' },
      },
    ],
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

// 未ログインならログイン画面へ、ログイン済みでログイン画面を開いたらダッシュボードへ移動する
router.beforeEach(async (to) => {
  const needsAuth = to.meta.requiresAdminAuth === true
  const isLoginPage = to.name === 'admin-login'
  if (!needsAuth && !isLoginPage) {
    return true
  }

  // 店舗側の画面を開くときだけ読み込み、顧客側に店舗側のコードを含めない（技術設計書 6.1）
  const { useAdminAuthStore } = await import('../stores/adminAuth')
  const adminAuthStore = useAdminAuthStore()
  const loggedIn = await adminAuthStore.ensureChecked()

  if (needsAuth && !loggedIn) {
    return { name: 'admin-login', query: { redirect: to.fullPath } }
  }
  if (isLoginPage && loggedIn) {
    return { name: 'admin-dashboard' }
  }
  return true
})

export default router
