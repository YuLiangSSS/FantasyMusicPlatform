<script setup>
import { computed, onMounted, ref } from 'vue'
import http from '@/api/http'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import { formatCount } from '@/utils/format'

const toast = useToastStore()
const loading = ref(true)
const data = ref(null)
const refreshing = ref(false)
/** 趋势区间：7 / 30 / 90 天（SRS ADM-01） */
const rangeDays = ref(7)
const ranges = [7, 30, 90]

const today = computed(() => data.value?.today || {})
const totals = computed(() => data.value?.totals || {})
const trend = computed(() => data.value?.trend || [])
const pending = computed(() => data.value?.pending || {})
const topSongs = computed(() => data.value?.topSongs || [])

/** 收入构成（SRS ADM-01）：今日 / 近 7 天 / 近 30 天 / 近 1 年 */
const revenueRanges = [
  { key: 'today', label: '今日' },
  { key: '7d', label: '近 7 天' },
  { key: '30d', label: '近 30 天' },
  { key: '1y', label: '近 1 年' }
]
const revenueRange = ref('7d')
/** 口径：gross 流水 / net 平台净收入 */
const revenueScope = ref('gross')
const revenueScopes = [
  { key: 'gross', label: '流水' },
  { key: 'net', label: '平台净收入' }
]
const revenue = ref(null)
const revenueLoading = ref(false)
const revenueItems = computed(() => revenue.value?.items || [])
const revenueTotal = computed(() => Number(revenue.value?.total) || 0)
const revenueDisplayTotal = computed(() =>
  revenueScope.value === 'net' ? Number(revenue.value?.totalNet) || 0 : revenueTotal.value
)
const itemAmount = (item) => (revenueScope.value === 'net' ? item.netAmount : item.amount)
const itemPercent = (item) => (revenueScope.value === 'net' ? item.netPercent : item.percent)

async function loadRevenue() {
  revenueLoading.value = true
  try {
    revenue.value = await http.get('/user/admin/dashboard/revenue', { params: { range: revenueRange.value } })
  } catch (e) {
    toast.error(e.message || '收入构成加载失败')
  } finally {
    revenueLoading.value = false
  }
}

function setRevenueRange(key) {
  if (revenueRange.value === key) return
  revenueRange.value = key
  loadRevenue()
}

/** 播放质量：总播放 / 有效播放（≥30s）/ 完播率 */
const playQuality = ref(null)
const playQualityLoading = ref(false)

async function loadPlayQuality() {
  playQualityLoading.value = true
  try {
    playQuality.value = await http.get('/user/admin/dashboard/play-quality', { params: { days: rangeDays.value } })
  } catch (e) {
    toast.error(e.message || '播放质量加载失败')
  } finally {
    playQualityLoading.value = false
  }
}

const maxPlays = computed(() => Math.max(1, ...trend.value.map((d) => d.playCount || 0)))
const pendingTotal = computed(() =>
  Object.values(pending.value).reduce((sum, n) => sum + (Number(n) || 0), 0)
)

const money = (value) => `¥${Number(value || 0).toFixed(2)}`

async function load() {
  loading.value = true
  try {
    data.value = await http.get('/user/admin/dashboard', { params: { days: rangeDays.value } })
  } catch (e) {
    toast.error(e.message || '看板加载失败')
  } finally {
    loading.value = false
  }
}

function setRange(days) {
  if (rangeDays.value === days) return
  rangeDays.value = days
  load()
  loadPlayQuality()
}

/** 导出 CSV（今日指标 + 累计指标 + 趋势明细） */
function exportCsv() {
  const lines = []
  const push = (...cols) => lines.push(cols.map((v) => `"${String(v ?? '').replace(/"/g, '""')}"`).join(','))
  push('幻乐音乐平台 · 经营看板', `导出时间 ${new Date().toLocaleString('zh-CN')}`)
  push('范围', `近 ${rangeDays.value} 天`)
  push('')
  push('今日指标', '数值')
  push('日期', today.value.date || '')
  push('今日收入', money(today.value.revenueAmount))
  push('充值金额', money(today.value.rechargeAmount))
  push('会员收入', money(today.value.vipAmount))
  push('新增用户', today.value.newUsers || 0)
  push('活跃用户', today.value.activeUsers || 0)
  push('播放次数', today.value.playCount || 0)
  push('收费单曲成交', today.value.purchaseCount || 0)
  push('打赏星币', today.value.tipCoins || 0)
  push('')
  push('收入构成', revenue.value?.rangeLabel || '')
  push('类别', '流水(元)', '流水占比(%)', '平台净收入(元)', '净收入占比(%)')
  revenueItems.value.forEach((item) => {
    push(item.name, Number(item.amount || 0).toFixed(2), item.percent,
      Number(item.netAmount || 0).toFixed(2), item.netPercent)
  })
  push('合计', Number(revenue.value?.total || 0).toFixed(2), 100,
    Number(revenue.value?.totalNet || 0).toFixed(2), 100)
  push('')
  push('累计指标', '数值')
  push('用户总数', totals.value.totalUsers || 0)
  push('VIP 用户', totals.value.activeVipUsers || 0)
  push('累计播放', totals.value.totalPlays || 0)
  push('累计充值', money(totals.value.totalRechargeAmount))
  push('累计会员收入', money(totals.value.totalVipAmount))
  push('累计打赏星币', totals.value.totalTipCoins || 0)
  push('累计单曲成交', totals.value.totalPurchaseCount || 0)
  push('已发布歌曲', totals.value.publishedSongs || 0)
  push('歌手数', totals.value.totalSingers || 0)
  push('')
  push('日期', '新增用户', '活跃用户', '播放次数', '充值金额', '会员收入', '打赏星币', '单曲成交')
  trend.value.forEach((day) => {
    push(day.date, day.newUsers || 0, day.activeUsers || 0, day.playCount || 0,
      day.rechargeAmount || 0, day.vipAmount || 0, day.tipCoins || 0, day.purchaseCount || 0)
  })
  const blob = new Blob(['\uFEFF' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `幻乐经营看板-${rangeDays.value}天-${new Date().toISOString().slice(0, 10)}.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
  toast.success('CSV 已导出')
}

async function refreshSnapshot() {
  refreshing.value = true
  try {
    await http.post('/user/admin/dashboard/refresh')
    toast.success('今日快照已刷新')
    await load()
  } catch (e) {
    toast.error(e.message || '刷新失败')
  } finally {
    refreshing.value = false
  }
}

onMounted(() => {
  load()
  loadRevenue()
  loadPlayQuality()
})
</script>

<template>
  <div class="admin-dashboard page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 经营看板</p>
        <h1>平台数据看板</h1>
        <p class="sub">今日经营指标、近 {{ rangeDays }} 天趋势、内容与工单待办、热门歌曲；每次打开自动刷新今日快照。</p>
      </div>
      <div class="head-actions">
        <div class="range-chips">
          <button
            v-for="day in ranges"
            :key="day"
            class="range-chip"
            :class="{ active: rangeDays === day }"
            @click="setRange(day)"
          >
            近 {{ day }} 天
          </button>
        </div>
        <button class="btn btn-ghost btn-sm" @click="exportCsv">
          <AppIcon name="download" :size="14" />
          导出 CSV
        </button>
        <button class="btn btn-ghost btn-sm" :disabled="refreshing" @click="refreshSnapshot">
          <AppIcon name="refresh" :size="14" />
          {{ refreshing ? '刷新中…' : '刷新今日快照' }}
        </button>
      </div>
    </header>

    <AdminNav />

    <p v-if="loading" class="placeholder">加载中…</p>

    <template v-else>
      <!-- 今日指标 -->
      <section class="stat-grid">
        <div class="stat-card glass">
          <em>今日收入</em>
          <strong>{{ money(today.revenueAmount) }}</strong>
          <span class="faint">充值 {{ money(today.rechargeAmount) }} · 会员 {{ money(today.vipAmount) }}</span>
        </div>
        <div class="stat-card glass">
          <em>今日新增 / 活跃</em>
          <strong>{{ today.newUsers || 0 }} / {{ today.activeUsers || 0 }}</strong>
          <span class="faint">新增用户 / 有播放的用户</span>
        </div>
        <div class="stat-card glass">
          <em>今日播放</em>
          <strong>{{ formatCount(today.playCount) }}</strong>
          <span class="faint">收费单曲成交 {{ today.purchaseCount || 0 }} 笔</span>
        </div>
        <div class="stat-card glass">
          <em>待处理工单</em>
          <strong>{{ pendingTotal }}</strong>
          <span class="faint">审核 / 举报 / 申诉 / 推广 / 提现</span>
        </div>
      </section>

      <!-- 收入构成（SRS ADM-01） -->
      <section class="panel glass revenue-panel">
        <header class="panel-head">
          <div class="revenue-title">
            <h2>收入构成</h2>
            <span class="faint">{{ revenue?.rangeLabel || '近 7 天' }} · {{ revenueScope === 'net' ? '平台净收入' : '流水' }}合计 {{ money(revenueDisplayTotal) }}</span>
          </div>
          <div class="revenue-chips">
            <div class="range-chips">
              <button
                v-for="item in revenueScopes"
                :key="item.key"
                class="range-chip"
                :class="{ active: revenueScope === item.key }"
                @click="revenueScope = item.key"
              >
                {{ item.label }}
              </button>
            </div>
            <div class="range-chips">
              <button
                v-for="item in revenueRanges"
                :key="item.key"
                class="range-chip"
                :class="{ active: revenueRange === item.key }"
                @click="setRevenueRange(item.key)"
              >
                {{ item.label }}
              </button>
            </div>
          </div>
        </header>

        <p v-if="revenueLoading" class="placeholder">统计中…</p>
        <template v-else-if="revenue">
          <ul v-if="revenueTotal > 0" class="revenue-list">
            <li v-for="item in revenueItems" :key="item.key" class="revenue-item">
              <div class="revenue-line">
                <span class="revenue-name">{{ item.name }}</span>
                <span class="revenue-amount">{{ money(itemAmount(item)) }}</span>
                <span class="revenue-percent">{{ itemPercent(item) }}%</span>
              </div>
              <div class="revenue-bar">
                <span :style="{ width: Math.min(100, Math.max(0, Number(itemPercent(item)) || 0)) + '%' }" />
              </div>
              <p class="revenue-note">{{ item.note }}</p>
            </li>
          </ul>
          <p v-else class="faint empty-revenue">{{ revenue.rangeLabel }}还没有任何收入数据</p>
          <p class="revenue-foot faint">
            {{ revenue.from }} ~ {{ revenue.to }} · 星币按 100 : 1 折算为元。<template v-if="revenueScope === 'gross'">流水 = 会员 + 充值 + 打赏全额 + 购曲全额 + 广告全额。</template><template v-else>平台净收入 = 会员 + 充值 + 打赏 50% + 购曲 30% + 广告 50%。</template>
          </p>
        </template>
      </section>

      <!-- 播放质量（有效播放 / 完播率） -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>播放质量</h2>
          <span class="faint">近 {{ rangeDays }} 天 · 有效播放 = 播放时长 ≥ 30 秒</span>
        </header>
        <p v-if="playQualityLoading" class="placeholder">统计中…</p>
        <div v-else-if="playQuality" class="total-grid">
          <div class="total-item"><em>总播放</em><strong>{{ formatCount(playQuality.plays) }}</strong></div>
          <div class="total-item"><em>有效播放</em><strong>{{ formatCount(playQuality.effectivePlays) }}</strong></div>
          <div class="total-item"><em>完播次数</em><strong>{{ formatCount(playQuality.completedPlays) }}</strong></div>
          <div class="total-item"><em>有效播放率 / 完播率</em><strong>{{ playQuality.effectiveRate }}% / {{ playQuality.completionRate }}%</strong></div>
        </div>
      </section>

      <!-- 累计 -->
      <section class="panel glass">
        <header class="panel-head"><h2>累计经营数据</h2></header>
        <div class="total-grid">
          <div class="total-item"><em>用户总数</em><strong>{{ formatCount(totals.totalUsers) }}</strong></div>
          <div class="total-item"><em>VIP 用户</em><strong>{{ formatCount(totals.activeVipUsers) }}</strong></div>
          <div class="total-item"><em>累计播放</em><strong>{{ formatCount(totals.totalPlays) }}</strong></div>
          <div class="total-item"><em>累计充值</em><strong>{{ money(totals.totalRechargeAmount) }}</strong></div>
          <div class="total-item"><em>累计会员收入</em><strong>{{ money(totals.totalVipAmount) }}</strong></div>
          <div class="total-item"><em>累计打赏</em><strong>{{ formatCount(totals.totalTipCoins) }} 星币</strong></div>
          <div class="total-item"><em>收费单曲成交</em><strong>{{ formatCount(totals.totalPurchaseCount) }}</strong></div>
          <div class="total-item"><em>已发布歌曲 / 歌手</em><strong>{{ totals.publishedSongs || 0 }} / {{ totals.totalSingers || 0 }}</strong></div>
        </div>
      </section>

      <!-- 7 日趋势 -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>近 {{ rangeDays }} 天播放趋势</h2>
          <span class="faint">每日快照</span>
        </header>
        <div class="trend-bars">
          <div v-for="day in trend" :key="day.date" class="trend-item">
            <span class="trend-count">{{ day.playCount || '' }}</span>
            <div class="trend-bar" :style="{ height: Math.max(6, Math.round(((day.playCount || 0) / maxPlays) * 100)) + '%' }" />
            <span class="trend-date">{{ day.date.slice(5) }}</span>
            <span class="trend-meta">{{ day.newUsers || 0 }} 新增 · {{ money((day.rechargeAmount || 0) + (day.vipAmount || 0)) }}</span>
          </div>
        </div>
      </section>

      <div class="bottom-grid">
        <!-- 待办 -->
        <section class="panel glass">
          <header class="panel-head"><h2>待处理工单</h2></header>
          <ul class="todo-list">
            <li>
              <router-link to="/admin/catalog" class="todo-link">
                <span>待审核歌曲</span><em>{{ pending.songAudits || 0 }}</em>
              </router-link>
            </li>
            <li>
              <router-link to="/admin/reports" class="todo-link">
                <span>待处理举报</span><em>{{ pending.reports || 0 }}</em>
              </router-link>
            </li>
            <li>
              <router-link to="/admin/appeals" class="todo-link">
                <span>待处理申诉</span><em>{{ pending.appeals || 0 }}</em>
              </router-link>
            </li>
            <li>
              <router-link to="/admin/promotions" class="todo-link">
                <span>待审核推广</span><em>{{ pending.promotions || 0 }}</em>
              </router-link>
            </li>
            <li>
              <router-link to="/admin/withdrawals" class="todo-link">
                <span>待打款提现</span><em>{{ pending.withdrawals || 0 }}</em>
              </router-link>
            </li>
          </ul>
        </section>

        <!-- 热门歌曲 -->
        <section class="panel glass">
          <header class="panel-head"><h2>近 7 天热门歌曲</h2></header>
          <ul class="top-list">
            <li v-for="(song, i) in topSongs" :key="song.songId">
              <span class="rank">{{ i + 1 }}</span>
              <span class="top-title">{{ song.title || `#${song.songId}` }}</span>
              <em>{{ song.playCount }} 次</em>
            </li>
          </ul>
          <p v-if="!topSongs.length" class="faint">近 7 天还没有播放数据</p>
        </section>
      </div>
    </template>
  </div>
</template>

<style scoped>
.admin-dashboard {
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 18px;
  margin-bottom: 18px;
  flex-wrap: wrap;
}

.eyebrow {
  font-size: 12px;
  letter-spacing: 0.16em;
  color: var(--text-faint);
  margin-bottom: 8px;
}

.head h1 {
  font-size: 26px;
  margin-bottom: 10px;
}

.sub {
  max-width: 720px;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-dim);
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.range-chips {
  display: inline-flex;
  gap: 4px;
  padding: 4px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
}

.range-chip {
  height: 28px;
  padding: 0 12px;
  border-radius: 99px;
  font-size: 12px;
  color: var(--text-dim);
  transition: color 0.2s, background 0.2s;
}

.range-chip:hover {
  color: var(--text);
}

.range-chip.active {
  color: #080a14;
  font-weight: 700;
  background: linear-gradient(115deg, #a5e5ff, #d8caff);
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.stat-card {
  border-radius: 16px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.stat-card em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-dim);
}

.stat-card strong {
  font-size: 22px;
  font-variant-numeric: tabular-nums;
}

.stat-card .faint {
  font-size: 11.5px;
}

.panel {
  border-radius: 20px;
  padding: 18px 20px;
  margin-bottom: 16px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
}

.panel-head h2 {
  font-size: 16px;
}

/* 收入构成（SRS ADM-01） */
.revenue-title {
  display: flex;
  align-items: baseline;
  gap: 10px;
  flex-wrap: wrap;
}

.revenue-chips {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 8px;
}

.revenue-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.revenue-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.revenue-line {
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 13px;
}

.revenue-name {
  min-width: 76px;
  color: var(--text-dim);
}

.revenue-amount {
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}

.revenue-percent {
  margin-left: auto;
  color: var(--text-faint);
  font-variant-numeric: tabular-nums;
}

.revenue-bar {
  height: 8px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.06);
  overflow: hidden;
}

.revenue-bar span {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: linear-gradient(90deg, #a5e5ff, #d8caff);
  transition: width 0.3s var(--ease, ease);
}

.revenue-note {
  font-size: 11.5px;
  color: var(--text-faint);
}

.revenue-foot {
  margin-top: 12px;
  font-size: 11.5px;
  line-height: 1.6;
}

.empty-revenue {
  padding: 18px 0;
}

@media (max-width: 720px) {
  .revenue-line {
    flex-wrap: wrap;
  }

  .revenue-percent {
    margin-left: 0;
  }
}

.total-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}

.total-item {
  padding: 12px 14px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line-soft);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.total-item em {
  font-style: normal;
  font-size: 11.5px;
  color: var(--text-dim);
}

.total-item strong {
  font-size: 17px;
  font-variant-numeric: tabular-nums;
}

.trend-bars {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  height: 170px;
  padding-top: 10px;
}

.trend-item {
  flex: 1;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  gap: 5px;
}

.trend-count {
  font-size: 11px;
  color: var(--text-faint);
}

.trend-bar {
  width: 100%;
  max-width: 46px;
  border-radius: 8px 8px 4px 4px;
  background: var(--accent-gradient);
  transition: height 0.4s var(--ease);
}

.trend-date {
  font-size: 11.5px;
  color: var(--text-faint);
}

.trend-meta {
  font-size: 10.5px;
  color: var(--text-faint);
  text-align: center;
}

.bottom-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.todo-list,
.top-list {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
}

.todo-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-radius: 10px;
  color: var(--text-dim);
  transition: background 0.2s, color 0.2s;
}

.todo-link:hover {
  background: rgba(255, 255, 255, 0.06);
  color: var(--text);
}

.todo-link em {
  font-style: normal;
  font-weight: 700;
  color: #f5d76e;
}

.top-list li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--line-soft);
}

.top-list li:last-child {
  border-bottom: none;
}

.rank {
  width: 20px;
  color: var(--text-faint);
  font-size: 12px;
}

.top-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.top-list em {
  font-style: normal;
  color: var(--text-faint);
  font-size: 12px;
}

@media (max-width: 960px) {
  .stat-grid,
  .total-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .bottom-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .admin-dashboard {
    padding-left: 16px;
    padding-right: 16px;
  }

  .trend-bars {
    gap: 6px;
    height: 140px;
  }

  .trend-meta {
    display: none;
  }
}
</style>
