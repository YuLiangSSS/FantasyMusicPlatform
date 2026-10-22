<script setup>
const props = defineProps({
  modelValue: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  label: { type: String, default: '' }
})

const emit = defineEmits(['update:modelValue'])

function toggle() {
  if (props.disabled) return
  emit('update:modelValue', !props.modelValue)
}
</script>

<template>
  <button
    type="button"
    class="switch"
    :class="{ on: modelValue, disabled }"
    role="switch"
    :aria-checked="modelValue"
    :aria-label="label"
    :disabled="disabled"
    @click="toggle"
  >
    <span class="knob" />
  </button>
</template>

<style scoped>
.switch {
  position: relative;
  flex-shrink: 0;
  width: 46px;
  height: 26px;
  border-radius: 99px;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.14);
  transition: background 0.25s var(--ease), border-color 0.25s, box-shadow 0.25s;
}

.switch:hover:not(.disabled) {
  background: rgba(255, 255, 255, 0.18);
}

.switch.on {
  background: linear-gradient(115deg, #7dd3fc, #a78bfa 60%, #f472b6);
  border-color: transparent;
  box-shadow: 0 6px 18px -8px rgba(167, 139, 250, 0.9);
}

.switch.disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.knob {
  position: absolute;
  top: 2px;
  left: 2px;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: #f4f6ff;
  box-shadow: 0 2px 6px rgba(0, 0, 0, 0.35);
  transition: transform 0.25s var(--ease);
}

.switch.on .knob {
  transform: translateX(20px);
  background: #0b0d18;
}
</style>
