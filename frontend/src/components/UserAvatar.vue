<script setup>
import { computed } from 'vue'
import { initialOf } from '@/utils/format'
import { resolveAsset } from '@/utils/platform'

const props = defineProps({
  src: { type: String, default: '' },
  name: { type: String, default: '' },
  size: { type: Number, default: 40 },
  ring: { type: Boolean, default: false },
  /** 会员等级对应的头像挂件：SVIP 极光幻境 / VIP 鎏金星环 / 其他无挂件 */
  vipType: { type: String, default: '' }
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

const pendantKind = computed(() => {
  const type = String(props.vipType || '').toUpperCase()
  if (type === 'SVIP') return 'svip'
  if (type === 'VIP' || type === 'EXPERIENCE') return 'vip'
  return ''
})
</script>

<template>
  <span
    class="avatar"
    :class="[ring && 'ring', pendantKind && `pendant-${pendantKind}`]"
    :style="{ ...style, '--seed': gradientSeed + 'deg' }"
  >
    <span v-if="pendantKind" class="avatar-pendant" aria-hidden="true">
      <i class="spark spark-a" />
      <i class="spark spark-b" />
      <i v-if="pendantKind === 'svip'" class="spark spark-c" />
    </span>
    <span class="avatar-core">
      <img v-if="src" :src="imageSrc" :alt="name" loading="lazy" />
      <span v-else class="avatar-fallback">{{ initialOf(name) }}</span>
    </span>
  </span>
</template>

<style scoped>
.avatar {
  position: relative;
  display: inline-grid;
  place-items: center;
  border-radius: 50%;
  flex-shrink: 0;
  isolation: isolate;
  vertical-align: middle;
}

.avatar-core {
  position: absolute;
  inset: 0;
  display: grid;
  place-items: center;
  border-radius: 50%;
  overflow: hidden;
  z-index: 1;
  background:
    radial-gradient(circle at 30% 25%, rgba(255, 255, 255, 0.35), transparent 55%),
    linear-gradient(var(--seed), rgba(167, 139, 250, 0.85), rgba(125, 211, 252, 0.7));
  color: #080a14;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.avatar.ring .avatar-core {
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

/* ---------------------------------------------------------------- 头像挂件 */
.avatar-pendant {
  position: absolute;
  inset: -5px;
  border-radius: 50%;
  pointer-events: none;
  z-index: 0;
}

.pendant-vip .avatar-pendant {
  box-shadow: 0 0 12px rgba(245, 196, 81, 0.4);
}

.pendant-svip .avatar-pendant {
  box-shadow:
    0 0 16px rgba(216, 167, 255, 0.5),
    0 0 30px rgba(133, 230, 255, 0.24);
}

.avatar-pendant::before,
.avatar-pendant::after {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: 50%;
}

/* 普通 VIP：鎏金星环 */
.pendant-vip .avatar-pendant::before {
  padding: 3px;
  background: conic-gradient(from 0deg, #fff4c2, #f5c451, #b7791f, #ffe9a8, #f5c451, #fff4c2);
  -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  -webkit-mask-composite: xor;
  mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  mask-composite: exclude;
  animation: pendant-spin 7s linear infinite;
  filter: drop-shadow(0 0 5px rgba(245, 196, 81, 0.7));
}

/* 超级 SVIP：紫金极光 + 呼吸光晕 */
.pendant-svip .avatar-pendant::before {
  padding: 4px;
  background: conic-gradient(from 0deg, #f8e7a8, #d8a7ff, #85e6ff, #f5c96b, #d8a7ff, #f8e7a8);
  -webkit-mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  -webkit-mask-composite: xor;
  mask: linear-gradient(#000 0 0) content-box, linear-gradient(#000 0 0);
  mask-composite: exclude;
  animation: pendant-spin 4.5s linear infinite;
  filter: drop-shadow(0 0 7px rgba(216, 167, 255, 0.8));
}

.pendant-svip .avatar-pendant::after {
  inset: -5px;
  background: conic-gradient(from 90deg, rgba(216, 167, 255, 0.35), transparent 35%, rgba(133, 230, 255, 0.35), transparent 70%, rgba(216, 167, 255, 0.35));
  filter: blur(7px);
  opacity: 0.75;
  animation: pendant-pulse 3.4s ease-in-out infinite;
}

.avatar-pendant .spark {
  position: absolute;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #fff8dd;
  box-shadow: 0 0 7px 1px rgba(255, 226, 150, 0.9);
}

.pendant-svip .spark {
  background: #f2e6ff;
  box-shadow: 0 0 8px 1px rgba(216, 167, 255, 0.95);
}

.spark-a {
  top: -1px;
  left: 50%;
  margin-left: -2px;
  animation: pendant-spark 2.8s ease-in-out infinite;
}

.spark-b {
  bottom: 2px;
  right: 1px;
  animation: pendant-spark 2.8s ease-in-out infinite 0.9s;
}

.spark-c {
  bottom: 4px;
  left: 0;
  animation: pendant-spark 2.8s ease-in-out infinite 1.7s;
}

@keyframes pendant-spin {
  to {
    transform: rotate(360deg);
  }
}

@keyframes pendant-pulse {
  0%, 100% {
    opacity: 0.45;
    transform: scale(0.98);
  }
  50% {
    opacity: 0.85;
    transform: scale(1.04);
  }
}

@keyframes pendant-spark {
  0%, 100% {
    opacity: 0.35;
    transform: scale(0.7);
  }
  50% {
    opacity: 1;
    transform: scale(1.25);
  }
}

@media (prefers-reduced-motion: reduce) {
  .avatar-pendant::before,
  .avatar-pendant::after,
  .avatar-pendant .spark {
    animation: none;
  }
}
</style>
