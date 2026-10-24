<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { commentApi } from '@/api/comment'
import { musicApi } from '@/api/music'
import { formatCount } from '@/utils/format'
import AppIcon from '@/components/AppIcon.vue'
import EmptyState from '@/components/EmptyState.vue'

const router = useRouter()

const loading = ref(true)
const error = ref('')
/** 热门讨论：[{ song, commentCount }] */
const discussions = ref([])
/** 没有任何讨论时的兜底：全站热歌 */
const fallbackSongs = ref([])

const totalComments = computed(() =>
  discussions.value.reduce((sum, item) => sum + (Number(item?.commentCount) || 0), 0)
)

async function loadFallbackSongs() {
  try {
    const list = await musicApi.hot(10)
    fallbackSongs.value = Array.isArray(list) ? list : []
  } catch {
    fallbackSongs.value = []
  }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const list = await commentApi.hotSongs(10)
    discussions.value = (Array.isArray(list) ? list : []).filter((item) => item && item.song)
    if (!discussions.value.length) await loadFallbackSongs()
  } catch (e) {
    error.value = e?.message || '热门讨论加载失败'
    discussions.value = []
    await loadFallbackSongs()
  } finally {
    loading.value = false
  }
}

function openSong(id) {
  if (id === null || id === undefined) return
  router.push(`/song/${id}`)
}

onMounted(load)
</script>

<template>
  <div class="forum-page page">
    <div class="container">
      <header class="forum-head fade-up">
        <p class="forum-eyebrow">COMMUNITY · 声波星群</p>
        <h1>歌曲论坛</h1>
        <p class="forum-desc">每首歌都是一座小宇宙，留下你的乐评。</p>
        <div class="forum-stats">
          <div class="forum-stat">
            <strong>{{ discussions.length }}</strong>
            <span>首歌曲被讨论</span>
          </div>
          <i class="stat-line" />
          <div class="forum-stat">
            <strong>{{ formatCount(totalComments) }}</strong>
            <span>条乐评</span>
          </div>
        </div>
      </header>

      <div v-if="loading" class="forum-list">
        <div v-for="i in 6" :key="i" class="skeleton forum-skeleton" />
      </div>

      <template v-else>
        <p v-if="error" class="forum-error">
          热门讨论暂时加载失败，先去全站热歌留下第一条乐评吧。
          <button class="forum-retry" @click="load">重试</button>
        </p>

        <section v-if="discussions.length" class="forum-section">
          <div class="section-head">
            <div>
              <h2 class="section-title">热门讨论</h2>
              <p class="section-sub">评论数最多的歌曲，正在等待你的声音</p>
            </div>
            <span class="forum-badge">
              <AppIcon name="message" :size="13" />
              {{ discussions.length }} 个讨论
            </span>
          </div>

          <div class="discuss-list">
            <button
              v-for="(item, index) in discussions"
              :key="item.song.id"
              class="discuss-row glass"
              @click="openSong(item.song.id)"
            >
              <span class="discuss-rank">{{ String(index + 1).padStart(2, '0') }}</span>
              <span class="discuss-cover">
                <img :src="item.song.coverUrl" :alt="item.song.title" loading="lazy" />
              </span>
              <span class="discuss-main">
                <strong>{{ item.song.title }}</strong>
                <em>{{ item.song.artistName }}</em>
              </span>
              <span class="discuss-count">
                <AppIcon name="message" :size="14" />
                <span class="count-num">{{ formatCount(item.commentCount) }}</span>
                <span class="count-label">条乐评</span>
              </span>
              <span class="discuss-go"><AppIcon name="chevron-right" :size="18" /></span>
            </button>
          </div>
        </section>

        <section v-else class="forum-section">
          <div class="section-head">
            <div>
              <h2 class="section-title">全站热歌</h2>
              <p class="section-sub">还没有人留下乐评，从这些热歌开始，去发表第一条乐评</p>
            </div>
          </div>

          <div v-if="fallbackSongs.length" class="discuss-list">
            <button
              v-for="(song, index) in fallbackSongs"
              :key="song.id"
              class="discuss-row glass"
              @click="openSong(song.id)"
            >
              <span class="discuss-rank">{{ String(index + 1).padStart(2, '0') }}</span>
              <span class="discuss-cover">
                <img :src="song.coverUrl" :alt="song.title" loading="lazy" />
              </span>
              <span class="discuss-main">
                <strong>{{ song.title }}</strong>
                <em>{{ song.artistName }}</em>
              </span>
              <span class="discuss-count first">
                <AppIcon name="sparkles" :size="14" />
                <span class="count-label">去发表第一条乐评</span>
              </span>
              <span class="discuss-go"><AppIcon name="chevron-right" :size="18" /></span>
            </button>
          </div>

          <EmptyState
            v-else
            icon="message"
            title="暂时没有可展示的歌曲"
            description="曲库还在加载或网络异常，稍后再来看看吧。"
          >
            <button class="btn btn-primary btn-sm" @click="load">刷新</button>
          </EmptyState>
        </section>

        <p class="forum-foot faint">
          <AppIcon name="sparkles" :size="13" />
          乐评会被所有星友看见，友善发言，让每首歌都被温柔以待。
        </p>
      </template>
    </div>
  </div>
</template>

<style scoped>
.forum-head {
  padding: 20px 0 34px;
  border-bottom: 1px solid var(--line);
}

.forum-eyebrow {
  font-size: 10.5px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.forum-head h1 {
  margin-top: 14px;
  font-size: clamp(28px, 3.6vw, 42px);
  font-weight: 800;
  letter-spacing: -0.02em;
  background: linear-gradient(180deg, #ffffff 10%, #cfe4ff 55%, #a7b8e8 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.forum-desc {
  margin-top: 12px;
  font-size: 13.5px;
  color: var(--text-dim);
  letter-spacing: 0.02em;
}

.forum-stats {
  margin-top: 22px;
  display: inline-flex;
  align-items: center;
  gap: 22px;
  padding: 12px 22px;
  border-radius: 99px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.028);
}

.forum-stat {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.forum-stat strong {
  font-size: 19px;
  font-weight: 800;
  background: var(--accent-gradient);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  font-variant-numeric: tabular-nums;
}

.forum-stat span {
  font-size: 11.5px;
  color: var(--text-faint);
}

.stat-line {
  width: 1px;
  height: 16px;
  background: var(--line);
}

.forum-section {
  margin-top: 40px;
}

.forum-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 13px;
  border-radius: 99px;
  font-size: 11.5px;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.1);
  border: 1px solid rgba(125, 211, 252, 0.25);
  flex-shrink: 0;
}

.forum-error {
  margin-top: 28px;
  font-size: 12.5px;
  color: #fca5a5;
  padding: 14px 18px;
  border-radius: 14px;
  border: 1px dashed rgba(248, 113, 113, 0.35);
  background: rgba(248, 113, 113, 0.06);
}

.forum-retry {
  margin-left: 8px;
  font-size: 12px;
  color: var(--cyan);
  text-decoration: underline;
}

.forum-list {
  margin-top: 30px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.forum-skeleton {
  height: 76px;
  border-radius: 16px;
}

.discuss-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.discuss-row {
  display: grid;
  grid-template-columns: 34px 52px minmax(0, 1fr) auto 26px;
  align-items: center;
  gap: 14px;
  padding: 12px 18px;
  width: 100%;
  text-align: left;
  background: rgba(255, 255, 255, 0.028);
  border-radius: 16px;
  transition: transform 0.25s var(--ease), border-color 0.25s, background 0.25s;
}

.discuss-row:hover {
  transform: translateY(-2px);
  border-color: rgba(167, 139, 250, 0.38);
  background: rgba(255, 255, 255, 0.05);
  box-shadow: 0 20px 46px -32px rgba(167, 139, 250, 0.7);
}

.discuss-rank {
  font-size: 15px;
  font-weight: 700;
  font-style: italic;
  color: var(--text-faint);
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.discuss-row:nth-child(1) .discuss-rank {
  color: #fda4af;
  text-shadow: 0 0 18px rgba(244, 114, 182, 0.6);
}

.discuss-row:nth-child(2) .discuss-rank {
  color: #c4b5fd;
}

.discuss-row:nth-child(3) .discuss-rank {
  color: #93c5fd;
}

.discuss-cover {
  width: 52px;
  height: 52px;
  border-radius: 11px;
  overflow: hidden;
  background: rgba(255, 255, 255, 0.05);
}

.discuss-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.4s var(--ease);
}

.discuss-row:hover .discuss-cover img {
  transform: scale(1.06);
}

.discuss-main {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.discuss-main strong {
  font-size: 14.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.discuss-main em {
  font-style: normal;
  font-size: 12px;
  color: var(--text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.discuss-count {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 12px;
  border-radius: 99px;
  font-size: 11.5px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  white-space: nowrap;
}

.discuss-count.first {
  color: var(--violet);
  border-color: rgba(167, 139, 250, 0.3);
  background: rgba(167, 139, 250, 0.08);
  max-width: 190px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.discuss-go {
  display: grid;
  place-items: center;
  color: var(--text-faint);
  transition: color 0.2s, transform 0.2s;
}

.discuss-row:hover .discuss-go {
  color: var(--cyan);
  transform: translateX(3px);
}

.forum-foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 46px;
  font-size: 12px;
}

@media (max-width: 640px) {
  .forum-head {
    padding: 12px 0 24px;
  }

  .forum-head h1 {
    margin-top: 10px;
    font-size: 28px;
  }

  .forum-desc {
    margin-top: 10px;
    font-size: 12.5px;
  }

  .forum-stats {
    margin-top: 16px;
    gap: 14px;
    padding: 10px 16px;
    width: 100%;
    justify-content: space-between;
  }

  .forum-stat strong {
    font-size: 16px;
  }

  .forum-section {
    margin-top: 28px;
  }

  .forum-badge {
    height: 26px;
    padding: 0 10px;
    font-size: 10.5px;
  }

  .discuss-row {
    grid-template-columns: 46px minmax(0, 1fr) auto;
    gap: 12px;
    padding: 10px 12px;
  }

  .discuss-rank,
  .discuss-go {
    display: none;
  }

  .discuss-cover {
    width: 46px;
    height: 46px;
    border-radius: 10px;
  }

  .discuss-main strong {
    font-size: 13.5px;
  }

  .discuss-main em {
    font-size: 11.5px;
  }

  .discuss-count {
    height: 30px;
    padding: 0 10px;
    font-size: 11px;
  }

  .discuss-count .count-label {
    display: none;
  }

  .discuss-count.first {
    display: none;
  }

  .forum-foot {
    margin-top: 30px;
    padding: 0 12px;
    font-size: 11px;
    line-height: 1.7;
    text-align: center;
  }
}
</style>
