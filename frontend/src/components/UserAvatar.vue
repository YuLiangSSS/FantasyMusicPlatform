<script setup>
import { computed } from 'vue'
import { initialOf } from '@/utils/format'
import { resolveAsset } from '@/utils/platform'

const props = defineProps({
  src: { type: String, default: '' },
  name: { type: String, default: '' },
  size: { type: Number, default: 40 },
  ring: { type: Boolean, default: false }
})

const imageSrc = computed(() => resolveAsset(props.src))

const style = computed(() => ({
  width: props.size + 'px',
  height: props.size + 'px',
  fontSize: Math.round(props.size * 0.42) + 'px'
}))

const gradientSeed = computed(() => {
  const text = props.name || '幻乐'
  let hash = 0
  for (let i = 0; i < text.length; i++) hash = (hash * 31 + text.charCodeAt(i)) % 360
  return hash
})
</script>

<template>
  <span
    class="avatar"
    :class="{ ring }"
    :style="{ ...style, '--seed': gradientSeed + 'deg' }"
  >
    <img v-if="src" :src="imageSrc" :alt="name" loading="lazy" />
    <span v-else class="avatar-fallback">{{ initialOf(name) }}</span>
  </span>
</template>

<style scoped>
.avatar {
  position: relative;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  overflow: hidden;
  flex-shrink: 0;
  background:
    radial-gradient(circle at 30% 25%, rgba(255, 255, 255, 0.35), transparent 55%),
    linear-gradient(var(--seed), rgba(167, 139, 250, 0.85), rgba(125, 211, 252, 0.7));
  color: #080a14;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.avatar.ring {
  box-shadow: 0 0 0 2px rgba(255, 255, 255, 0.15), 0 0 24px rgba(167, 139, 250, 0.35);
}

.avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.avatar-fallback {
  line-height: 1;
  transform: translateY(1px);
  text-shadow: 0 1px 0 rgba(255, 255, 255, 0.25);
}
</style>
