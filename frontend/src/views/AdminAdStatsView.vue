<script setup>
import { computed, onMounted, ref } from 'vue'
import { adminAdApi } from '@/api/ads'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import EmptyState from '@/components/EmptyState.vue'

const toast = useToastStore()
const loading = ref(false)
const data = ref(null)

const rows = computed(() => data.value?.rows || [])
const weeklyMax = computed(() => Math.max(1, ...rows.value.map((row) => Number(row.weeklyPlays) || 0)))

async function load() {
  loading.value = true
  try {
    data.value = await adminAdApi.stats()
  } catch (e) {
    toast.error(e.message || '广告数据加载失败')
  } finally {
    loading.value = false
  }
}

function statusText(status) {
  return status === 'DISABLED' ? '已停用' : '投放中'
}

onMounted(load)
</script>

<template>
  <div class="admin-ad-stats page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 广告数据</p>
        <h1>广告播放数据</h1>
        <p class="sub">
          只有观看满 15 秒才计一次有效播放；未满 15 秒退出只记尝试、不计入播放量。本周统计口径为
          {{ data?.weekStart || '本周一' }} 起。
        </p>
      </div>
      <button class="btn btn-ghost btn-sm" :disabled="loading" @click="load">
        <AppIcon name="refresh" :size="14" />
        {{ loading ? '刷新中…' : '刷新数据' }}
      </button>
    </header>

    <AdminNav />

    <p v-if="loading && !data" class="placeholder">加载中…</p>

    <template v-else-if="data">
      <section class="stat-grid">
        <div class="stat-card glass">
          <em>累计有效播放</em>
          <strong>{{ data.totalPlays || 0 }}</strong>
          <span class="faint">满 15 秒的播放次数</span>
        </div>
        <div class="stat-card glass">
          <em>本周有效播放</em>
          <strong>{{ data.totalWeeklyPlays || 0 }}</strong>
          <span class="faint">{{ data.weekStart }} 起</span>
        </div>
        <div class="stat-card glass">
          <em>播放尝试</em>
          <strong>{{ data.totalAttempts || 0 }}</strong>
          <span class="faint">含未满 15 秒退出</span>
        </div>
        <div class="stat-card glass">
          <em>整体完播率</em>
          <strong>{{ data.completionRate || 0 }}%</strong>
          <span class="faint">有效播放 / 尝试</span>
        </div>
        <div class="stat-card glass">
          <em>广告点击</em>
          <strong>{{ data.totalClicks || 0 }}</strong>
          <span class="faint">点击详情次数</span>
        </div>
        <div class="stat-card glass">
          <em>整体 CTR</em>
          <strong>{{ data.ctr || 0 }}%</strong>
          <span class="faint">点击 / 播放尝试</span>
        </div>
        <div class="stat-card glass">
          <em>累计广告收入</em>
          <strong>¥{{ Number(data.totalRevenueYuan || 0).toFixed(2) }}</strong>
          <span class="faint">有效播放 × 0.1 元</span>
        </div>
      </section>

      <section class="panel glass">
        <header class="panel-head">
          <h2>每条广告的播放数据</h2>
          <span class="faint">共 {{ rows.length }} 条广告</span>
        </header>
        <EmptyState v-if="!rows.length" icon="gem" title="还没有广告" description="先在「广告管理」里上传广告视频" />
        <div v-else class="table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th>#</th>
                <th>广告</th>
                <th>状态</th>
                <th class="num">本周播放</th>
                <th class="num">累计播放</th>
                <th class="num">尝试</th>
                <th class="num">平均观看</th>
                <th class="num">完播率</th>
                <th class="num">点击</th>
                <th class="num">CTR</th>
                <th class="num">收入(元)</th>
                <th class="sm-hide">视频</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in rows" :key="row.adId">
                <td class="idx">{{ row.adId }}</td>
                <td>
                  <div class="ad-title">{{ row.title }}</div>
                  <div class="ad-meta faint">{{ row.adType }}</div>
                </td>
                <td>
                  <span class="status" :class="{ muted: row.status === 'DISABLED' }">{{ statusText(row.status) }}</span>
                </td>
                <td class="num">
                  <div class="weekly-cell">
                    <span>{{ row.weeklyPlays }}</span>
                    <span class="weekly-bar"><i :style="{ width: Math.round((row.weeklyPlays / weeklyMax) * 100) + '%' }" /></span>
                  </div>
                </td>
                <td class="num">{{ row.totalPlays }}</td>
                <td class="num">{{ row.attempts }}</td>
                <td class="num">{{ row.avgWatchedSeconds }}s</td>
                <td class="num">{{ row.completionRate }}%</td>
                <td class="num">{{ row.clicks || 0 }}</td>
                <td class="num">{{ row.ctr || 0 }}%</td>
                <td class="num">{{ Number(row.revenueYuan || 0).toFixed(2) }}</td>
                <td class="sm-hide">
                  <a v-if="row.videoUrl" :href="row.videoUrl" target="_blank" rel="noopener" class="video-link">查看</a>
                  <span v-else class="faint">仅图片</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.admin-ad-stats {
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
  max-width: 760px;
  font-size: 13px;
  line-height: 1.7;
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
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.stat-card em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
}

.stat-card strong {
  font-size: 24px;
}

.panel {
  border-radius: 20px;
  padding: 16px 18px 12px;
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

.table-wrap {
  overflow-x: auto;
}

.table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.table th,
.table td {
  padding: 11px 10px;
  text-align: left;
  border-bottom: 1px solid var(--line-soft);
  vertical-align: top;
}

.table th {
  font-size: 12px;
  color: var(--text-dim);
  font-weight: 600;
  white-space: nowrap;
}

.table tbody tr:last-child td {
  border-bottom: none;
}

.idx {
  width: 52px;
  color: var(--text-faint);
}

.num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.ad-title {
  font-weight: 600;
}

.ad-meta {
  font-size: 11.5px;
}

.status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
  white-space: nowrap;
}

.status.muted {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
}

.weekly-cell {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.weekly-bar {
  width: 64px;
  height: 6px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.weekly-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #a5e5ff, #d8caff);
}

.video-link {
  color: #a5e5ff;
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

@media (max-width: 960px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 720px) {
  .admin-ad-stats {
    padding-left: 16px;
    padding-right: 16px;
  }

  .sm-hide {
    display: none;
  }
}
</style>
