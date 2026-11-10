<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { useLibraryStore } from '@/stores/library'
import { useVipStore } from '@/stores/vip'
import { useNotificationStore } from '@/stores/notification'
import { musicApi } from '@/api/music'
import { appealApi } from '@/api/appeal'
import { useToastStore } from '@/stores/toast'
import AppIcon from './AppIcon.vue'
import UserAvatar from './UserAvatar.vue'
import VipBadge from './VipBadge.vue'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const libraryStore = useLibraryStore()
const vip = useVipStore()
const toast = useToastStore()
const notificationStore = useNotificationStore()

const vipBadgeType = computed(() => vip.badgeType)

const scrolled = ref(false)
const searchRef = ref(null)
const keyword = ref('')
const searchOpen = ref(false)
const suggestions = ref([])
const hotKeywords = ref([])
const history = ref(JSON.parse(localStorage.getItem('fantasy_search_history') || '[]'))
const menuOpen = ref(false)
const userMenuRef = ref(null)
let suggestTimer = null

const showPanel = computed(() => searchOpen.value)
const badgeText = computed(() => (notificationStore.unread > 99 ? '99+' : String(notificationStore.unread)))
const hasQuery = computed(() => keyword.value.trim().length > 0)

// 管理员申诉待办角标：仅管理员轮询，每 30s
const adminTodo = ref(0)
let adminTodoTimer = null
async function refreshAdminTodo() {
  if (!userStore.isAdmin) {
    adminTodo.value = 0
    return
  }
  try {
    const data = await appealApi.pendingCount()
    adminTodo.value = data?.count || 0
  } catch {
    adminTodo.value = 0
  }
}
function startAdminTodoPolling() {
  stopAdminTodoPolling()
  if (!userStore.isAdmin) return
  refreshAdminTodo()
  adminTodoTimer = setInterval(refreshAdminTodo, 30000)
}
function stopAdminTodoPolling() {
  if (adminTodoTimer) {
    clearInterval(adminTodoTimer)
    adminTodoTimer = null
  }
}

function onScroll() {
  scrolled.value = window.scrollY > 12
}

function saveHistory(word) {
  const list = [word, ...history.value.filter((item) => item !== word)].slice(0, 8)
  history.value = list
  localStorage.setItem('fantasy_search_history', JSON.stringify(list))
}

function clearHistory() {
  history.value = []
  localStorage.removeItem('fantasy_search_history')
}

function goSearch(word) {
  const text = (word ?? keyword.value).trim()
  if (!text) return
  keyword.value = text
  saveHistory(text)
  searchOpen.value = false
  suggestions.value = []
  if (route.name === 'search' && route.query.keyword === text) {
    router.replace({ name: 'search', query: { keyword: text, t: Date.now() } })
  } else {
    router.push({ name: 'search', query: { keyword: text } })
  }
}

function onInput() {
  clearTimeout(suggestTimer)
  const text = keyword.value.trim()
  if (!text) {
    suggestions.value = []
    return
  }
  suggestTimer = setTimeout(async () => {
    try {
      suggestions.value = (await musicApi.suggest(text)) || []
    } catch {
      suggestions.value = []
    }
  }, 220)
}

async function loadHotKeywords() {
  try {
    hotKeywords.value = (await musicApi.hotKeywords()) || []
  } catch {
    hotKeywords.value = []
  }
}

function closeSearch() {
  setTimeout(() => {
    searchOpen.value = false
  }, 120)
}

function onDocumentClick(event) {
  if (searchRef.value && !searchRef.value.contains(event.target)) {
    searchOpen.value = false
  }
  if (userMenuRef.value && !userMenuRef.value.contains(event.target)) {
    menuOpen.value = false
  }
}

async function logout() {
  menuOpen.value = false
  notificationStore.stopPolling()
  notificationStore.reset()
  stopAdminTodoPolling()
  adminTodo.value = 0
  await userStore.logout()
  libraryStore.reset()
  toast.success('已退出登录')
  if (route.meta.requiresAuth) router.push('/')
}

watch(
  () => route.query.keyword,
  (value) => {
    keyword.value = typeof value === 'string' ? value : ''
  },
  { immediate: true }
)

watch(
  () => userStore.isLoggedIn,
  (loggedIn) => {
    if (loggedIn) {
      notificationStore.startPolling()
      startAdminTodoPolling()
    } else {
      notificationStore.stopPolling()
      notificationStore.reset()
      stopAdminTodoPolling()
      adminTodo.value = 0
    }
  }
)

onMounted(() => {
  window.addEventListener('scroll', onScroll, { passive: true })
  document.addEventListener('click', onDocumentClick)
  loadHotKeywords()
  onScroll()
  if (userStore.isLoggedIn) {
    notificationStore.startPolling()
    startAdminTodoPolling()
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
  document.removeEventListener('click', onDocumentClick)
  clearTimeout(suggestTimer)
  stopAdminTodoPolling()
})
</script>

<template>
  <header class="header" :class="{ scrolled }">
    <div class="header-inner container">
      <router-link to="/" class="brand" aria-label="幻乐 Fantasy Music">
        <span class="brand-mark">
          <span class="orbit orbit-a" />
          <span class="orbit orbit-b" />
          <span class="core" />
        </span>
        <span class="brand-text">
          <strong>幻乐</strong>
          <em>FANTASY MUSIC</em>
        </span>
      </router-link>

      <nav class="nav">
        <router-link to="/" class="nav-link" :class="{ active: route.name === 'home' }">发现音乐</router-link>
        <router-link to="/library" class="nav-link" :class="{ active: route.name === 'library' }">我的音乐</router-link>
        <router-link to="/forum" class="nav-link" :class="{ active: ['forum', 'song-forum'].includes(route.name) }">歌曲论坛</router-link>
        <router-link to="/artists" class="nav-link" :class="{ active: ['artist', 'artists'].includes(route.name) }">音乐人</router-link>
      </nav>

      <div ref="searchRef" class="search" :class="{ focused: showPanel }">
        <AppIcon name="search" :size="17" class="search-icon" />
        <input
          v-model="keyword"
          class="search-input"
          placeholder="搜索歌曲 / 歌手 / 专辑"
          @focus="searchOpen = true"
          @input="onInput"
          @keyup.enter="goSearch()"
          @keydown.esc="searchOpen = false"
        />
        <button v-if="hasQuery" class="search-clear" @click="keyword = ''; suggestions = []">
          <AppIcon name="close" :size="14" />
        </button>

        <transition name="drop">
          <div v-if="showPanel" class="search-panel glass">
            <template v-if="suggestions.length">
              <p class="panel-label">搜索建议</p>
              <button v-for="item in suggestions" :key="item" class="panel-row" @click="goSearch(item)">
                <AppIcon name="search" :size="14" />
                <span>{{ item }}</span>
              </button>
            </template>
            <template v-else>
              <template v-if="history.length">
                <div class="panel-head">
                  <p class="panel-label">最近搜索</p>
                  <button class="panel-clear" @click="clearHistory">清空</button>
                </div>
                <div class="panel-tags">
                  <button v-for="item in history" :key="item" class="chip" @click="goSearch(item)">{{ item }}</button>
                </div>
              </template>
              <p class="panel-label">热门搜索</p>
              <div class="panel-tags">
                <button v-for="item in hotKeywords" :key="item" class="chip" @click="goSearch(item)">{{ item }}</button>
              </div>
              <p class="panel-hint">支持中文、拼音、首字母搜索，试试 「xinghai」</p>
            </template>
          </div>
        </transition>
      </div>

      <div class="actions">
        <router-link
          v-if="userStore.isLoggedIn"
          to="/vip"
          class="vip-entry"
          :class="{ active: vip.active }"
          :title="vip.active ? `${vip.tierName} · ${vip.remainingText}` : '开通 VIP 会员'"
        >
          <AppIcon name="crown" :size="16" />
          <span class="vip-entry-text">{{ vip.active ? (vip.isSvip ? 'SVIP' : 'VIP') : '开通VIP' }}</span>
        </router-link>
        <router-link
          v-if="userStore.isAdmin"
          to="/admin/appeals"
          class="shield-entry"
          aria-label="申诉管理"
          title="申诉管理"
        >
          <AppIcon name="shield" :size="18" />
          <span v-if="adminTodo > 0" class="shield-badge">{{ adminTodo > 99 ? '99+' : adminTodo }}</span>
        </router-link>
        <router-link to="/search" class="mobile-search" aria-label="搜索">
          <AppIcon name="search" :size="19" />
        </router-link>
        <template v-if="userStore.isLoggedIn">
          <router-link to="/notifications" class="bell-entry" aria-label="消息中心" title="消息中心">
            <AppIcon name="bell" :size="18" />
            <span v-if="notificationStore.unread > 0" class="bell-badge">{{ badgeText }}</span>
          </router-link>
          <div ref="userMenuRef" class="user-menu">
            <button class="user-trigger" :class="{ 'is-vip': vip.active }" @click="menuOpen = !menuOpen">
              <UserAvatar :src="userStore.avatar" :name="userStore.displayName" :size="34" :vip-type="vip.active ? (vip.status?.vipType || userStore.user?.vipType) : ''" />
              <span class="user-name">{{ userStore.displayName }}</span>
              <VipBadge v-if="vipBadgeType" :type="vipBadgeType" size="sm" class="header-vip-badge" />
              <AppIcon name="chevron-down" :size="14" class="chev" :class="{ open: menuOpen }" />
            </button>
            <transition name="drop">
              <div v-if="menuOpen" class="menu glass">
                <router-link to="/profile" class="menu-item" @click="menuOpen = false">
                  <AppIcon name="user" :size="16" /> 个人中心
                </router-link>
                <router-link to="/creator" class="menu-item creator" @click="menuOpen = false">
                  <AppIcon name="sparkles" :size="16" /> {{ userStore.isArtist ? '创作者中心' : '成为音乐人' }}
                </router-link>
                <router-link to="/report" class="menu-item" @click="menuOpen = false">
                  <AppIcon name="headphones" :size="16" /> 听歌报告
                </router-link>
                <router-link to="/vip" class="menu-item" @click="menuOpen = false">
                  <AppIcon name="crown" :size="16" /> VIP 会员
                </router-link>
                <router-link to="/forum" class="menu-item" @click="menuOpen = false">
                  <AppIcon name="forum" :size="16" /> 歌曲论坛
                </router-link>
                <router-link to="/library" class="menu-item" @click="menuOpen = false">
                  <AppIcon name="heart" :size="16" /> 我的音乐
                </router-link>
                <router-link to="/settings" class="menu-item" @click="menuOpen = false">
                  <AppIcon name="settings" :size="16" /> 账号设置
                </router-link>
                <template v-if="userStore.isAdmin">
                  <div class="menu-divider" />
                  <router-link to="/admin/appeals" class="menu-item admin" @click="menuOpen = false">
                    <AppIcon name="shield" :size="16" /> 申诉管理
                    <span v-if="adminTodo > 0" class="menu-badge">{{ adminTodo > 99 ? '99+' : adminTodo }}</span>
                  </router-link>
                  <router-link to="/admin/users" class="menu-item admin" @click="menuOpen = false">
                    <AppIcon name="user" :size="16" /> 用户管理
                  </router-link>
                  <router-link to="/admin/audits" class="menu-item admin" @click="menuOpen = false">
                    <AppIcon name="clock" :size="16" /> 审计日志
                  </router-link>
                </template>
                <div class="menu-divider" />
                <button class="menu-item danger" @click="logout">
                  <AppIcon name="logout" :size="16" /> 退出登录
                </button>
              </div>
            </transition>
          </div>
        </template>
        <template v-else>
          <router-link to="/login" class="btn btn-ghost btn-sm">登录</router-link>
          <router-link to="/register" class="btn btn-primary btn-sm">注册</router-link>
        </template>
      </div>
    </div>
  </header>
</template>

<style scoped>
.header {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  z-index: 90;
  height: var(--header-height);
  display: flex;
  align-items: center;
  transition: background 0.35s var(--ease), border-color 0.35s, backdrop-filter 0.35s;
  border-bottom: 1px solid transparent;
}

.header.scrolled {
  background: rgba(6, 8, 16, 0.72);
  backdrop-filter: blur(22px) saturate(140%);
  -webkit-backdrop-filter: blur(22px) saturate(140%);
  border-bottom-color: var(--line);
}

.header-inner {
  display: flex;
  align-items: center;
  gap: 20px;
  width: 100%;
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.brand-mark {
  position: relative;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: radial-gradient(circle at 30% 25%, rgba(125, 211, 252, 0.9), rgba(167, 139, 250, 0.55) 55%, rgba(5, 6, 13, 0.9) 100%);
  box-shadow: 0 0 20px rgba(125, 211, 252, 0.35);
}

.orbit {
  position: absolute;
  inset: 3px;
  border: 1px solid rgba(255, 255, 255, 0.55);
  border-radius: 50%;
  transform: rotate(-24deg) scaleY(0.42);
}

.orbit-b {
  transform: rotate(36deg) scaleY(0.32);
  opacity: 0.55;
}

.core {
  position: absolute;
  inset: 40%;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 12px #fff;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.05;
}

.brand-text strong {
  font-size: 19px;
  letter-spacing: 0.06em;
  font-weight: 800;
}

.brand-text em {
  font-style: normal;
  font-size: 8.5px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
  margin-top: 3px;
}

.nav {
  display: flex;
  align-items: center;
  gap: 6px;
  /* 导航整体不参与挤压，空间不足时由搜索框收缩让位，避免文字折行 */
  flex-shrink: 0;
}

.nav-link {
  position: relative;
  padding: 8px 12px;
  font-size: 14px;
  color: var(--text-dim);
  border-radius: 99px;
  white-space: nowrap;
  transition: color 0.2s, background 0.2s;
}

.nav-link:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.05);
}

.nav-link.active {
  color: var(--text);
}

.nav-link.active::after {
  content: '';
  position: absolute;
  left: 50%;
  bottom: 1px;
  width: 16px;
  height: 2px;
  border-radius: 2px;
  transform: translateX(-50%);
  background: var(--accent-gradient);
}

.search {
  position: relative;
  margin-left: auto;
  width: 300px;
  min-width: 150px;
  flex-shrink: 1;
  height: 38px;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 12px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  transition: border-color 0.25s, background 0.25s, width 0.35s var(--ease);
}

.search.focused {
  width: 360px;
  border-color: rgba(167, 139, 250, 0.5);
  background: rgba(255, 255, 255, 0.07);
}

.search-icon {
  color: var(--text-faint);
  flex-shrink: 0;
}

.search-input {
  flex: 1;
  min-width: 0;
  background: transparent;
  border: none;
  outline: none;
  color: var(--text);
  font-size: 13px;
}

.search-input::placeholder {
  color: var(--text-faint);
}

.search-clear {
  width: 20px;
  height: 20px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.08);
}

.search-panel {
  position: absolute;
  top: 48px;
  right: 0;
  width: 380px;
  padding: 16px;
  z-index: 95;
  box-shadow: 0 30px 80px -30px rgba(0, 0, 0, 0.95);
}

.panel-label {
  font-size: 11px;
  letter-spacing: 0.14em;
  color: var(--text-faint);
  text-transform: uppercase;
  margin-bottom: 10px;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.panel-clear {
  font-size: 12px;
  color: var(--text-faint);
  margin-bottom: 10px;
}

.panel-clear:hover {
  color: var(--pink);
}

.panel-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.panel-row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 9px 10px;
  border-radius: 8px;
  color: var(--text-dim);
  font-size: 13px;
  text-align: left;
}

.panel-row:hover {
  background: rgba(255, 255, 255, 0.06);
  color: var(--text);
}

.panel-hint {
  font-size: 11.5px;
  color: var(--text-faint);
  padding-top: 4px;
  border-top: 1px solid var(--line);
  margin-top: 4px;
  padding-top: 12px;
}

.actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

/* 顶部 VIP 入口：未开通为暗金描边，已开通为金色微光 */
.vip-entry {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 12px;
  border-radius: 99px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: #e8d79a;
  background: rgba(245, 215, 110, 0.08);
  border: 1px solid rgba(245, 215, 110, 0.28);
  transition: all 0.22s var(--ease);
}

.vip-entry:hover {
  color: #fff4cf;
  background: rgba(245, 215, 110, 0.16);
  border-color: rgba(245, 215, 110, 0.5);
  transform: translateY(-1px);
}

.vip-entry.active {
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a 0%, #f5d76e 46%, #fbbf24 100%);
  border-color: rgba(255, 255, 255, 0.35);
  box-shadow:
    0 6px 22px -10px rgba(245, 215, 110, 0.9),
    inset 0 1px 0 rgba(255, 255, 255, 0.5);
}

/* 顶部消息铃铛：未读时右上角红色数字角标 */
.bell-entry {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid var(--line);
  transition: all 0.22s var(--ease);
}

.bell-entry:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.09);
  transform: translateY(-1px);
}

.bell-badge {
  position: absolute;
  top: -4px;
  right: -5px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 99px;
  font-size: 10px;
  font-weight: 800;
  line-height: 1;
  color: #fff;
  background: linear-gradient(135deg, #f472b6, #ef4444);
  border: 1.5px solid rgba(5, 6, 13, 0.9);
  box-shadow: 0 2px 8px -2px rgba(244, 114, 182, 0.7);
}

.mobile-search {
  display: none;
}

/* 管理员申诉入口：盾牌图标 + 待办角标 */
.shield-entry {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 50%;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.05);
  border: 1px solid var(--line);
  transition: all 0.22s var(--ease);
}

.shield-entry:hover {
  color: var(--violet);
  background: rgba(167, 139, 250, 0.1);
  border-color: rgba(167, 139, 250, 0.4);
  transform: translateY(-1px);
}

.shield-badge {
  position: absolute;
  top: -4px;
  right: -5px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 99px;
  font-size: 10px;
  font-weight: 800;
  line-height: 1;
  color: #fff;
  background: linear-gradient(135deg, #a78bfa, #f472b6);
  border: 1.5px solid rgba(5, 6, 13, 0.9);
  box-shadow: 0 2px 8px -2px rgba(167, 139, 250, 0.7);
}

.user-menu {
  position: relative;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 4px 10px 4px 4px;
  border-radius: 99px;
  border: 1px solid transparent;
  transition: background 0.2s, border-color 0.2s;
}

.user-trigger:hover {
  background: rgba(255, 255, 255, 0.06);
  border-color: var(--line);
}

/* VIP 用户头像外圈金色描边 */
.user-trigger.is-vip {
  border-color: rgba(245, 215, 110, 0.32);
  background: linear-gradient(120deg, rgba(245, 215, 110, 0.1), rgba(255, 255, 255, 0.02));
}

.user-trigger.is-vip :deep(.avatar:not(.pendant-vip):not(.pendant-svip)) {
  box-shadow:
    0 0 0 2px rgba(245, 215, 110, 0.85),
    0 0 18px rgba(245, 215, 110, 0.4);
}

.header-vip-badge {
  margin-left: -2px;
}

.user-name {
  font-size: 13px;
  max-width: 90px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chev {
  color: var(--text-faint);
  transition: transform 0.25s;
}

.chev.open {
  transform: rotate(180deg);
}

.menu {
  position: absolute;
  right: 0;
  top: 48px;
  min-width: 176px;
  padding: 6px;
  z-index: 95;
  box-shadow: 0 30px 80px -30px rgba(0, 0, 0, 0.95);
}

.menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 10px 12px;
  border-radius: 8px;
  font-size: 13px;
  color: var(--text-dim);
  text-align: left;
  transition: background 0.18s, color 0.18s;
}

.menu-item:hover {
  background: rgba(255, 255, 255, 0.07);
  color: var(--text);
}

.menu-item.danger:hover {
  color: #fca5a5;
}

.menu-item.admin {
  color: var(--cyan);
}

/* 创作者中心入口：音乐人身份用紫色高亮 */
.menu-item.creator {
  color: var(--violet);
}

.menu-badge {
  margin-left: auto;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 99px;
  font-size: 10px;
  font-weight: 800;
  color: #fff;
  background: linear-gradient(135deg, #a78bfa, #f472b6);
}

.menu-divider {
  height: 1px;
  background: var(--line);
  margin: 4px 6px;
}

.drop-enter-active,
.drop-leave-active {
  transition: opacity 0.2s var(--ease), transform 0.2s var(--ease);
}

.drop-enter-from,
.drop-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

@media (max-width: 1280px) {
  /* VIP 入口收为图标圆钮，用户名隐藏，给导航和搜索让位 */
  .vip-entry {
    width: 36px;
    height: 36px;
    padding: 0;
    justify-content: center;
    border-radius: 50%;
  }

  .vip-entry-text {
    display: none;
  }

  .user-name {
    display: none;
  }

  .search {
    width: 240px;
  }

  .search.focused {
    width: 280px;
  }
}

@media (max-width: 1080px) {
  .nav {
    display: none;
  }

  .search {
    width: 220px;
  }

  .search.focused {
    width: 280px;
  }
}

@media (max-width: 900px) {
  .header-vip-badge {
    display: none;
  }
}

@media (max-width: 760px) {
  .header-inner {
    gap: 10px;
  }

  .brand-text em {
    display: none;
  }

  .brand-text strong {
    font-size: 17px;
  }

  .search {
    display: none;
  }

  .actions {
    margin-left: auto;
    gap: 8px;
  }

  .mobile-search {
    display: grid;
    place-items: center;
    width: 36px;
    height: 36px;
    border-radius: 50%;
    color: var(--text-dim);
    background: rgba(255, 255, 255, 0.05);
    border: 1px solid var(--line);
  }

  .actions :deep(.btn) {
    padding: 0 12px;
  }
}
</style>
