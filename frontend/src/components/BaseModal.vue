<script setup>
import { onBeforeUnmount, onMounted } from 'vue'
import AppIcon from './AppIcon.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' },
  width: { type: String, default: '460px' },
  closeOnBackdrop: { type: Boolean, default: true }
})

const emit = defineEmits(['update:modelValue', 'close'])

function close() {
  emit('update:modelValue', false)
  emit('close')
}

function onBackdrop(event) {
  if (props.closeOnBackdrop && event.target === event.currentTarget) close()
}

function onKey(event) {
  if (event.key === 'Escape' && props.modelValue) close()
}

onMounted(() => document.addEventListener('keydown', onKey))
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <teleport to="body">
    <transition name="modal">
      <div v-if="modelValue" class="modal-backdrop" @click="onBackdrop">
        <div class="modal-panel glass" :style="{ width }">
          <header v-if="title" class="modal-head">
            <div>
              <h3>{{ title }}</h3>
              <p v-if="subtitle" class="modal-sub">{{ subtitle }}</p>
            </div>
            <button class="modal-close" @click="close"><AppIcon name="close" :size="16" /></button>
          </header>
          <div class="modal-body">
            <slot />
          </div>
          <footer v-if="$slots.footer" class="modal-foot">
            <slot name="footer" />
          </footer>
        </div>
      </div>
    </transition>
  </teleport>
</template>

<style scoped>
.modal-backdrop {
  position: fixed;
  inset: 0;
  z-index: 220;
  display: grid;
  /* 单列 + minmax(0,1fr)：弹窗里 width 固定像素时（如 620px），
     网格轨道不会被内容撑开，max-width:100% 才能真的把弹窗收进手机屏宽 */
  grid-template-columns: minmax(0, 1fr);
  justify-items: center;
  align-items: center;
  padding: 24px;
  background: rgba(3, 4, 10, 0.72);
  backdrop-filter: blur(10px);
}

.modal-panel {
  max-width: 100%;
  max-height: 86vh;
  display: flex;
  flex-direction: column;
  background: rgba(14, 17, 30, 0.94);
  border: 1px solid var(--line-strong);
  border-radius: 20px;
  box-shadow: 0 40px 120px -40px rgba(0, 0, 0, 1);
  overflow: hidden;
}

.modal-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  padding: 24px 24px 0;
}

.modal-head h3 {
  font-size: 18px;
  font-weight: 700;
}

.modal-sub {
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--text-faint);
}

.modal-close {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--text-faint);
  background: rgba(255, 255, 255, 0.05);
  transition: all 0.2s;
}

.modal-close:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.12);
}

.modal-body {
  padding: 20px 24px;
  overflow-y: auto;
}

.modal-foot {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 0 24px 22px;
}

.modal-enter-active,
.modal-leave-active {
  transition: opacity 0.25s var(--ease);
}

.modal-enter-active .modal-panel,
.modal-leave-active .modal-panel {
  transition: transform 0.32s var(--ease), opacity 0.25s;
}

.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}

.modal-enter-from .modal-panel,
.modal-leave-to .modal-panel {
  transform: translateY(16px) scale(0.98);
  opacity: 0;
}
</style>
