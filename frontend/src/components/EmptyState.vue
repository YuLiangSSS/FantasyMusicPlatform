<script setup>
import AppIcon from './AppIcon.vue'

defineProps({
  icon: { type: String, default: 'music' },
  title: { type: String, default: '这里还空空如也' },
  description: { type: String, default: '' }
})
</script>

<template>
  <div class="empty">
    <div class="empty-icon"><AppIcon :name="icon" :size="26" /></div>
    <h4>{{ title }}</h4>
    <p v-if="description">{{ description }}</p>
    <div v-if="$slots.default" class="empty-actions">
      <slot />
    </div>
  </div>
</template>

<style scoped>
.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 56px 20px;
}

.empty-icon {
  width: 64px;
  height: 64px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--violet);
  background: radial-gradient(circle at 30% 25%, rgba(167, 139, 250, 0.22), rgba(125, 211, 252, 0.08));
  border: 1px solid rgba(167, 139, 250, 0.22);
  margin-bottom: 18px;
}

.empty h4 {
  font-size: 15px;
  font-weight: 600;
}

.empty p {
  margin-top: 8px;
  font-size: 13px;
  color: var(--text-faint);
  max-width: 380px;
  line-height: 1.7;
}

.empty-actions {
  margin-top: 20px;
  display: flex;
  gap: 10px;
}
</style>
