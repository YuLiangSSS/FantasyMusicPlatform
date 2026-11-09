<script setup>
import { computed, onMounted, ref } from 'vue'
import { libraryApi } from '@/api/library'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import EmptyState from '@/components/EmptyState.vue'

const toast = useToastStore()

const days = ref(7)
const loading = ref(false)
const stats = ref(null)
const preference = ref(null)
const prefLoading = ref(false)

const ctrText = computed(() => {
  const value = stats.value?.ctr
  return value === undefined || value === null ? '—' : `${value}%`
})

const songRows = computed(() => {
  const rows = stats.value?.songs || []
  return rows.map((row) => {
    const exposure = Number(row.exposure || 0)
    const clicks = Number(row.clicks || 0)
    return {
      songId: row.songId,
      exposure,
      clicks,
      ctr: exposure === 0 ? 0 : Math.round((clicks / exposure) * 10000) / 100
    }
  })
})

const genreEntries = computed(() => {
  const weights = preference.value?.genreWeights || {}
  return Object.entries(weights)
    .sort((a, b) => Number(b[1]) - Number(a[1]))
    .map(([name, weight]) => ({ name, weight }))
})

const maxWeight = computed(() => (genreEntries.value.length ? Number(genreEntries.value[0].weight) : 1))

async function loadStats() {
  loading.value = true
  try {
    stats.value = await libraryApi.recommendStats({ days: days.value })
  } catch (e) {
    stats.value = null
    toast.error(e.message || '推荐效果加载失败')
  } finally {
    loading.value = false
  }
}

async function loadPreference() {
  prefLoading.value = true
  try {
    preference.value = await libraryApi.myPreference()
  } catch (e) {
    preference.value = null
    toast.error(e.message || '偏好画像加载失败')
  } finally {
    prefLoading.value = false
  }
}

function changeDays(value) {
  days.value = value
  loadStats()
}

onMounted(async () => {
  await Promise.all([loadStats(), loadPreference()])
})
</script>

<template>
  <div class="admin-recommend page">
    <AdminNav />

    <header class="head">
      <div>
        <h1>推荐效果与偏好</h1>
        <p class="faint">
          SVC-10：曝光/点击/CTR 只统计真实推荐曝光，用户绕过推荐直接点播单独计入「直接点播」。
        </p>
      </div>
      <div class="head-actions">
        <button class="btn btn-ghost btn-sm" :class="{ active: days === 7 }" @click="changeDays(7)">近 7 天</button>
        <button class="btn btn-ghost btn-sm" :class="{ active: days === 30 }" @click="changeDays(30)">近 30 天</button>
        <button class="btn btn-ghost btn-sm" :disabled="loading" @click="loadStats">
          <AppIcon name="refresh" :size="14" />
          刷新
        </button>
      </div>
    </header>

    <section class="stat-grid">
      <div class="stat-card">
        <span class="stat-label">曝光</span>
        <strong>{{ stats?.exposure ?? '—' }}</strong>
        <span class="faint small">推荐卡片实际展示次数</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">点击</span>
        <strong>{{ stats?.clicks ?? '—' }}</strong>
        <span class="faint small">曝光后被点播的次数</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">CTR</span>
        <strong>{{ ctrText }}</strong>
        <span class="faint small">点击 / 曝光</span>
      </div>
      <div class="stat-card">
        <span class="stat-label">直接点播</span>
        <strong>{{ stats?.directClicks ?? '—' }}</strong>
        <span class="faint small">未经过推荐，不计入 CTR</span>
      </div>
    </section>

    <section class="panel">
      <div class="panel-head">
        <h2>单曲效果明细</h2>
        <span class="faint">按曝光倒序，最多 50 首</span>
      </div>

      <div v-if="loading" class="rows">
        <div v-for="i in 5" :key="i" class="skeleton row-skeleton" />
      </div>

      <div v-else-if="songRows.length" class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th>歌曲 ID</th>
              <th>曝光</th>
              <th>点击</th>
              <th>CTR</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in songRows" :key="row.songId">
              <td>#{{ row.songId }}</td>
              <td>{{ row.exposure }}</td>
              <td>{{ row.clicks }}</td>
              <td>{{ row.ctr }}%</td>
            </tr>
          </tbody>
        </table>
      </div>

      <EmptyState
        v-else
        icon="sparkles"
        title="还没有推荐数据"
        description="首页「猜你喜欢」每展示一批就会自动上报曝光，等有访问后这里就有数据了。"
      />
    </section>

    <section class="panel">
      <div class="panel-head">
        <h2>我的偏好画像</h2>
        <span class="faint">
          <template v-if="preference">近 {{ preference.windowDays }} 天 · 播放 {{ preference.playCount }} / 收藏 {{ preference.favoriteCount }}</template>
          <template v-else>—</template>
        </span>
      </div>

      <div v-if="prefLoading" class="rows">
        <div v-for="i in 3" :key="i" class="skeleton row-skeleton" />
      </div>

      <template v-else-if="preference">
        <div class="pref-top">
          <span class="pref-label">最常听曲风</span>
          <span class="pref-genre">{{ preference.topGenre || '暂无足够行为数据' }}</span>
        </div>
        <div v-if="genreEntries.length" class="weight-list">
          <div v-for="item in genreEntries" :key="item.name" class="weight-row">
            <span class="weight-name">{{ item.name }}</span>
            <div class="weight-bar">
              <i :style="{ width: Math.max(6, Math.round((item.weight / maxWeight) * 100)) + '%' }" />
            </div>
            <span class="weight-value">{{ item.weight }}</span>
          </div>
        </div>
        <p v-else class="faint">多听几首歌、收藏几首，就能算出你的曲风偏好。</p>
      </template>

      <EmptyState v-else icon="user" title="暂无偏好数据" description="偏好由播放与收藏行为计算，每天 03:20 自动重算。" />
    </section>
  </div>
</template>

<style scoped>
.admin-recommend {
  display: flex;
  flex-direction: column;
  gap: 18px;
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.head h1 {
  font-size: 24px;
  font-weight: 800;
  margin-bottom: 6px;
}

.head-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.head-actions .active {
  border-color: var(--accent);
  color: var(--accent);
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.stat-card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 14px 16px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--surface);
}

.stat-card strong {
  font-size: 24px;
  font-weight: 800;
  line-height: 1.2;
}

.stat-label {
  font-size: 12px;
  color: var(--text-dim);
}

.small {
  font-size: 11.5px;
}

.panel {
  border: 1px solid var(--line);
  border-radius: 16px;
  background: var(--surface);
  padding: 16px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
  gap: 12px;
  flex-wrap: wrap;
}

.panel-head h2 {
  font-size: 15px;
  font-weight: 700;
}

.rows {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.table-wrap {
  overflow-x: auto;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  min-width: 420px;
}

.table th {
  text-align: left;
  font-weight: 600;
  color: var(--text-dim);
  font-size: 12px;
  padding: 8px 10px;
  border-bottom: 1px solid var(--line);
}

.table td {
  padding: 9px 10px;
  border-bottom: 1px solid var(--line-soft);
}

.pref-top {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 12px;
}

.pref-label {
  font-size: 12px;
  color: var(--text-dim);
}

.pref-genre {
  font-size: 18px;
  font-weight: 800;
}

.weight-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.weight-row {
  display: grid;
  grid-template-columns: 90px 1fr 44px;
  align-items: center;
  gap: 10px;
  font-size: 12.5px;
}

.weight-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.weight-bar {
  height: 8px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.weight-bar i {
  display: block;
  height: 100%;
  border-radius: 99px;
  background: var(--accent-gradient);
}

.weight-value {
  text-align: right;
  color: var(--text-dim);
}

@media (max-width: 860px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
