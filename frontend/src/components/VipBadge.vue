<script setup>
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  /** "VIP" | "SVIP" | "EXPERIENCE" | "EXPIRED" */
  type: { type: String, default: 'VIP' },
  /** "sm" | "md" | "lg" */
  size: { type: String, default: 'md' }
})

const kind = computed(() => {
  const normalized = String(props.type || 'VIP').toUpperCase()
  if (normalized.startsWith('EXPIR')) return 'expired'
  if (normalized.startsWith('EXPER')) return 'experience'
  if (normalized === 'SVIP') return 'svip'
  return 'vip'
})

const sizeKey = computed(() => (['sm', 'md', 'lg'].includes(props.size) ? props.size : 'md'))

const label = computed(() => {
  if (kind.value === 'expired') return '已过期'
  if (kind.value === 'experience') return '体验VIP'
  if (kind.value === 'svip') return 'SVIP'
  return 'VIP'
})

const iconName = computed(() => {
  if (kind.value === 'expired') return 'clock'
  if (kind.value === 'experience') return 'gem'
  if (kind.value === 'svip') return 'sparkles'
  return 'crown'
})

const iconSize = computed(() => ({ sm: 10, md: 12, lg: 14 }[sizeKey.value]))
</script>

<template>
  <span class="vip-badge" :class="[`is-${kind}`, `size-${sizeKey}`]">
    <AppIcon :name="iconName" :size="iconSize" :stroke-width="2" />
    <span class="vip-badge-text">{{ label }}</span>
  </span>
</template>

<style scoped>
.vip-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  padding: 0 8px;
  height: 22px;
  border-radius: 99px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.06em;
  white-space: nowrap;
  line-height: 1;
  vertical-align: middle;
  user-select: none;
}

.vip-badge-text {
  transform: translateY(0.5px);
}

/* 正式 VIP：金色实心铭牌 */
.vip-badge.is-vip {
  color: #2a1c02;
  background: linear-gradient(135deg, #fde68a 0%, #f5d76e 45%, #fbbf24 100%);
  border: 1px solid rgba(255, 255, 255, 0.4);
  box-shadow:
    0 2px 12px rgba(245, 215, 110, 0.38),
    inset 0 1px 0 rgba(255, 255, 255, 0.55);
}

/* 超级 SVIP：紫金极光实心铭牌 */
.vip-badge.is-svip {
  color: #1a102b;
  background: linear-gradient(120deg, #f8e7a8 0%, #f5c96b 28%, #d8a7ff 62%, #85e6ff 100%);
  border: 1px solid rgba(255, 255, 255, 0.55);
  box-shadow:
    0 2px 16px rgba(216, 167, 255, 0.5),
    0 0 26px rgba(133, 230, 255, 0.22),
    inset 0 1px 0 rgba(255, 255, 255, 0.65);
}

/* 体验 VIP：金色描边 + 微光 */
.vip-badge.is-experience {
  color: #f5d76e;
  background: linear-gradient(135deg, rgba(245, 215, 110, 0.2), rgba(251, 191, 36, 0.1));
  border: 1px solid rgba(245, 215, 110, 0.5);
  box-shadow: 0 0 14px rgba(245, 215, 110, 0.16);
}

/* 已过期：低饱和暗金 */
.vip-badge.is-expired {
  color: #c9bd8e;
  background: rgba(245, 215, 110, 0.08);
  border: 1px solid rgba(245, 215, 110, 0.24);
}

.vip-badge.size-sm {
  height: 19px;
  padding: 0 7px;
  font-size: 10px;
  gap: 3px;
}

.vip-badge.size-lg {
  height: 26px;
  padding: 0 11px;
  font-size: 12.5px;
  gap: 5px;
}
</style>
