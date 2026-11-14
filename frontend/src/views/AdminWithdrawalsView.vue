<script setup>
import { computed, onMounted, ref } from 'vue'
import { incomeApi } from '@/api/income'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import AdminNav from '@/components/AdminNav.vue'
import BaseModal from '@/components/BaseModal.vue'
import EmptyState from '@/components/EmptyState.vue'

const toast = useToastStore()

const tabs = [
  { value: '', label: '全部' },
  { value: 'PENDING', label: '待打款' },
  { value: 'PAID', label: '已打款' },
  { value: 'REJECTED', label: '已驳回' }
]

const activeTab = ref('PENDING')
const loading = ref(false)
const records = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const pages = computed(() => Math.max(1, Math.ceil(total.value / size)))

const settling = ref(false)
const settleMonth = ref(new Date().toISOString().slice(0, 7))

const rules = ref([])
const ruleRates = ref({})
const savingRule = ref('')
const previewOpen = ref(false)
const previewLoading = ref(false)
const preview = ref(null)

const handleOpen = ref(false)
const handleTarget = ref(null)
const handleNote = ref('')
const handling = ref(false)
const handleError = ref('')

const statusClass = (status) =>
  status === 'PENDING' ? 'pending' : status === 'PAID' ? 'paid' : 'rejected'
const statusText = (status) =>
  ({ PENDING: '待打款', PAID: '已打款', REJECTED: '已驳回' }[status] || status || '—')
const channelText = (channel) =>
  ({ ALIPAY: '支付宝', WXPAY: '微信', BANK: '银行卡' }[channel] || channel || '—')

async function load() {
  loading.value = true
  try {
    const data = await incomeApi.adminWithdrawals({ status: activeTab.value || undefined, page: page.value, size })
    records.value = data?.records || []
    total.value = data?.total || 0
  } catch (e) {
    toast.error(e.message || '提现列表加载失败')
  } finally {
    loading.value = false
  }
}

function switchTab(value) {
  activeTab.value = value
  page.value = 1
  load()
}

function prevPage() {
  if (page.value <= 1) return
  page.value -= 1
  load()
}

function nextPage() {
  if (page.value >= pages.value) return
  page.value += 1
  load()
}

async function runSettlement() {
  settling.value = true
  try {
    const data = await incomeApi.runSettlement(settleMonth.value)
    const memberPool = data?.membership?.poolCoins || 0
    const adPool = data?.ad?.poolCoins || 0
    toast.success(
      `结算完成：${data?.month || ''} 共 ${data?.count || 0} 笔 / ${data?.coins || 0} 星币（会员费分成 ${memberPool}、广告分成 ${adPool}，新生成 ${data?.generated || 0} 笔）`
    )
    await load()
  } catch (e) {
    toast.error(e?.message || '结算失败')
  } finally {
    settling.value = false
  }
}

async function loadRules() {
  try {
    const data = await incomeApi.shareRules()
    rules.value = data || []
    ruleRates.value = Object.fromEntries((data || []).map((rule) => [rule.ruleType, rule.ratePercent]))
  } catch (e) {
    toast.error(e.message || '分成规则加载失败')
  }
}

async function saveRule(rule) {
  const rate = Number(ruleRates.value[rule.ruleType])
  if (!Number.isInteger(rate) || rate < 0 || rate > 100) {
    toast.error('分成比例需为 0~100 的整数')
    return
  }
  savingRule.value = rule.ruleType
  try {
    await incomeApi.updateShareRule(rule.ruleType, { ratePercent: rate, description: rule.description })
    toast.success(`${rule.ruleName}已调整为 ${rate}%`)
    await loadRules()
  } catch (e) {
    toast.error(e.message || '分成规则保存失败')
  } finally {
    savingRule.value = ''
  }
}

async function openPreview() {
  previewOpen.value = true
  previewLoading.value = true
  try {
    preview.value = await incomeApi.settlementPreview(settleMonth.value)
  } catch (e) {
    preview.value = null
    toast.error(e.message || '结算预览失败')
  } finally {
    previewLoading.value = false
  }
}

function openHandle(record) {
  handleTarget.value = record
  handleNote.value = ''
  handleError.value = ''
  handleOpen.value = true
}

async function submitHandle(action) {
  if (!handleTarget.value) return
  handling.value = true
  handleError.value = ''
  try {
    await incomeApi.handle(handleTarget.value.id, { action, note: handleNote.value.trim() || null })
    toast.success(action === 'PAY' ? '已标记打款完成' : '提现已驳回，额度已释放')
    handleOpen.value = false
    handleTarget.value = null
    await load()
  } catch (e) {
    handleError.value = e.message || '处理失败'
  } finally {
    handling.value = false
  }
}

function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

onMounted(() => {
  load()
  loadRules()
})
</script>

<template>
  <div class="admin-withdrawals page">
    <header class="head">
      <div>
        <p class="eyebrow">ADMIN · 收益结算</p>
        <h1>提现审核</h1>
        <p class="sub">歌手按 1000 / 5000 / 10000 星币三档申请提现（≈ 7 / 40 / 90 元），仅已结算收益可提；打款完成后收益转为已提现。</p>
      </div>
      <div class="settle-box">
        <label class="settle-field">
          <span class="faint">结算账期</span>
          <input v-model="settleMonth" class="input" type="month" />
        </label>
        <button class="btn btn-primary btn-sm" :disabled="settling" @click="runSettlement">
          <AppIcon name="refresh" :size="14" />
          {{ settling ? '结算中…' : '执行结算' }}
        </button>
      </div>
    </header>

    <AdminNav />

    <section class="rules-panel glass">
      <div class="rules-head">
        <div>
          <p class="block-title">收益分成规则</p>
          <p class="sub-sm">打赏、购曲实时按比例入账；会员费与广告收入在月度结算时按「会员收听 / 全站播放」占比平分给歌手。</p>
        </div>
        <button class="btn btn-ghost btn-sm" @click="openPreview">
          <AppIcon name="chart" :size="14" />
          结算预览
        </button>
      </div>
      <div class="rules-grid">
        <div v-for="rule in rules" :key="rule.ruleType" class="rule-item">
          <div class="rule-text">
            <strong>{{ rule.ruleName }}</strong>
            <p class="detail">{{ rule.description || '—' }}</p>
          </div>
          <label class="rate-field">
            <input v-model="ruleRates[rule.ruleType]" class="input rate-input" type="number" min="0" max="100" />
            <span>%</span>
          </label>
          <button class="btn btn-ghost btn-xs" :disabled="savingRule === rule.ruleType" @click="saveRule(rule)">
            {{ savingRule === rule.ruleType ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>
    </section>

    <nav class="tabs">
      <button
        v-for="tab in tabs"
        :key="tab.value"
        class="tab"
        :class="{ active: activeTab === tab.value }"
        @click="switchTab(tab.value)"
      >
        {{ tab.label }}
      </button>
    </nav>

    <section class="panel glass">
      <p v-if="loading" class="placeholder">加载中…</p>
      <EmptyState
        v-else-if="!records.length"
        icon="gem"
        title="没有提现申请"
        :description="activeTab === 'PENDING' ? '当前没有待打款的提现申请' : '该状态下暂无记录'"
      />
      <div v-else class="table-wrap">
        <table class="table">
          <thead>
            <tr>
              <th class="idx">#</th>
              <th>申请时间</th>
              <th class="num">星币</th>
              <th class="num">金额</th>
              <th>渠道</th>
              <th class="sm-hide">账户</th>
              <th>状态</th>
              <th class="ops">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="record in records" :key="record.id">
              <td class="idx">{{ record.id }}</td>
              <td>{{ formatTime(record.createTime) }}</td>
              <td class="num">{{ record.coins }}</td>
              <td class="num">¥{{ record.amountYuan }}</td>
              <td>{{ channelText(record.channel) }}</td>
              <td class="sm-hide">{{ record.account || '—' }}</td>
              <td>
                <span class="status" :class="statusClass(record.status)">{{ statusText(record.status) }}</span>
                <p v-if="record.note" class="detail">{{ record.note }}</p>
              </td>
              <td class="ops">
                <button v-if="record.status === 'PENDING'" class="btn btn-primary btn-xs" @click="openHandle(record)">
                  处理
                </button>
                <span v-else class="faint">{{ formatTime(record.handleTime) }}</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <footer v-if="total > size" class="pager">
        <button class="btn btn-ghost btn-sm" :disabled="page <= 1" @click="prevPage">上一页</button>
        <span class="faint">{{ page }} / {{ pages }} · 共 {{ total }} 条</span>
        <button class="btn btn-ghost btn-sm" :disabled="page >= pages" @click="nextPage">下一页</button>
      </footer>
    </section>

    <BaseModal v-model="handleOpen" title="处理提现" subtitle="打款完成后收益转为已提现；驳回会释放额度" width="520px">
      <div v-if="handleTarget" class="handle-body">
        <dl class="info">
          <div><dt>申请人</dt><dd>#{{ handleTarget.userId }}</dd></div>
          <div><dt>歌手ID</dt><dd>#{{ handleTarget.singerId }}</dd></div>
          <div><dt>提现</dt><dd>{{ handleTarget.coins }} 星币 ≈ ¥{{ handleTarget.amountYuan }}</dd></div>
          <div><dt>渠道</dt><dd>{{ channelText(handleTarget.channel) }} · {{ handleTarget.account || '未填写' }}</dd></div>
        </dl>
        <p class="label">处理备注（选填）</p>
        <textarea v-model="handleNote" class="input note" rows="3" maxlength="200" placeholder="例如：已通过支付宝转账，流水号 xxx" />
        <p v-if="handleError" class="error">{{ handleError }}</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="handleOpen = false">取消</button>
        <button class="btn btn-ghost btn-sm danger" :disabled="handling" @click="submitHandle('REJECT')">驳回</button>
        <button class="btn btn-primary btn-sm" :disabled="handling" @click="submitHandle('PAY')">
          {{ handling ? '处理中…' : '标记打款' }}
        </button>
      </template>
    </BaseModal>

    <BaseModal v-model="previewOpen" title="结算预览" :subtitle="`账期 ${preview?.month || settleMonth} · 仅预览，不写入账单`" width="760px">
      <p v-if="previewLoading" class="placeholder">计算中…</p>
      <div v-else-if="preview" class="preview-body">
        <dl class="info">
          <div>
            <dt>会员费收入</dt>
            <dd>¥{{ preview.membership.revenueYuan }} ≈ {{ preview.membership.revenueCoins }} 星币</dd>
          </div>
          <div>
            <dt>会员费分成池</dt>
            <dd>{{ preview.membership.poolCoins }} 星币（歌手合计 {{ preview.membership.ratePercent }}%）</dd>
          </div>
          <div>
            <dt>会员收听次数</dt>
            <dd>{{ preview.membership.totalMemberPlays }} 次</dd>
          </div>
          <div>
            <dt>广告收入 / 分成池</dt>
            <dd>{{ preview.ad.views }} 次观看 → {{ preview.ad.poolCoins }} 星币（{{ preview.ad.ratePercent }}%）</dd>
          </div>
        </dl>
        <div class="table-wrap">
          <table class="table">
            <thead>
              <tr>
                <th>歌手</th>
                <th class="num">会员收听</th>
                <th class="num">会员分成</th>
                <th class="num">播放</th>
                <th class="num">广告分成</th>
                <th class="num">合计</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in preview.splits" :key="row.singerId">
                <td>{{ row.singerName }}</td>
                <td class="num">{{ row.memberPlays }}</td>
                <td class="num">{{ row.memberShareCoins }}</td>
                <td class="num">{{ row.plays }}</td>
                <td class="num">{{ row.adShareCoins }}</td>
                <td class="num">{{ row.totalShareCoins }}</td>
              </tr>
              <tr v-if="!preview.splits.length">
                <td colspan="6" class="placeholder">该账期没有可分配的会员 / 广告收入</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p class="detail">分成按占比向下取整，不足 1 星币的零头留在平台侧；同一账期重复结算不会重复生成账单。</p>
      </div>
      <template #footer>
        <button class="btn btn-ghost btn-sm" @click="previewOpen = false">关闭</button>
      </template>
    </BaseModal>
  </div>
</template>

<style scoped>
.admin-withdrawals {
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

.settle-box {
  display: flex;
  align-items: flex-end;
  gap: 10px;
  flex-shrink: 0;
}

.settle-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
}

.tabs {
  display: flex;
  gap: 8px;
  margin-bottom: 14px;
  flex-wrap: wrap;
}

.tab {
  padding: 7px 16px;
  border-radius: 99px;
  font-size: 13px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line);
  transition: all 0.2s;
}

.tab:hover {
  color: var(--text);
}

.tab.active {
  color: #0a0c16;
  font-weight: 700;
  border-color: transparent;
  background: var(--accent-gradient);
}

.panel {
  border-radius: 20px;
  padding: 16px 18px 12px;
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

.ops {
  text-align: right;
  white-space: nowrap;
}

.status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 99px;
  font-size: 11.5px;
  white-space: nowrap;
}

.status.pending {
  color: #ffd9a8;
  background: rgba(251, 191, 36, 0.14);
}

.status.paid {
  color: #a7f3d0;
  background: rgba(16, 185, 129, 0.14);
}

.status.rejected {
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.06);
}

.detail {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-faint);
}

.btn-xs {
  padding: 5px 10px;
  font-size: 12px;
}

.btn-xs.danger {
  color: #f9a8b4;
}

.placeholder {
  padding: 40px;
  text-align: center;
  color: var(--text-dim);
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 14px;
  padding: 16px 0 6px;
}

.handle-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.info {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px 16px;
  font-size: 12.5px;
}

.info dt {
  color: var(--text-faint);
  font-size: 11.5px;
}

.info dd {
  color: var(--text);
  word-break: break-all;
}

.label {
  font-size: 12.5px;
  color: var(--text-dim);
}

.note {
  resize: vertical;
  min-height: 76px;
}

.error {
  font-size: 12.5px;
  color: #ff9aa8;
}

.rules-panel {
  border-radius: 20px;
  padding: 16px 18px;
  margin-bottom: 16px;
}

.rules-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.block-title {
  font-size: 14px;
  font-weight: 700;
  margin-bottom: 4px;
}

.sub-sm {
  max-width: 660px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--text-dim);
}

.rules-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.rule-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid var(--line-soft);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.02);
}

.rule-text {
  flex: 1;
  min-width: 0;
  font-size: 13px;
}

.rate-field {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--text-dim);
}

.rate-input {
  width: 64px;
  text-align: right;
  padding: 4px 8px;
}

.preview-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

@media (max-width: 720px) {
  .rules-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .admin-withdrawals {
    padding-left: 16px;
    padding-right: 16px;
  }

  .sm-hide {
    display: none;
  }

  .info {
    grid-template-columns: minmax(0, 1fr);
  }

  .settle-box {
    width: 100%;
  }
}
</style>
