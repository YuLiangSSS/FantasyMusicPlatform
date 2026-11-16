<script setup>
/**
 * 关注 / 粉丝列表弹窗。
 *
 * <p>主页名片上的「关注」「粉丝」两个数字点开就是它：可以在两个 tab 之间切换，
 * 列表里能直接关注 / 取关、点昵称进对方主页。userId 是自己或别人都行——
 * 别人的主页用同一套接口（/user/social/users/{id}/following|followers）。</p>
 */
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import BaseModal from './BaseModal.vue'
import UserAvatar from './UserAvatar.vue'
import VipBadge from './VipBadge.vue'
import AppIcon from './AppIcon.vue'
import { socialApi } from '@/api/social'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** 要查看谁的主页：自己或别人 */
  userId: { type: [Number, String], default: null },
  /** 打开时默认停在哪个 tab：following / followers */
  tab: { type: String, default: 'following' },
  /** 标题上展示的总数（父组件已有数据就直接传，避免数字跳动） */
  followingCount: { type: Number, default: 0 },
  followerCount: { type: Number, default: 0 }
})

const emit = defineEmits(['update:modelValue', 'changed'])

const router = useRouter()
const toast = useToastStore()
const userStore = useUserStore()

const activeTab = ref(props.tab === 'followers' ? 'followers' : 'following')
const lists = ref({ following: [], followers: [] })
const loading = ref(false)
const loadedFor = ref(null)
const busyId = ref(null)

const myId = computed(() => Number(userStore.userId) || null)
const currentList = computed(() => lists.value[activeTab.value] || [])
const counts = computed(() => ({
  following: lists.value.following.length || props.followingCount,
  followers: lists.value.followers.length || props.followerCount
}))

const tabs = [
  { key: 'following', label: '关注' },
  { key: 'followers', label: '粉丝' }
]

/** 是自己还是别人：副标题措辞不一样 */
const isSelfProfile = computed(() => Number(props.userId) === Number(myId.value))

const subtitle = computed(() => {
  if (activeTab.value === 'following') {
    return isSelfProfile.value ? `关注了 ${counts.value.following} 位用户` : `TA 关注了 ${counts.value.following} 位用户`
  }
  return isSelfProfile.value ? `${counts.value.followers} 位用户关注了你` : `${counts.value.followers} 位用户关注了 TA`
})

const emptyText = computed(() =>
  activeTab.value === 'following' ? '还没有关注任何人' : '还没有人关注，多发点动态吧'
)

async function load(force = false) {
  if (!props.userId) return
  if (!force && loadedFor.value === String(props.userId)) return
  loading.value = true
  try {
    const [following, followers] = await Promise.all([
      socialApi.followingOf(props.userId),
      socialApi.followersOf(props.userId)
    ])
    lists.value = {
      following: Array.isArray(following) ? following : [],
      followers: Array.isArray(followers) ? followers : []
    }
    loadedFor.value = String(props.userId)
  } catch (e) {
    toast.error(e.message || '关注列表加载失败')
    lists.value = { following: [], followers: [] }
  } finally {
    loading.value = false
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    activeTab.value = props.tab === 'followers' ? 'followers' : 'following'
    load()
  }
)

watch(
  () => props.userId,
  () => {
    loadedFor.value = null
    lists.value = { following: [], followers: [] }
    if (props.modelValue) load()
  }
)

async function toggleFollow(item) {
  if (busyId.value) return
  busyId.value = item.userId
  const wasFollowing = item.following === true
  try {
    if (wasFollowing) {
      await socialApi.unfollow(item.userId)
      item.following = false
      toast.success('已取消关注')
    } else {
      await socialApi.follow(item.userId)
      item.following = true
      toast.success('已关注')
    }
    emit('changed', { userId: item.userId, following: item.following })
  } catch (e) {
    toast.error(e.message || '操作失败')
  } finally {
    busyId.value = null
  }
}

function openHome(item) {
  emit('update:modelValue', false)
  router.push(`/user/${item.userId}`)
}
</script>

<template>
  <BaseModal
    :model-value="modelValue"
    :title="activeTab === 'following' ? '关注的人' : '粉丝'"
    :subtitle="subtitle"
    width="460px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="fl-tabs">
      <button
        v-for="item in tabs"
        :key="item.key"
        class="fl-tab"
        :class="{ active: activeTab === item.key }"
        @click="activeTab = item.key"
      >
        {{ item.label }}
        <em>{{ counts[item.key] }}</em>
      </button>
    </div>

    <p v-if="loading" class="fl-hint">加载中…</p>
    <p v-else-if="!currentList.length" class="fl-hint">{{ emptyText }}</p>
    <ul v-else class="fl-list">
      <li v-for="item in currentList" :key="item.userId" class="fl-row">
        <UserAvatar :src="item.avatar" :name="item.nickname" :size="40" />
        <div class="fl-main" @click="openHome(item)">
          <span class="fl-name">
            <strong>{{ item.nickname }}</strong>
            <VipBadge v-if="item.vipType" :type="item.vipType" size="sm" />
            <em v-if="item.friend" class="fl-tag">好友</em>
          </span>
          <em class="fl-meta">@{{ item.username }} · ID {{ item.userNo || '—' }}</em>
        </div>
        <template v-if="Number(item.userId) !== myId">
          <button
            class="fl-btn"
            :class="{ 'is-on': item.following }"
            :disabled="busyId === item.userId"
            @click="toggleFollow(item)"
          >
            {{ item.following ? '已关注' : '关注' }}
          </button>
        </template>
        <span v-else class="fl-self">自己</span>
      </li>
    </ul>

    <template #footer>
      <button class="btn btn-ghost btn-sm" @click="emit('update:modelValue', false)">关闭</button>
    </template>
  </BaseModal>
</template>

<style scoped>
.fl-tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
}

.fl-tab {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 14px;
  border-radius: 999px;
  font-size: 12.5px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line);
  transition: all 0.2s;
  cursor: pointer;
}

.fl-tab em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
}

.fl-tab.active {
  color: #0b0d18;
  background: linear-gradient(135deg, #a5b4fc, #7dd3fc);
  border-color: transparent;
}

.fl-tab.active em {
  color: rgba(11, 13, 24, 0.65);
}

.fl-hint {
  padding: 26px 0;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-faint);
}

.fl-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 52vh;
  overflow-y: auto;
}

.fl-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 9px 10px;
  border-radius: 12px;
  border: 1px solid transparent;
  transition: background 0.2s, border-color 0.2s;
}

.fl-row:hover {
  background: rgba(255, 255, 255, 0.04);
  border-color: var(--line);
}

.fl-main {
  flex: 1;
  min-width: 0;
  cursor: pointer;
}

.fl-name {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.fl-name strong {
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fl-tag {
  flex-shrink: 0;
  font-style: normal;
  font-size: 10.5px;
  padding: 1px 7px;
  border-radius: 999px;
  color: #6ee7a8;
  background: rgba(110, 231, 168, 0.14);
}

.fl-meta {
  display: block;
  margin-top: 4px;
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fl-btn {
  flex-shrink: 0;
  height: 28px;
  padding: 0 14px;
  border-radius: 999px;
  font-size: 12px;
  color: #0b0d18;
  background: linear-gradient(135deg, #a5b4fc, #7dd3fc);
  cursor: pointer;
  transition: opacity 0.2s;
}

.fl-btn.is-on {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid var(--line);
}

.fl-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.fl-self {
  flex-shrink: 0;
  font-size: 11.5px;
  color: var(--text-faint);
}
</style>
