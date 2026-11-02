<script setup>
import { computed, onMounted, ref } from 'vue'
import { socialApi } from '@/api/social'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'

const toast = useToastStore()

const loading = ref(true)
const tab = ref('friends')
const summary = ref({ following: 0, followers: 0, friends: 0, unread: 0 })
const lists = ref({ friends: [], following: [], followers: [] })
const followingSet = ref(new Set())

/* ---- 聊天 ---- */
const chatPeer = ref(null)
const chatMessages = ref([])
const chatText = ref('')
const chatBusy = ref(false)
const chatError = ref('')

const currentList = computed(() => lists.value[tab.value] || [])
const tabs = [
  { key: 'friends', label: '好友' },
  { key: 'following', label: '关注' },
  { key: 'followers', label: '粉丝' }
]

async function loadAll() {
  loading.value = true
  try {
    const [sum, friends, following, followers] = await Promise.all([
      socialApi.summary(),
      socialApi.friends(),
      socialApi.following(),
      socialApi.followers()
    ])
    summary.value = sum || summary.value
    lists.value = {
      friends: Array.isArray(friends) ? friends : [],
      following: Array.isArray(following) ? following : [],
      followers: Array.isArray(followers) ? followers : []
    }
    followingSet.value = new Set(lists.value.following.map((item) => item.userId))
  } catch (e) {
    toast.error(e.message || '好友数据加载失败')
  } finally {
    loading.value = false
  }
}

async function toggleFollow(item) {
  const id = item.userId
  try {
    if (followingSet.value.has(id)) {
      await socialApi.unfollow(id)
      toast.success('已取消关注')
    } else {
      const rel = await socialApi.follow(id)
      toast.success(rel?.friend ? '已互相关注，成为好友' : '已关注，等对方回关就是好友')
    }
    await loadAll()
  } catch (e) {
    toast.error(e.message || '操作失败')
  }
}

async function openChat(item) {
  chatPeer.value = item
  chatError.value = ''
  await loadMessages()
}

async function loadMessages() {
  if (!chatPeer.value) return
  try {
    const data = await socialApi.messages(chatPeer.value.userId)
    chatMessages.value = Array.isArray(data) ? data : []
  } catch (e) {
    chatError.value = e.message || '消息加载失败'
  }
}

async function sendMessage() {
  if (!chatPeer.value || chatBusy.value) return
  const text = chatText.value.trim()
  if (!text) return
  chatBusy.value = true
  chatError.value = ''
  try {
    await socialApi.send(chatPeer.value.userId, text)
    chatText.value = ''
    await loadMessages()
  } catch (e) {
    chatError.value = e.message || '发送失败'
  } finally {
    chatBusy.value = false
  }
}

function closeChat() {
  chatPeer.value = null
  chatMessages.value = []
  chatError.value = ''
}

onMounted(loadAll)
</script>

<template>
  <div class="social-page page">
    <div class="container">
      <header class="social-head">
        <h1>好友与私信</h1>
        <p class="social-sub">
          互相关注即为好友，好友私信无限制；只是单向关注时，发一条后要等对方回复才能再发。
        </p>
      </header>

      <div class="social-stats glass">
        <span><strong>{{ summary.friends }}</strong> 好友</span>
        <span><strong>{{ summary.following }}</strong> 关注</span>
        <span><strong>{{ summary.followers }}</strong> 粉丝</span>
        <span><strong>{{ summary.unread }}</strong> 未读私信</span>
      </div>

      <div class="social-tabs">
        <button
          v-for="item in tabs"
          :key="item.key"
          class="social-tab"
          :class="{ active: tab === item.key }"
          @click="tab = item.key"
        >
          {{ item.label }}
        </button>
      </div>

      <p v-if="loading" class="social-empty">加载中…</p>
      <p v-else-if="!currentList.length" class="social-empty">
        {{ tab === 'friends' ? '还没有好友，互相关注后就会出现在这里' : tab === 'following' ? '还没有关注任何人' : '还没有粉丝' }}
      </p>
      <ul v-else class="social-list glass">
        <li v-for="item in currentList" :key="item.userId" class="social-row">
          <span class="social-avatar">
            <img v-if="item.avatar" :src="item.avatar" :alt="item.nickname" />
            <AppIcon v-else name="user" :size="16" />
          </span>
          <div class="social-main">
            <strong>{{ item.nickname }}</strong>
            <em>@{{ item.username }}</em>
          </div>
          <span v-if="item.friend" class="social-tag">好友</span>
          <button class="social-btn" @click="toggleFollow(item)">
            {{ followingSet.has(item.userId) ? '取消关注' : '关注' }}
          </button>
          <button class="social-btn primary" @click="openChat(item)">私信</button>
        </li>
      </ul>
    </div>

    <!-- 聊天面板 -->
    <div v-if="chatPeer" class="chat-mask" @click.self="closeChat">
      <section class="chat glass">
        <header class="chat-head">
          <strong>与 {{ chatPeer.nickname }} 的私信</strong>
          <button class="chat-close" @click="closeChat">×</button>
        </header>
        <p class="chat-hint">
          好友可无限畅聊；非好友只能发一条，等对方回复后才能再发。
        </p>
        <div class="chat-body">
          <p v-if="!chatMessages.length" class="social-empty">还没有消息，先说句话吧</p>
          <div
            v-for="msg in chatMessages"
            :key="msg.id"
            class="chat-msg"
            :class="{ mine: msg.fromId !== chatPeer.userId }"
          >
            <span>{{ msg.content }}</span>
          </div>
        </div>
        <p v-if="chatError" class="chat-error">{{ chatError }}</p>
        <footer class="chat-foot">
          <input
            id="chat-input"
            v-model="chatText"
            name="chatMessage"
            class="chat-input"
            maxlength="500"
            placeholder="输入私信内容"
            @keyup.enter="sendMessage"
          />
          <button class="social-btn primary" :disabled="chatBusy" @click="sendMessage">
            {{ chatBusy ? '发送中…' : '发送' }}
          </button>
        </footer>
      </section>
    </div>
  </div>
</template>

<style scoped>
/* 注意：本页根节点带全局 .page 类，顶部留白由 .page 提供
   （calc(var(--header-height) + 28px + var(--safe-top))）。
   不要再给 .social-page 写 padding 简写，否则会覆盖 .page 的 padding-top，
   标题就会叠到固定头部下面。 */
.social-head h1 { font-size: 24px; margin: 0 0 6px; }
.social-sub { font-size: 13px; opacity: 0.65; margin: 0 0 16px; }
.social-stats { display: flex; gap: 24px; padding: 14px 18px; font-size: 13px; margin-bottom: 14px; }
.social-stats strong { color: #f0c878; font-size: 18px; margin-right: 4px; }
.social-tabs { display: flex; gap: 8px; margin-bottom: 12px; }
.social-tab {
  padding: 6px 16px; border-radius: 999px; border: 1px solid rgba(255, 255, 255, 0.16);
  background: transparent; color: inherit; font-size: 13px; cursor: pointer;
}
.social-tab.active { border-color: rgba(240, 200, 120, 0.9); color: #f0c878; background: rgba(240, 200, 120, 0.12); }
.social-list { list-style: none; margin: 0; padding: 8px 14px; }
.social-row { display: flex; align-items: center; gap: 10px; padding: 10px 0; border-bottom: 1px solid rgba(255, 255, 255, 0.06); }
.social-row:last-child { border-bottom: none; }
.social-avatar { width: 34px; height: 34px; border-radius: 50%; overflow: hidden; display: flex; align-items: center; justify-content: center; background: rgba(255, 255, 255, 0.08); flex-shrink: 0; }
.social-avatar img { width: 100%; height: 100%; object-fit: cover; }
.social-main { display: flex; flex-direction: column; gap: 2px; }
.social-main em { font-style: normal; font-size: 12px; opacity: 0.55; }
.social-tag { font-size: 11px; color: #f0c878; border: 1px solid rgba(240, 200, 120, 0.5); border-radius: 999px; padding: 1px 8px; }
.social-btn { margin-left: auto; padding: 5px 12px; border-radius: 999px; border: 1px solid rgba(255, 255, 255, 0.18); background: transparent; color: inherit; font-size: 12px; cursor: pointer; }
.social-btn.primary { border-color: rgba(240, 200, 120, 0.9); color: #f0c878; }
.social-btn + .social-btn { margin-left: 8px; }
.social-btn:disabled { opacity: 0.6; cursor: not-allowed; }
.social-empty { font-size: 13px; opacity: 0.6; padding: 16px 4px; }
.chat-mask { position: fixed; inset: 0; background: rgba(0, 0, 0, 0.55); display: flex; align-items: center; justify-content: center; z-index: 60; }
.chat { width: min(520px, 92vw); max-height: 76vh; display: flex; flex-direction: column; padding: 16px; gap: 8px; }
.chat-head { display: flex; justify-content: space-between; align-items: center; }
.chat-close { border: none; background: transparent; color: inherit; font-size: 20px; cursor: pointer; }
.chat-hint { font-size: 12px; opacity: 0.6; margin: 0; }
.chat-body { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 8px; padding: 8px 0; min-height: 160px; }
.chat-msg { max-width: 76%; padding: 8px 12px; border-radius: 12px; background: rgba(255, 255, 255, 0.08); font-size: 13px; align-self: flex-start; }
.chat-msg.mine { align-self: flex-end; background: rgba(240, 200, 120, 0.18); }
.chat-error { color: #f7b955; font-size: 12px; margin: 0; }
.chat-foot { display: flex; gap: 8px; }
.chat-input { flex: 1; padding: 8px 12px; border-radius: 10px; border: 1px solid rgba(255, 255, 255, 0.18); background: rgba(255, 255, 255, 0.05); color: inherit; }
</style>
