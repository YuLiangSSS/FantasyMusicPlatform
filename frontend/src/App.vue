<script setup>
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { App as CapApp } from '@capacitor/app'
import { StatusBar, Style } from '@capacitor/status-bar'
import { SplashScreen } from '@capacitor/splash-screen'
import AppHeader from '@/components/AppHeader.vue'
import MiniPlayer from '@/components/MiniPlayer.vue'
import FullPlayer from '@/components/FullPlayer.vue'
import ToastHost from '@/components/ToastHost.vue'
import AddToPlaylistModal from '@/components/AddToPlaylistModal.vue'
import VipPayDialog from '@/components/VipPayDialog.vue'
import VipExpiryPrompt from '@/components/VipExpiryPrompt.vue'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { usePlayerStore } from '@/stores/player'
import { usePreviewStore } from '@/stores/preview'
import { useToastStore } from '@/stores/toast'
import { useVipStore } from '@/stores/vip'
import { isNative } from '@/utils/platform'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const player = usePlayerStore()
const preview = usePreviewStore()
const toast = useToastStore()
const vip = useVipStore()

const isAuthLayout = computed(() => Boolean(route.meta.authLayout))

/** 登录态 / 用户信息变化时同步 VIP 状态：先本地推算保证首屏铭牌，再拉权威状态并判断是否需要弹出过期续费提醒 */
function syncVipState() {
  if (!userStore.isLoggedIn) {
    vip.reset()
    return
  }
  vip.applyStatusFromUser(userStore.user)
  vip.fetchPlans()
  vip.fetchStatus().then(() => vip.maybePromptExpired())
}

watch(() => userStore.token, () => syncVipState())
watch(
  () => [userStore.user?.id, userStore.user?.vipType, userStore.user?.vipExpireTime].join('|'),
  () => {
    if (userStore.isLoggedIn) syncVipState()
  }
)

// 卡片试听与全局播放器、全屏播放页、路由切换互斥
watch(
  () => player.playing,
  (playing) => {
    if (playing) preview.stop()
  }
)
watch(
  () => player.fullscreen,
  (open) => {
    if (open) preview.stop()
  }
)
watch(
  () => route.fullPath,
  () => preview.stop()
)

function onUnauthorized() {
  userStore.clear()
  library.reset()
  vip.reset()
  toast.info('登录状态已过期，请重新登录')
  router.push({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
}

/** 账号被封禁：踢出受限会话，仅保留申诉页（网关封禁 403 触发） */
function onBanned(event) {
  if (router.currentRoute.value.name === 'appeal') return
  library.reset()
  player.pause()
  toast.info(event?.detail || '账号已被封禁，仅可提交申诉或退出登录')
  router.push({ name: 'appeal' })
}

/** 原生容器：状态栏配色、启动屏收起、Android 返回键 */
async function initNativeShell() {
  // 启动页只保留纯色背景，Vue 挂载后立即收起，直接进入首页
  try {
    await SplashScreen.hide()
  } catch (e) {
    /* ignore */
  }
  try {
    await StatusBar.setOverlaysWebView({ overlay: false })
    await StatusBar.setBackgroundColor({ color: '#05060d' })
    await StatusBar.setStyle({ style: Style.Light })
  } catch (e) {
    /* 浏览器环境忽略 */
  }

  CapApp.addListener('backButton', () => {
    if (player.fullscreen) {
      player.closeFull()
      return
    }
    if (player.showQueue) {
      player.showQueue = false
      return
    }
    const name = router.currentRoute.value.name
    if (name === 'home' || name === 'setup') {
      CapApp.exitApp()
    } else if (window.history.length > 1) {
      router.back()
    } else {
      router.replace('/')
    }
  })
}

onMounted(async () => {
  window.addEventListener('fantasy:unauthorized', onUnauthorized)
  window.addEventListener('fantasy:banned', onBanned)
  if (isNative()) {
    await initNativeShell()
  }
  if (userStore.token) {
    await userStore.fetchMe()
    if (userStore.isLoggedIn) {
      library.loadAll()
      syncVipState()
    }
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('fantasy:unauthorized', onUnauthorized)
  window.removeEventListener('fantasy:banned', onBanned)
})
</script>

<template>
  <div class="app-shell">
    <AppHeader v-if="!isAuthLayout" />
    <main class="app-main">
      <router-view v-slot="{ Component }">
        <transition name="page" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </main>
    <MiniPlayer v-if="!isAuthLayout" />
    <FullPlayer v-if="player.fullscreen" />
    <AddToPlaylistModal />
    <VipPayDialog v-model="vip.payOpen" />
    <VipExpiryPrompt v-model="vip.expiryPromptOpen" />
    <ToastHost />
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
}

.app-main {
  min-height: 100vh;
}
</style>
