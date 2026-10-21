<script setup>
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppHeader from '@/components/AppHeader.vue'
import MiniPlayer from '@/components/MiniPlayer.vue'
import FullPlayer from '@/components/FullPlayer.vue'
import ToastHost from '@/components/ToastHost.vue'
import AddToPlaylistModal from '@/components/AddToPlaylistModal.vue'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { usePlayerStore } from '@/stores/player'
import { useToastStore } from '@/stores/toast'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const library = useLibraryStore()
const player = usePlayerStore()
const toast = useToastStore()

const isAuthLayout = computed(() => Boolean(route.meta.authLayout))

function onUnauthorized() {
  userStore.clear()
  library.reset()
  toast.info('登录状态已过期，请重新登录')
  router.push({ name: 'login', query: { redirect: router.currentRoute.value.fullPath } })
}

onMounted(async () => {
  window.addEventListener('fantasy:unauthorized', onUnauthorized)
  if (userStore.token) {
    await userStore.fetchMe()
    if (userStore.isLoggedIn) library.loadAll()
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('fantasy:unauthorized', onUnauthorized)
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
