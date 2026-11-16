import { createRouter, createWebHashHistory, createWebHistory } from 'vue-router'
import { getApiBase, isApiBaseLocked, isNative } from '@/utils/platform'

const routes = [
  { path: '/', name: 'home', component: () => import('@/views/HomeView.vue') },
  { path: '/search', name: 'search', component: () => import('@/views/SearchView.vue') },
  { path: '/library', name: 'library', component: () => import('@/views/LibraryView.vue'), meta: { requiresAuth: true } },
  { path: '/playlist/:id', name: 'playlist', component: () => import('@/views/PlaylistDetailView.vue'), meta: { requiresAuth: true } },
  { path: '/artist/:id', name: 'artist', component: () => import('@/views/ArtistView.vue') },
  { path: '/artists', name: 'artists', component: () => import('@/views/ArtistsView.vue') },
  { path: '/forum', name: 'forum', component: () => import('@/views/ForumView.vue'), meta: { requiresAuth: true } },
  { path: '/song/:id', name: 'song-forum', component: () => import('@/views/SongForumView.vue'), meta: { requiresAuth: true } },
  { path: '/social', name: 'social', component: () => import('@/views/SocialView.vue'), meta: { requiresAuth: true } },
  // 用户主页：歌曲评论区点昵称 / 头像进入（资料 + 音乐人资料 + 动态时间轴）
  { path: '/user/:id', name: 'user-home', component: () => import('@/views/UserHomeView.vue'), meta: { requiresAuth: true } },
  { path: '/together', name: 'together', component: () => import('@/views/TogetherView.vue'), meta: { requiresAuth: true } },
  { path: '/vip', name: 'vip', component: () => import('@/views/VipCenterView.vue'), meta: { requiresAuth: true } },
  // 创作者中心：歌手就是多一个音乐人身份的用户（开通 / 资料 / 数据看板 / 作品发布）
  // SRS REC-03/REC-04 听歌报告与成就
  { path: '/report', name: 'report', component: () => import('@/views/ListeningReportView.vue'), meta: { requiresAuth: true } },
  { path: '/creator', name: 'creator', component: () => import('@/views/CreatorView.vue'), meta: { requiresAuth: true } },
  { path: '/profile', name: 'profile', component: () => import('@/views/ProfileView.vue'), meta: { requiresAuth: true } },
  { path: '/settings', name: 'settings', component: () => import('@/views/SettingsView.vue'), meta: { requiresAuth: true } },
  { path: '/notifications', name: 'notifications', component: () => import('@/views/NotificationsView.vue'), meta: { requiresAuth: true } },
  { path: '/appeal', name: 'appeal', component: () => import('@/views/AppealView.vue'), meta: { requiresAuth: true } },
  // SRS ADM-01 平台经营数据看板
  { path: '/admin/dashboard', name: 'admin-dashboard', component: () => import('@/views/AdminDashboardView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/admin/appeals', name: 'admin-appeals', component: () => import('@/views/AdminAppealsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SVC-02 曲库内容管理
  { path: '/admin/catalog', name: 'admin-catalog', component: () => import('@/views/AdminCatalogView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SVC-02 歌手扩展资料（艺名 / 地区 / 曲风 / 简介 / 头像封面 / 状态）
  { path: '/admin/singers', name: 'admin-singers', component: () => import('@/views/AdminSingersView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/admin/albums', name: 'admin-albums', component: () => import('@/views/AdminAlbumsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/admin/recommend', name: 'admin-recommend', component: () => import('@/views/AdminRecommendView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/admin/users', name: 'admin-users', component: () => import('@/views/AdminUsersView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SRS ADM-06 举报处理
  { path: '/admin/reports', name: 'admin-reports', component: () => import('@/views/AdminReportsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SRS CRE-06 推广委托审核
  { path: '/admin/promotions', name: 'admin-promotions', component: () => import('@/views/AdminPromotionsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SRS BR-08 敏感词管理
  { path: '/admin/sensitive', name: 'admin-sensitive', component: () => import('@/views/AdminSensitiveView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SRS ADM-05 广告投放
  { path: '/admin/ads', name: 'admin-ads', component: () => import('@/views/AdminAdsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/admin/ad-stats', name: 'admin-ad-stats', component: () => import('@/views/AdminAdStatsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SRS ADM-04 平台公告管理
  { path: '/admin/notices', name: 'admin-notices', component: () => import('@/views/AdminNoticesView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  // SRS SET-02/SET-03 收益结算与提现审核
  { path: '/admin/withdrawals', name: 'admin-withdrawals', component: () => import('@/views/AdminWithdrawalsView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/admin/audits', name: 'admin-audits', component: () => import('@/views/AdminAuditView.vue'), meta: { requiresAuth: true, requiresAdmin: true } },
  { path: '/setup', name: 'setup', component: () => import('@/views/SetupView.vue'), meta: { authLayout: true, setup: true } },
  // ACC-02 独立后台登录页（不要求登录态，管理员登录后进入后台看板）
  { path: '/admin/login', name: 'admin-login', component: () => import('@/views/AdminLoginView.vue'), meta: { authLayout: true } },
  { path: '/login', name: 'login', component: () => import('@/views/LoginView.vue'), meta: { authLayout: true } },
  { path: '/register', name: 'register', component: () => import('@/views/RegisterView.vue'), meta: { authLayout: true } },
  { path: '/:pathMatch(.*)*', name: 'notfound', component: () => import('@/views/NotFoundView.vue') }
]

// 原生 App 使用 hash 路由，避免 WebView 内刷新深层路由 404；Web 端保持 history 路由
const router = createRouter({
  history: isNative() ? createWebHashHistory() : createWebHistory(),
  routes,
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    return { top: 0 }
  }
})

router.beforeEach((to) => {
  // 服务器地址被锁定的 release 包：内置地址已生效，不再提供首次配置页
  if (isApiBaseLocked() && to.name === 'setup') {
    return { name: 'home' }
  }
  if (isNative() && !getApiBase() && to.name !== 'setup') {
    return { name: 'setup' }
  }
  const token = localStorage.getItem('fantasy_token')
  if (to.meta.requiresAuth && !token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  // 封禁用户受限会话：仅允许访问申诉 / 登出相关页面
  if (token) {
    let cachedUser = null
    try {
      cachedUser = JSON.parse(localStorage.getItem('fantasy_user') || 'null')
    } catch {
      cachedUser = null
    }
    const status = cachedUser?.status
    const banned = status === 'BANNED' || status === 'PERMANENT_BANNED'
    const allowed = ['appeal', 'login', 'register', 'setup', 'notfound']
    if (banned && !allowed.includes(to.name)) {
      return { name: 'appeal' }
    }
    // 管理员后台仅管理员可入
    if (to.meta.requiresAdmin && cachedUser?.role !== 'ADMIN') {
      return { name: 'home' }
    }
  }
  return true
})

/**
 * 部署新版本后，用户标签页里可能还跑着旧 bundle：点进某个页面时按旧文件名去加载
 * 已被替换掉的 chunk，返回 404，路由跳转便「静默失败」——用户看到的就是点了没反应。
 * 这里识别这类错误，直接整页重载一次，拿到最新的 index.html 与新 chunk。
 */
router.onError((error, to) => {
  const message = String(error && error.message ? error.message : error)
  if (/Failed to fetch dynamically imported module|Importing a module script failed|404/i.test(message)) {
    const target = to && to.fullPath ? to.fullPath : window.location.pathname + window.location.search
    window.location.assign(target)
  }
})

export default router
