<script setup>
/**
 * 用户主页信息弹窗。
 *
 * 评论区点昵称 / 头像时打开：展示昵称、用户名、对外 ID、签名、加入时间、关注 / 粉丝 / 好友数，
 * 并提供关注 / 取消关注 / 私信入口。隐私字段（手机号、邮箱）由后端脱敏，这里再兜底不展示。
 */
import { computed, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { socialApi } from '@/api/social'
import { userApi } from '@/api/user'
import { useToastStore } from '@/stores/toast'
import { useUserStore } from '@/stores/user'
import { formatCount, formatDate } from '@/utils/format'
import AppIcon from './AppIcon.vue'
import BaseModal from './BaseModal.vue'
import UserAvatar from './UserAvatar.vue'
import VipBadge from './VipBadge.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** 要查看的用户 ID（评论作者 / 被回复者） */
  userId: { type: [Number, String], default: null }
})

const emit = defineEmits(['update:modelValue'])

const router = useRouter()
const toast = useToastStore()
const userStore = useUserStore()

const profile = ref(null)
const stats = ref(null)
const loading = ref(false)
const error = ref('')
const followBusy = ref(false)

/** 请求序号：快速切换用户时丢弃过期响应 */
let loadSeq = 0

const targetId = computed(() => {
  const id = Number(props.userId)
  return Number.isFinite(id) && id > 0 ? id : null
})

const isSelf = computed(() => {
  if (!targetId.value) return false
  if (stats.value?.self) return true
  return Number(userStore.userId) === targetId.value
})

const displayName = computed(() => {
  const data = profile.value
  return data?.nickname || data?.username || (targetId.value ? `星友${targetId.value}` : '星友')
})

const signature = computed(() => String(profile.value?.signature || '').trim())

const joinedText = computed(() => formatDate(profile.value?.createTime))

const roleTag = computed(() => {
  const role = String(profile.value?.role || '').toUpperCase()
  if (role === 'ADMIN') return '平台管理员'
  if (role === 'ARTIST') return '音乐人'
  return ''
})

/** VIP 铭牌：NORMAL 不展示，到期显示「已过期」 */
const vipBadgeType = computed(() => {
  const type = String(profile.value?.vipType || '').toUpperCase()
  if (!type || type === 'NORMAL') return ''
  if (type === 'EXPERIENCE') return 'EXPERIENCE'
  const expire = profile.value?.vipExpireTime
  if (expire) {
    const time = new Date(String(expire).replace(' ', 'T')).getTime()
    if (Number.isFinite(time) && time < Date.now()) return 'EXPIRED'
  }
  return type === 'SVIP' ? 'SVIP' : 'VIP'
})

/** 头像挂件只给有效期内的 VIP / SVIP */
const pendantType = computed(() => (['VIP', 'SVIP', 'EXPERIENCE'].includes(vipBadgeType.value) ? vipBadgeType.value : ''))

const following = computed(() => stats.value?.following === true)
const isFriend = computed(() => stats.value?.friend === true)

const statsText = computed(() => [
  { label: '关注', value: formatCount(stats.value?.followingCount ?? 0) },
  { label: '粉丝', value: formatCount(stats.value?.followerCount ?? 0) },
  { label: '好友', value: formatCount(stats.value?.friendCount ?? 0) }
])

async function load() {
  const id = targetId.value
  if (id === null) {
    profile.value = null
    stats.value = null
    error.value = '用户信息无效'
    return
  }
  const seq = ++loadSeq
  loading.value = true
  error.value = ''
  stats.value = null
  profile.value = null
  try {
    const data = await userApi.profile(id)
    if (seq !== loadSeq) return
    profile.value = data || null
    if (!data) error.value = '用户不存在'
  } catch (e) {
    if (seq !== loadSeq) return
    error.value = e?.message || '用户资料加载失败'
  } finally {
    if (seq === loadSeq) loading.value = false
  }
  if (seq !== loadSeq || !profile.value) return
  // 社交数据（关注 / 粉丝 / 好友 / 关系）单独请求：失败也不影响基础资料展示
  try {
    const data = await socialApi.stats(id)
    if (seq !== loadSeq) return
    stats.value = data || null
  } catch {
    if (seq === loadSeq) stats.value = null
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) load()
  }
)

watch(
  () => props.userId,
  () => {
    if (props.modelValue) load()
  }
)

function close() {
  emit('update:modelValue', false)
}

/** 关注 / 取消关注：统计数字同步 ±1，好友状态以后端返回为准 */
async function toggleFollow() {
  const id = targetId.value
  if (!id || followBusy.value || !stats.value) return
  followBusy.value = true
  const wasFollowing = following.value
  try {
    const relation = wasFollowing ? await socialApi.unfollow(id) : await socialApi.follow(id)
    const delta = wasFollowing ? -1 : 1
    stats.value = {
      ...stats.value,
      ...(relation || {}),
      followerCount: Math.max(0, Number(stats.value?.followerCount || 0) + delta)
    }
    if (relation?.friend) {
      toast.success('已互相关注，成为好友')
    } else {
      toast.success(wasFollowing ? '已取消关注' : '已关注，等对方回关就是好友')
    }
  } catch (e) {
    toast.error(e?.message || '操作失败')
  } finally {
    followBusy.value = false
  }
}

/** 私信：跳转「好友与私信」并直接打开与 TA 的会话 */
function openChat() {
  const id = targetId.value
  if (!id) return
  close()
  router.push({ name: 'social', query: { peer: String(id) } })
}

function goProfile() {
  close()
  router.push({ name: 'profile' })
}
</script>

<template>
  <BaseModal
    :model-value="modelValue"
    title="用户主页"
    width="420px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-if="loading" class="up-loading">
      <div class="skeleton up-skeleton-head" />
      <div class="skeleton up-skeleton-line" />
      <div class="skeleton up-skeleton-line short" />
    </div>

    <div v-else-if="profile" class="up-card">
      <header class="up-head">
        <UserAvatar
          :src="profile.avatarUrl"
          :name="displayName"
          :size="64"
          ring
          :vip-type="pendantType"
        />
        <div class="up-identity">
          <div class="up-name-row">
            <strong class="up-name">{{ displayName }}</strong>
            <VipBadge v-if="vipBadgeType" :type="vipBadgeType" size="sm" />
            <span v-if="roleTag" class="up-role">{{ roleTag }}</span>
          </div>
          <p class="up-handle">
            <span v-if="profile.username">@{{ profile.username }}</span>
            <span class="up-no">ID {{ profile.userNo || '—' }}</span>
          </p>
        </div>
      </header>

      <p class="up-sign" :class="{ empty: !signature }">
        {{ signature || '这个人很神秘，还没有留下签名' }}
      </p>

      <div class="up-stats">
        <span v-for="item in statsText" :key="item.label" class="up-stat">
          <strong>{{ item.value }}</strong>
          <em>{{ item.label }}</em>
        </span>
        <span v-if="stats && isFriend" class="up-friend-tag">好友</span>
      </div>

      <p class="up-meta">
        <span v-if="joinedText">加入于 {{ joinedText }}</span>
        <span v-if="stats && !isSelf && stats.followedBy" class="up-followed-by">TA 也关注了你</span>
      </p>

      <p v-if="!stats && !isSelf" class="up-hint">社交数据暂时没加载出来，可以稍后再试</p>
    </div>

    <div v-else class="up-error">
      <AppIcon name="user" :size="26" />
      <p>{{ error || '用户资料加载失败' }}</p>
    </div>

    <template #footer>
      <button class="btn btn-ghost btn-sm" @click="close">关闭</button>
      <template v-if="!loading && profile">
        <button v-if="isSelf" class="btn btn-primary btn-sm" @click="goProfile">进入个人中心</button>
        <template v-else>
          <button
            class="btn btn-sm"
            :class="following ? 'btn-ghost' : 'btn-primary'"
            :disabled="followBusy || !stats"
            @click="toggleFollow"
          >
            <AppIcon :name="following ? 'check' : 'plus'" :size="14" />
            {{ following ? '已关注' : '关注' }}
          </button>
          <button class="btn btn-ghost btn-sm" :disabled="!stats" @click="openChat">
            <AppIcon name="message" :size="14" />
            私信
          </button>
        </template>
      </template>
    </template>
  </BaseModal>
</template>

<style scoped>
.up-loading {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.up-skeleton-head {
  height: 64px;
  width: 64px;
  border-radius: 50%;
}

.up-skeleton-line {
  height: 14px;
  width: 100%;
  border-radius: 8px;
}

.up-skeleton-line.short {
  width: 60%;
}

.up-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.up-head {
  display: flex;
  align-items: center;
  gap: 14px;
}

.up-identity {
  min-width: 0;
  flex: 1;
}

.up-name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.up-name {
  font-size: 17px;
  font-weight: 700;
  color: var(--text);
  overflow-wrap: anywhere;
}

.up-role {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 7px;
  border-radius: 6px;
  font-size: 10px;
  color: var(--violet);
  border: 1px solid rgba(167, 139, 250, 0.35);
  background: rgba(167, 139, 250, 0.12);
}

.up-handle {
  margin-top: 6px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  font-size: 12px;
  color: var(--text-faint);
}

.up-no {
  padding: 1px 7px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
}

.up-sign {
  font-size: 13.5px;
  line-height: 1.7;
  color: rgba(238, 241, 255, 0.88);
  white-space: pre-wrap;
  word-break: break-word;
  padding: 12px 14px;
  border-radius: 12px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.up-sign.empty {
  color: var(--text-faint);
  font-style: italic;
}

.up-stats {
  display: flex;
  align-items: center;
  gap: 22px;
  padding: 0 2px;
}

.up-stat {
  display: inline-flex;
  align-items: baseline;
  gap: 6px;
  font-size: 12px;
  color: var(--text-faint);
}

.up-stat strong {
  font-size: 16px;
  font-weight: 700;
  color: var(--text);
}

.up-stat em {
  font-style: normal;
}

.up-friend-tag {
  margin-left: auto;
  padding: 2px 9px;
  border-radius: 99px;
  font-size: 10.5px;
  color: var(--cyan);
  border: 1px solid rgba(125, 211, 252, 0.32);
  background: rgba(125, 211, 252, 0.12);
}

.up-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 11.5px;
  color: var(--text-faint);
}

.up-followed-by {
  color: var(--violet);
}

.up-hint {
  font-size: 11.5px;
  color: var(--text-faint);
}

.up-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 18px 0 10px;
  color: var(--text-faint);
  font-size: 13px;
}

@media (max-width: 480px) {
  .up-stats {
    gap: 16px;
  }
}
</style>
