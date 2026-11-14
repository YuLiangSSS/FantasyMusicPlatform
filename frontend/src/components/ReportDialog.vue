<script setup>
import { computed, ref, watch } from 'vue'
import { reportApi, REPORT_REASONS } from '@/api/reports'
import { useToastStore } from '@/stores/toast'
import BaseModal from './BaseModal.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** SONG / COMMENT / USER */
  targetType: { type: String, default: 'SONG' },
  targetId: { type: [Number, String], default: null },
  /** 展示用的对象标题（歌名 / 评论摘要） */
  targetTitle: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue', 'submitted'])
const toast = useToastStore()

const reason = ref('INFRINGE')
const detail = ref('')
const submitting = ref(false)
const error = ref('')

const typeText = computed(() => ({ SONG: '歌曲', COMMENT: '评论', USER: '用户' }[props.targetType] || '内容'))

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      reason.value = 'INFRINGE'
      detail.value = ''
      error.value = ''
    }
  }
)

function close() {
  emit('update:modelValue', false)
}

async function submit() {
  if (!props.targetId) {
    error.value = '举报对象无效'
    return
  }
  if (!reason.value) {
    error.value = '请选择举报原因'
    return
  }
  // SRS SOC-05：说明 10-500 字，太短运营无法核实
  if (detail.value.trim().length < 10) {
    error.value = '请填写至少 10 字的举报说明'
    return
  }
  submitting.value = true
  error.value = ''
  try {
    await reportApi.submit({
      targetType: props.targetType,
      targetId: Number(props.targetId),
      reason: reason.value,
      detail: detail.value.trim()
    })
    toast.success('举报已提交，平台会尽快处理')
    emit('submitted')
    close()
  } catch (e) {
    error.value = e.message || '举报提交失败'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <BaseModal
    :model-value="modelValue"
    title="举报内容"
    :subtitle="`举报${typeText}${targetTitle ? '：' + targetTitle : ''}，平台核实后会反馈处理结果`"
    width="520px"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="report-form">
      <p class="report-label">举报原因 *</p>
      <div class="reason-grid">
        <button
          v-for="item in REPORT_REASONS"
          :key="item.value"
          type="button"
          class="reason-chip"
          :class="{ active: reason === item.value }"
          @click="reason = item.value"
        >
          {{ item.label }}
        </button>
      </div>

      <p class="report-label">举报说明（必填，至少 10 字）</p>
      <textarea
        v-model="detail"
        class="input report-detail"
        rows="4"
        maxlength="500"
        placeholder="请写清发生了什么、涉及哪段内容（至少 10 字），便于平台核实"
      />
      <p class="report-hint" :class="{ bad: detail.trim().length > 0 && detail.trim().length < 10 }">{{ detail.trim().length }} / 500（至少 10 字）</p>
      <p v-if="error" class="report-error">{{ error }}</p>
    </div>

    <template #footer>
      <button class="btn btn-ghost btn-sm" @click="close">取消</button>
      <button class="btn btn-primary btn-sm" :disabled="submitting" @click="submit">
        {{ submitting ? '提交中…' : '提交举报' }}
      </button>
    </template>
  </BaseModal>
</template>

<style scoped>
.report-form {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.report-label {
  font-size: 12.5px;
  color: var(--text-dim);
}

.reason-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.reason-chip {
  padding: 7px 12px;
  border-radius: 99px;
  font-size: 12.5px;
  color: var(--text-dim);
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  transition: all 0.2s;
}

.reason-chip:hover {
  color: var(--text);
  border-color: var(--line-strong);
}

.reason-chip.active {
  color: #0a0c16;
  border-color: transparent;
  background: var(--accent-gradient);
  font-weight: 600;
}

.report-detail {
  resize: vertical;
  min-height: 88px;
}

.report-hint {
  align-self: flex-end;
  font-size: 11.5px;
  color: var(--text-faint);
}

.report-error {
  font-size: 12.5px;
  color: #ff9aa8;
}
</style>
