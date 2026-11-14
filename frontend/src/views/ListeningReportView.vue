<script setup>
import { computed, onMounted, ref } from 'vue'
import http from '@/api/http'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'
import { formatCount } from '@/utils/format'

const toast = useToastStore()
const loading = ref(true)
const report = ref(null)
const achievements = ref([])
/** SVC-10：往期周报快照 */
const history = ref([])

const hasReport = computed(() => (report.value?.playCount || 0) > 0)
const maxDaily = computed(() => Math.max(1, ...(report.value?.daily || []).map((d) => d.count)))

const milestoneText = (metric) =>
  ({
    PLAY_COUNT: '播放次数',
    LISTEN_MINUTES: '收听分钟',
    FAVORITE_COUNT: '收藏歌曲',
    COMMENT_COUNT: '发表乐评',
    GENRE_COUNT: '听过曲风',
    ARTIST_COUNT: '听过歌手'
  }[metric] || metric)

async function load() {
  loading.value = true
  try {
    const [weekly, list, past] = await Promise.all([
      http.get('/library/report/weekly'),
      http.get('/library/achievements'),
      http.get('/library/report/history', { params: { limit: 52 } })
    ])
    report.value = weekly
    achievements.value = list || []
    history.value = past || []
  } catch (e) {
    toast.error(e.message || '听歌报告加载失败')
  } finally {
    loading.value = false
  }
}

/**
 * 导出分享图（SRS REC-03）：把本周报告画成一张 1080x1440 的图，直接下载 PNG。
 * 纯 Canvas 绘制，不依赖任何后端或第三方库。
 */
async function exportShareImage() {
  const data = report.value
  if (!data || !hasReport.value) {
    toast.info('本周还没有听歌记录，先去听几首再来导出')
    return
  }
  const W = 1080
  const H = 1440
  const canvas = document.createElement('canvas')
  canvas.width = W
  canvas.height = H
  const ctx = canvas.getContext('2d')
  // 背景：深空紫蓝渐变
  const bg = ctx.createLinearGradient(0, 0, W, H)
  bg.addColorStop(0, '#120b22')
  bg.addColorStop(0.55, '#1b1440')
  bg.addColorStop(1, '#0d1026')
  ctx.fillStyle = bg
  ctx.fillRect(0, 0, W, H)

  // 光晕
  const glow = ctx.createRadialGradient(W * 0.8, 180, 20, W * 0.8, 180, 620)
  glow.addColorStop(0, 'rgba(240, 178, 60, 0.28)')
  glow.addColorStop(1, 'rgba(240, 178, 60, 0)')
  ctx.fillStyle = glow
  ctx.fillRect(0, 0, W, H)

  ctx.textBaseline = 'top'
  ctx.fillStyle = 'rgba(240, 232, 255, 0.62)'
  ctx.font = '600 30px "PingFang SC", "Microsoft YaHei", sans-serif'
  ctx.fillText('FANTASY MUSIC · 听歌报告', 80, 96)

  ctx.fillStyle = '#f4ecff'
  ctx.font = '700 76px "PingFang SC", "Microsoft YaHei", sans-serif'
  ctx.fillText('这一周，我听成了这样', 80, 150)

  ctx.fillStyle = 'rgba(240, 232, 255, 0.55)'
  ctx.font = '400 30px "PingFang SC", "Microsoft YaHei", sans-serif'
  ctx.fillText(`${(data.startDate || '').slice(0, 10)} ~ ${(data.endDate || '').slice(0, 10)}`, 80, 258)

  // 四个核心数字
  const stats = [
    { label: '收听时长', value: `${formatCount(data.totalMinutes)} 分钟` },
    { label: '播放次数', value: `${formatCount(data.playCount)} 次` },
    { label: '完整听完', value: `${formatCount(data.completedCount)} 首` },
    { label: '听过歌曲 / 歌手', value: `${data.uniqueSongs || 0} / ${data.uniqueArtists || 0}` }
  ]
  stats.forEach((item, i) => {
    const col = i % 2
    const row = Math.floor(i / 2)
    const x = 80 + col * 470
    const y = 360 + row * 200
    ctx.fillStyle = 'rgba(255, 255, 255, 0.05)'
    ctx.beginPath()
    ctx.roundRect(x, y, 430, 168, 28)
    ctx.fill()
    ctx.fillStyle = 'rgba(240, 232, 255, 0.55)'
    ctx.font = '400 28px "PingFang SC", "Microsoft YaHei", sans-serif'
    ctx.fillText(item.label, x + 34, y + 32)
    ctx.fillStyle = '#ffe9a8'
    ctx.font = '700 54px "PingFang SC", "Microsoft YaHei", sans-serif'
    ctx.fillText(item.value, x + 34, y + 84)
  })

  // Top 曲风 / 歌手
  const blocks = [
    { title: '常听曲风', list: (data.topGenres || []).slice(0, 5), unit: '次' },
    { title: '常听歌手', list: (data.topArtists || []).slice(0, 5), unit: '次' }
  ]
  blocks.forEach((block, bi) => {
    const x = 80 + bi * 470
    const y = 800
    ctx.fillStyle = 'rgba(240, 232, 255, 0.7)'
    ctx.font = '600 34px "PingFang SC", "Microsoft YaHei", sans-serif'
    ctx.fillText(block.title, x, y)
    let cy = y + 64
    if (!block.list.length) {
      ctx.fillStyle = 'rgba(240, 232, 255, 0.4)'
      ctx.font = '400 26px "PingFang SC", "Microsoft YaHei", sans-serif'
      ctx.fillText('暂无数据', x, cy)
      return
    }
    block.list.forEach((item, idx) => {
      ctx.fillStyle = 'rgba(240, 232, 255, 0.86)'
      ctx.font = '400 30px "PingFang SC", "Microsoft YaHei", sans-serif'
      ctx.fillText(`${idx + 1}. ${item.name || '未知'}`, x, cy)
      ctx.fillStyle = 'rgba(240, 232, 255, 0.45)'
      ctx.font = '400 26px "PingFang SC", "Microsoft YaHei", sans-serif'
      const txt = `${item.count || 0} ${block.unit}`
      ctx.fillText(txt, x + 430 - ctx.measureText(txt).width - 8, cy + 3)
      cy += 74
    })
  })

  ctx.fillStyle = 'rgba(240, 232, 255, 0.42)'
  ctx.font = '400 26px "PingFang SC", "Microsoft YaHei", sans-serif'
  ctx.fillText('幻乐 Fantasy Music · 每周收听报告', 80, H - 96)

  const link = document.createElement('a')
  link.download = `幻乐听歌报告-${(data.startDate || '').slice(0, 10)}.png`
  link.href = canvas.toDataURL('image/png')
  link.click()
  toast.success('分享图已导出，可直接发到社交平台')
}
function unlockedCount() {
  return achievements.value.filter((a) => a.unlocked).length
}

onMounted(load)
</script>

<template>
  <div class="report-page page">
    <header class="head">
      <div>
        <p class="eyebrow">LISTENING · 听歌报告</p>
        <h1>我的听歌报告</h1>
        <p class="sub">最近 7 天的收听数据与成就进度，记录你和音乐一起走过的日子</p>
      </div>
      <button class="btn btn-ghost btn-sm report-export" :disabled="!hasReport" @click="exportShareImage">
        <AppIcon name="upload" :size="14" />
        导出分享图
      </button>
    </header>

    <p v-if="loading" class="placeholder">加载中…</p>

    <template v-else>
      <!-- 周报概览 -->
      <section class="stat-grid">
        <div class="stat-card glass">
          <em>收听时长</em>
          <strong>{{ formatCount(report?.totalMinutes) }}<span class="unit">分钟</span></strong>
        </div>
        <div class="stat-card glass">
          <em>播放次数</em>
          <strong>{{ formatCount(report?.playCount) }}</strong>
        </div>
        <div class="stat-card glass">
          <em>完整听完</em>
          <strong>{{ formatCount(report?.completedCount) }}</strong>
        </div>
        <div class="stat-card glass">
          <em>听过的歌 / 歌手</em>
          <strong>{{ report?.uniqueSongs || 0 }} / {{ report?.uniqueArtists || 0 }}</strong>
        </div>
      </section>

      <section v-if="!hasReport" class="panel glass">
        <EmptyState
          icon="music"
          title="这周还没有听歌记录"
          description="去发现页听听歌，下周这里就会出现你的收听报告与成就进度"
        >
          <router-link to="/" class="btn btn-primary btn-sm">去发现音乐</router-link>
        </EmptyState>
      </section>

      <template v-else>
        <!-- 每日分布 -->
        <section class="panel glass">
          <header class="panel-head">
            <h2>本周每日收听</h2>
            <span class="faint">{{ report.startDate }} ~ {{ report.endDate }}</span>
          </header>
          <div class="daily-bars">
            <div v-for="day in report.daily" :key="day.date" class="daily-item">
              <span class="daily-count">{{ day.count || '' }}</span>
              <div class="daily-bar" :style="{ height: Math.max(6, Math.round((day.count / maxDaily) * 100)) + '%' }" />
              <span class="daily-date">{{ day.date.slice(5) }}</span>
            </div>
          </div>
        </section>

        <div class="top-grid">
          <section class="panel glass">
            <header class="panel-head"><h2>常听曲风</h2></header>
            <ul class="rank-list">
              <li v-for="item in report.topGenres" :key="item.name">
                <span>{{ item.name }}</span>
                <em>{{ item.count }} 次</em>
              </li>
            </ul>
            <p v-if="!report.topGenres.length" class="faint">暂无数据</p>
          </section>

          <section class="panel glass">
            <header class="panel-head"><h2>常听歌手</h2></header>
            <ul class="rank-list">
              <li v-for="item in report.topArtists" :key="item.name">
                <span>{{ item.name }}</span>
                <em>{{ item.count }} 次</em>
              </li>
            </ul>
            <p v-if="!report.topArtists.length" class="faint">暂无数据</p>
          </section>

          <section class="panel glass">
            <header class="panel-head"><h2>单曲循环</h2></header>
            <ul class="rank-list">
              <li v-for="item in report.topSongs" :key="item.songId">
                <span>{{ item.title }}<em class="faint"> · {{ item.artistName || '未知歌手' }}</em></span>
                <em>{{ item.count }} 次</em>
              </li>
            </ul>
            <p v-if="!report.topSongs.length" class="faint">暂无数据</p>
          </section>
        </div>
      </template>

      <!-- 往期周报（SVC-10：周报快照） -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>往期周报</h2>
          <span class="faint">共 {{ history.length }} 期</span>
        </header>
        <ul class="rank-list">
          <li v-for="item in history" :key="item.weekStart">
            <span>{{ item.weekStart }} ~ {{ item.weekEnd }}</span>
            <em>{{ item.playCount }} 次 · {{ item.totalMinutes }} 分钟</em>
          </li>
        </ul>
        <p v-if="!history.length" class="faint">还没有历史周报，打开本页会自动生成当周快照</p>
      </section>

      <!-- 成就墙 -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>听歌成就</h2>
          <span class="faint">已解锁 {{ unlockedCount() }} / {{ achievements.length }}</span>
        </header>
        <div class="achievement-grid">
          <article
            v-for="item in achievements"
            :key="item.id"
            class="achievement-card"
            :class="{ unlocked: item.unlocked }"
          >
            <span class="achievement-icon"><AppIcon :name="item.icon || 'star'" :size="20" /></span>
            <div class="achievement-meta">
              <strong>{{ item.name }}</strong>
              <p>{{ item.description }}</p>
              <div class="achievement-progress">
                <div
                  class="achievement-progress-bar"
                  :style="{ width: Math.min(100, Math.round(((item.progress || 0) / Math.max(item.threshold, 1)) * 100)) + '%' }"
                />
              </div>
              <span class="faint">
                {{ item.unlocked ? '已解锁' : `${item.progress || 0} / ${item.threshold} ${milestoneText(item.metric)}` }}
              </span>
            </div>
          </article>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.report-page {
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  margin-bottom: 20px;
}

.eyebrow {
  font-size: 12px;
  letter-spacing: 0.16em;
  color: var(--text-faint);
  margin-bottom: 8px;
}

.head h1 {
  font-size: 28px;
  margin-bottom: 10px;
}

.sub {
  font-size: 13px;
  color: var(--text-dim);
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

.unit {
  font-size: 12px;
  color: var(--text-faint);
  margin-left: 4px;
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

.daily-bars {
  display: flex;
  align-items: flex-end;
  gap: 12px;
  height: 160px;
  padding-top: 10px;
}

.daily-item {
  flex: 1;
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.daily-count {
  font-size: 11px;
  color: var(--text-faint);
}

.daily-bar {
  width: 100%;
  max-width: 46px;
  border-radius: 8px 8px 4px 4px;
  background: var(--accent-gradient);
  transition: height 0.4s var(--ease);
}

.daily-date {
  font-size: 11.5px;
  color: var(--text-faint);
}

.top-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.rank-list {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
}

.rank-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--line-soft);
}

.rank-list li:last-child {
  border-bottom: none;
}

.rank-list em {
  font-style: normal;
  color: var(--text-faint);
  font-size: 12px;
  white-space: nowrap;
}

.achievement-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 12px;
}

.achievement-card {
  display: flex;
  gap: 12px;
  padding: 14px;
  border-radius: 16px;
  border: 1px solid var(--line-soft);
  background: rgba(255, 255, 255, 0.03);
  opacity: 0.72;
}

.achievement-card.unlocked {
  opacity: 1;
  border-color: rgba(245, 215, 110, 0.4);
  background: linear-gradient(120deg, rgba(245, 215, 110, 0.12), rgba(255, 255, 255, 0.02));
}

.achievement-icon {
  width: 44px;
  height: 44px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
  flex-shrink: 0;
}

.achievement-card.unlocked .achievement-icon {
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a, #fbbf24);
}

.achievement-meta {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

.achievement-meta strong {
  font-size: 13.5px;
}

.achievement-meta p {
  font-size: 12px;
  color: var(--text-faint);
}

.achievement-progress {
  height: 5px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.08);
  overflow: hidden;
}

.achievement-progress-bar {
  height: 100%;
  border-radius: 99px;
  background: var(--accent-gradient);
}

@media (max-width: 960px) {
  .stat-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .top-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .report-page {
    padding-left: 16px;
    padding-right: 16px;
  }

  .daily-bars {
    gap: 6px;
    height: 130px;
  }
}

.report-page .head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
.report-export {
  margin-top: 6px;
  white-space: nowrap;
}</style>
