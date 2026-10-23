<script setup>
import { useToastStore } from '@/stores/toast'
import AppIcon from './AppIcon.vue'

const toast = useToastStore()
const icons = { success: 'check', error: 'close', info: 'sparkles' }

function runAction(item) {
  try {
    item.action?.onClick?.()
  } finally {
    toast.remove(item.id)
  }
}
</script>

<template>
  <teleport to="body">
    <div class="toast-host">
      <transition-group name="toast">
        <div v-for="item in toast.items" :key="item.id" class="toast" :class="item.type">
          <span class="toast-icon"><AppIcon :name="icons[item.type] || 'sparkles'" :size="14" /></span>
          <span class="toast-text">{{ item.message }}</span>
          <button v-if="item.action" class="toast-action" @click="runAction(item)">
            {{ item.action.label }}
          </button>
        </div>
      </transition-group>
    </div>
  </teleport>
</template>

<style scoped>
.toast-host {
  position: fixed;
  top: 86px;
  left: 50%;
  transform: translateX(-50%);
  z-index: 300;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  pointer-events: none;
}

.toast {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 11px 18px 11px 12px;
  border-radius: 99px;
  font-size: 13px;
  color: var(--text);
  background: rgba(13, 16, 28, 0.9);
  border: 1px solid var(--line-strong);
  backdrop-filter: blur(18px);
  box-shadow: 0 20px 50px -20px rgba(0, 0, 0, 0.9);
  pointer-events: auto;
}

.toast-icon {
  width: 24px;
  height: 24px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
}

.toast.success .toast-icon {
  color: #6ee7b7;
  background: rgba(110, 231, 183, 0.12);
}

.toast.error .toast-icon {
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.12);
}

.toast.info .toast-icon {
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
}

.toast-action {
  margin-left: 2px;
  padding: 4px 11px;
  border-radius: 99px;
  font-size: 12px;
  font-weight: 600;
  color: var(--cyan);
  background: rgba(125, 211, 252, 0.12);
  border: 1px solid rgba(125, 211, 252, 0.32);
  transition: background 0.2s, border-color 0.2s;
}

.toast-action:hover {
  background: rgba(125, 211, 252, 0.2);
  border-color: rgba(125, 211, 252, 0.55);
}

.toast-enter-active,
.toast-leave-active {
  transition: all 0.3s var(--ease);
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateY(-12px) scale(0.96);
}
</style>
