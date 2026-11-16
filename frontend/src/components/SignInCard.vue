<script setup>
import { computed, onMounted, ref } from 'vue'
import { userApi } from '@/api/user'
import { useUserStore } from '@/stores/user'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'

defineProps({
  /** 消息中心里使用的紧凑样式 */
  compact: { type: Boolean, default: false }
})

const emit = defineEmits(['signed'])

const userStore = useUserStore()
const toast = useToastStore()

const status = ref(null)
const loading = ref(true)
const busy = ref(false)
const showRecords = ref(false)
const recordsLoading = ref(false)
const records = ref([])

const WEEKDAYS = ['一', '二', '三', '四', '五', '六', '日']

const signedToday = computed(() => Boolean(status.value?.signedToday))
const continuous = computed(() => Number(status.value?.continuousDays || 0))
const totalDays = computed(() => Number(status.value?.totalDays || 0))
const balance = computed(() => Number(status.value?.rewardBalance ?? status.value?.balance ?? 0))
const todayReward = computed(() => Number(status.value?.rewardCoins || 0))
const bonusCoins = computed(() => Number(status.value?.bonusCoins || 0))
const baseCoins = computed(() => Number(status.value?.baseRewardCoins || 5))
const milestoneReward = computed(() => Number(status.value?.milestoneRewardCoins || 10))
const interval = computed(() => Number(status.value?.milestoneInterval || 5))
const daysToMilestone = computed(() => Number(status.value?.daysToMilestone || 0))

/** 连续天数（未签到时按「今天签完」的连续天数算） */
const streakAfterToday = computed(() =>
  Number(status.value?.todayContinuousDays || continuous.value + (signedToday.value ? 0 : 1))
)

/** 本月签到日历：周一为一周第一天 */
const calendar = computed(() => {
  const c = status.value?.signCalendar || {}
  const now = new Date()
  const year = Number(c.year || now.getFullYear())
  const month = Number(c.month || now.getMonth() + 1)
  const signed = new Set((Array.isArray(c.signedDays) ? c.signedDays : []).map(Number))
  const today = c.today == null ? 0 : Number(c.today)
  const leading = (new Date(year, month - 1, 1).getDay() + 6) % 7
  const days = new Date(year, month, 0).getDate()
  const cells = []
  for (let i = 0; i < leading; i += 1) cells.push({ key: `blank-${i}`, blank: true })
  for (let d = 1; d <= days; d += 1) {
    cells.push({ key: `day-${d}`, day: d, signed: signed.has(d), today: d === today })
  }
  return { label: `${year} 年 ${month} 月`, cells, signedCount: signed.size }
})

const milestoneText = computed(() => {
  if (!status.value) return ''
  if (daysToMilestone.value === 0 && !signedToday.value) {
    return `今天签到就能领到 +${milestoneReward.value} 星币连续签到达标奖励`
  }
  return `再连续签 ${daysToMilestone.value} 天，额外领 ${milestoneReward.value} 星币`
})

/** 里程碑进度圆点：当前 5 天周期内已签几天 */
const cycleFilled = computed(() => {
  if (!status.value) return 0
  const base = signedToday.value ? continuous.value : streakAfterToday.value
  const rest = base % interval.value
  if (rest === 0) return base > 0 && signedToday.value ? interval.value : 0
  return rest
})

const hint = computed(() => {
  if (!status.value) return ''
  if (signedToday.value) {
    return bonusCoins.value > 0
      ? `今天包含连续签到奖励 +${bonusCoins.value} 星币，明天再来～`
      : `再连续签 ${daysToMilestone.value} 天，那天额外 +${milestoneReward.value} 星币`
  }
  return bonusCoins.value > 0
    ? `今天签到可得 ${todayReward.value} 星币（含连续 ${streakAfterToday.value} 天奖励 +${bonusCoins.value}）`
    : `今天签到可得 ${todayReward.value} 星币（基础 ${baseCoins.value}），连续 ${streakAfterToday.value} 天`
})

async function load() {
  if (!userStore.isLoggedIn) {
    loading.value = false
    return
  }
  loading.value = true
  try {
    status.value = await userApi.signinStatus()
  } catch {
    status.value = null
  } finally {
    loading.value = false
  }
}

async function doSignIn() {
  if (busy.value || signedToday.value) return
  busy.value = true
  try {
    const data = await userApi.signIn()
    const reward = Number(data?.rewardCoins || 0)
    const bonus = Number(data?.bonusCoins || 0)
    const streak = Number(data?.continuousDays || 1)
    if (reward > 0) {
      toast.success(`签到成功，+${reward} 星币已到账（连续 ${streak} 天${bonus > 0 ? `，含连续奖励 +${bonus}` : ''}）`)
    } else {
      toast.success('签到成功')
    }
    status.value = data
    emit('signed', data)
    if (showRecords.value) await loadRecords()
  } catch (e) {
    toast.error(e.message || '签到失败')
  } finally {
    busy.value = false
  }
}

async function loadRecords() {
  recordsLoading.value = true
  try {
    const data = await userApi.signinRecords()
    records.value = Array.isArray(data?.records) ? data.records : []
  } catch (e) {
    toast.error(e.message || '签到记录加载失败')
  } finally {
    recordsLoading.value = false
  }
}

async function toggleRecords() {
  showRecords.value = !showRecords.value
  if (showRecords.value && !records.value.length) await loadRecords()
}

onMounted(load)
</script>

<template>
  <section class="signin-card glass" :class="{ 'is-compact': compact, 'is-done': signedToday }">
    <header class="sc-head">
      <div class="sc-title">
        <span class="sc-spark">✦</span>
        <div>
          <strong>每日签到</strong>
          <em v-if="loading">加载中…</em>
          <em v-else>{{ hint }}</em>
        </div>
      </div>
      <button
        class="btn btn-sm sc-btn"
        :class="signedToday ? 'btn-ghost' : 'btn-primary'"
        :disabled="busy || signedToday || loading || !status"
        @click="doSignIn"
      >
        {{ signedToday ? '今日已签到' : busy ? '签到中…' : `签到 +${todayReward}` }}
      </button>
    </header>

    <div class="sc-stats">
      <div class="sc-stat">
        <strong>{{ continuous }}</strong>
        <em>连续天数</em>
      </div>
      <div class="sc-stat">
        <strong>{{ totalDays }}</strong>
        <em>累计签到</em>
      </div>
      <div class="sc-stat">
        <strong>{{ balance }}</strong>
        <em>签到收益</em>
      </div>
      <div class="sc-stat">
        <strong>{{ calendar.signedCount }}</strong>
        <em>本月已签</em>
      </div>
    </div>

    <div class="sc-milestone">
      <div class="sc-dots" :title="`连续 ${interval} 天奖励 +${milestoneReward} 星币`">
        <span
          v-for="i in interval"
          :key="`dot-${i}`"
          class="sc-dot"
          :class="{ filled: i <= cycleFilled }"
        />
      </div>
      <span class="sc-milestone-text">{{ milestoneText }}</span>
    </div>

    <div class="sc-calendar">
      <p class="sc-calendar-title">{{ calendar.label }}签到日历</p>
      <div class="sc-weekdays">
        <span v-for="w in WEEKDAYS" :key="w">{{ w }}</span>
      </div>
      <div class="sc-days">
        <span
          v-for="cell in calendar.cells"
          :key="cell.key"
          class="sc-day"
          :class="{ blank: cell.blank, signed: cell.signed, today: cell.today }"
        >
          {{ cell.blank ? '' : cell.day }}
        </span>
      </div>
    </div>

    <button class="sc-records-toggle" type="button" @click="toggleRecords">
      <AppIcon name="check" :size="13" />
      {{ showRecords ? '收起签到记录' : '查看签到记录' }}
    </button>

    <ul v-if="showRecords" class="sc-records">
      <li v-if="recordsLoading" class="sc-record-empty">加载中…</li>
      <li v-else-if="!records.length" class="sc-record-empty">本月还没有签到记录</li>
      <template v-else>
        <li v-for="item in records" :key="item.signDate" class="sc-record">
          <span class="sc-record-date">{{ item.signDate }}</span>
          <span class="sc-record-days">连续 {{ item.continuousDays }} 天</span>
          <span class="sc-record-coins">+{{ item.rewardCoins }} 星币</span>
        </li>
      </template>
    </ul>
  </section>
</template>

<style scoped>
.signin-card {
  padding: 16px 18px;
  border-radius: var(--radius);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.sc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.sc-title {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.sc-spark {
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  font-size: 16px;
  color: #ffd76e;
  background: rgba(255, 215, 110, 0.14);
}

.sc-title strong {
  display: block;
  font-size: 14px;
}

.sc-title em {
  display: block;
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  margin-top: 2px;
}

.sc-btn {
  flex-shrink: 0;
}

.sc-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}

.sc-stat {
  padding: 8px 10px;
  border-radius: 12px;
  background: var(--panel);
  border: 1px solid var(--line);
  text-align: center;
}

.sc-stat strong {
  display: block;
  font-size: 16px;
  color: var(--text);
}

.sc-stat em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-faint);
}

.sc-milestone {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.sc-dots {
  display: inline-flex;
  gap: 5px;
}

.sc-dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  border: 1px solid var(--line-strong);
  background: transparent;
}

.sc-dot.filled {
  border-color: transparent;
  background: var(--accent-gradient);
}

.sc-milestone-text {
  font-size: 12px;
  color: var(--text-faint);
}

.sc-milestone-text strong {
  color: var(--cyan);
  font-weight: 600;
}

.sc-calendar {
  border-top: 1px solid var(--line);
  padding-top: 10px;
}

.sc-calendar-title {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--text-dim);
}

.sc-weekdays,
.sc-days {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 4px;
}

.sc-weekdays span {
  text-align: center;
  font-size: 11px;
  color: var(--text-faint);
  padding-bottom: 2px;
}

.sc-day {
  height: 30px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11.5px;
  border-radius: 8px;
  color: var(--text-dim);
}

.sc-day.signed {
  color: #1a1206;
  background: linear-gradient(135deg, #ffd76e, #f0a94a);
  font-weight: 600;
}

.sc-day.today {
  outline: 1px solid var(--cyan);
  outline-offset: -2px;
  color: var(--text);
}

.sc-day.blank {
  visibility: hidden;
}

.sc-records-toggle {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-faint);
  font-size: 12px;
  cursor: pointer;
}

.sc-records-toggle:hover {
  color: var(--text-dim);
}

.sc-records {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 200px;
  overflow-y: auto;
}

.sc-record {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 12px;
  padding: 6px 10px;
  border-radius: 10px;
  background: var(--panel);
}

.sc-record-date {
  color: var(--text-dim);
  font-variant-numeric: tabular-nums;
}

.sc-record-days {
  color: var(--text-faint);
  margin-left: auto;
}

.sc-record-coins {
  color: #ffd76e;
  font-weight: 600;
}

.sc-record-empty {
  font-size: 12px;
  color: var(--text-faint);
  padding: 4px 0;
}

.is-compact {
  margin-bottom: 14px;
}

.is-compact .sc-calendar {
  display: none;
}

@media (max-width: 520px) {
  .sc-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .sc-title em {
    font-size: 11.5px;
  }
}
</style>
