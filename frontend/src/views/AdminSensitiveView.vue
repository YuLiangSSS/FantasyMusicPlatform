<script setup>
import { onMounted, ref } from 'vue'
import { sensitiveApi } from '@/api/sensitive'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import EmptyState from '@/components/EmptyState.vue'

const toast = useToastStore()
const loading = ref(true)
const words = ref([])
const hits = ref([])
const newWord = ref('')
const adding = ref(false)
const hitsLoading = ref(false)

const sceneText = (scene) =>
  ({ COMMENT: '评论', MOMENT: '动态', PROFILE: '资料', MESSAGE: '私信' }[scene] || scene || '—')

async function loadWords() {
  loading.value = true
  try {
    words.value = (await sensitiveApi.words()) || []
  } catch (e) {
    toast.error(e.message || '敏感词加载失败')
  } finally {
    loading.value = false
  }
}

async function loadHits() {
  hitsLoading.value = true
  try {
    const page = await sensitiveApi.hits({ page: 1, size: 20 })
    hits.value = page?.records || []
  } catch (e) {
    toast.error(e.message || '命中记录加载失败')
  } finally {
    hitsLoading.value = false
  }
}

async function addWord() {
  const word = newWord.value.trim()
  if (!word) {
    toast.info('请输入敏感词')
    return
  }
  adding.value = true
  try {
    await sensitiveApi.addWord(word)
    toast.success(`已添加敏感词「${word}」`)
    newWord.value = ''
    await loadWords()
  } catch (e) {
    toast.error(e.message || '添加失败')
  } finally {
    adding.value = false
  }
}

async function removeWord(item) {
  try {
    await sensitiveApi.removeWord(item.id)
    toast.success(`已删除敏感词「${item.word}」`)
    await loadWords()
  } catch (e) {
    toast.error(e.message || '删除失败')
  }
}

function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

onMounted(() => {
  loadWords()
  loadHits()
})
</script>

<template>
  <div class="admin-sensitive page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 内容安全</p>
        <h1>敏感词管理</h1>
        <p class="sub">
          评论、私信、动态、昵称/简介在写入前都会过这里的词库；命中即拒绝并记录留痕。匹配做了归一化（忽略空格/符号），「敏 感 词」这类绕过写法同样会命中。
        </p>
      </div>
    </header>

    <AdminNav />

    <div class="grid">
      <!-- 词库 -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>词库</h2>
          <span class="faint">共 {{ words.length }} 个</span>
        </header>

        <div class="add-row">
          <input
            v-model="newWord"
            class="input"
            maxlength="40"
            placeholder="输入敏感词，如：赌博"
            @keyup.enter="addWord"
          />
          <button class="btn btn-primary btn-sm" :disabled="adding" @click="addWord">
            <AppIcon name="plus" :size="14" />
            添加
          </button>
        </div>

        <p v-if="loading" class="placeholder">加载中…</p>
        <EmptyState v-else-if="!words.length" icon="shield" title="词库为空" description="添加敏感词后，评论/私信/动态/资料会立即生效" />
        <ul v-else class="word-list">
          <li v-for="item in words" :key="item.id">
            <span class="word">{{ item.word }}</span>
            <button class="btn btn-ghost btn-xs danger" @click="removeWord(item)">
              <AppIcon name="trash" :size="13" />
              删除
            </button>
          </li>
        </ul>
      </section>

      <!-- 命中记录 -->
      <section class="panel glass">
        <header class="panel-head">
          <h2>命中记录</h2>
          <button class="btn btn-ghost btn-sm" :disabled="hitsLoading" @click="loadHits">
            <AppIcon name="refresh" :size="14" />
            刷新
          </button>
        </header>
        <p v-if="hitsLoading" class="placeholder">加载中…</p>
        <EmptyState v-else-if="!hits.length" icon="shield" title="暂无命中" description="内容都通过了词库校验" />
        <ul v-else class="hit-list">
          <li v-for="item in hits" :key="item.id">
            <div class="hit-top">
              <span class="status">{{ sceneText(item.scene) }}</span>
              <span class="word">{{ item.hitWord }}</span>
              <span class="faint">{{ formatTime(item.createTime) }}</span>
            </div>
            <p class="hit-excerpt">{{ item.excerpt || '—' }}</p>
            <span class="faint">用户 #{{ item.userId || '匿名' }}</span>
          </li>
        </ul>
      </section>
    </div>
  </div>
</template>

<style scoped>
.admin-sensitive {
  max-width: 1180px;
  margin: 0 auto;
  padding-left: 24px;
  padding-right: 24px;
}

.head {
  margin-bottom: 18px;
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

.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
}

.panel {
  border-radius: 20px;
  padding: 18px 20px;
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

.add-row {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
}

.add-row .input {
  flex: 1;
}

.word-list,
.hit-list {
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 420px;
  overflow-y: auto;
}

.word-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 12px;
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line-soft);
}

.word {
  font-weight: 600;
  font-size: 13px;
}

.hit-list li {
  padding: 10px 12px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.03);
  border: 1px solid var(--line-soft);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.hit-top {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}

.status {
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  color: #ffd9a8;
  background: rgba(251, 191, 36, 0.14);
}

.hit-excerpt {
  font-size: 12.5px;
  color: var(--text-dim);
  word-break: break-all;
}

.btn-xs {
  padding: 5px 10px;
  font-size: 12px;
}

.btn-xs.danger {
  color: #f9a8b4;
}

.placeholder {
  padding: 30px;
  text-align: center;
  color: var(--text-dim);
}

@media (max-width: 960px) {
  .grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .admin-sensitive {
    padding-left: 16px;
    padding-right: 16px;
  }
}
</style>
