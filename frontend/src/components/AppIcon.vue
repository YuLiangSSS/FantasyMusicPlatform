<script setup>
import { computed } from 'vue'

const props = defineProps({
  name: { type: String, required: true },
  size: { type: [Number, String], default: 20 },
  filled: { type: Boolean, default: false },
  strokeWidth: { type: [Number, String], default: 1.8 }
})

const FILLED = new Set(['play', 'pause', 'heart-filled', 'star-filled', 'dot'])

const paths = {
  play: '<path d="M8 5.5v13a.8.8 0 0 0 1.23.67l10.2-6.5a.8.8 0 0 0 0-1.34L9.23 4.83A.8.8 0 0 0 8 5.5z"/>',
  pause: '<rect x="6.5" y="5" width="4" height="14" rx="1.4"/><rect x="13.5" y="5" width="4" height="14" rx="1.4"/>',
  prev: '<path d="M18.5 5.6v12.8a.7.7 0 0 1-1.08.6L9 13.1V19a1 1 0 0 1-2 0V5a1 1 0 0 1 2 0v5.9l8.42-5.9a.7.7 0 0 1 1.08.6z"/>',
  next: '<path d="M5.5 5.6v12.8a.7.7 0 0 0 1.08.6L15 13.1V19a1 1 0 0 0 2 0V5a1 1 0 0 0-2 0v5.9L6.58 5a.7.7 0 0 0-1.08.6z"/>',
  heart: '<path d="M12 20s-7.5-4.35-7.5-9.5A4.5 4.5 0 0 1 12 7.2a4.5 4.5 0 0 1 7.5 3.3C19.5 15.65 12 20 12 20z"/>',
  'heart-filled': '<path d="M12 20.6s-8.2-4.8-8.2-10.5A5 5 0 0 1 12 6.6a5 5 0 0 1 8.2 3.5c0 5.7-8.2 10.5-8.2 10.5z"/>',
  search: '<circle cx="11" cy="11" r="6.5"/><path d="m16 16 4.5 4.5"/>',
  close: '<path d="M6 6l12 12M18 6 6 18"/>',
  x: '<path d="M6 6l12 12M18 6 6 18"/>',
  more: '<circle cx="5.5" cy="12" r="1.2"/><circle cx="12" cy="12" r="1.2"/><circle cx="18.5" cy="12" r="1.2"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  queue: '<path d="M4 6h11M4 12h11M4 18h7"/><path d="M18.5 11v7.5"/><circle cx="17" cy="18.8" r="1.8"/><path d="M18.5 11l2 1.5"/>',
  volume: '<path d="M4 9.5h3.2L12 5.6v12.8L7.2 14.5H4z"/><path d="M16 9a4.2 4.2 0 0 1 0 6"/><path d="M18.5 6.5a7.6 7.6 0 0 1 0 11"/>',
  'volume-mute': '<path d="M4 9.5h3.2L12 5.6v12.8L7.2 14.5H4z"/><path d="m16 9.5 5 5M21 9.5l-5 5"/>',
  expand: '<path d="M9 4H4v5M15 4h5v5M15 20h5v-5M9 20H4v-5"/>',
  collapse: '<path d="M4 9h5V4M20 9h-5V4M20 15h-5v5M4 15h5v5"/>',
  clock: '<circle cx="12" cy="12" r="8.5"/><path d="M12 7.5V12l3 2"/>',
  trash: '<path d="M4.5 7h15M9.5 7V4.8h5V7M7 7l.8 12.2a1.2 1.2 0 0 0 1.2 1.1h6a1.2 1.2 0 0 0 1.2-1.1L17 7"/><path d="M10.5 11v6M13.5 11v6"/>',
  edit: '<path d="M4 20h4.2L19 9.2a2.1 2.1 0 0 0-3-3L5.2 17 4 20z"/><path d="m14.5 7 2.5 2.5"/>',
  'chevron-left': '<path d="m14.5 5-7 7 7 7"/>',
  'chevron-right': '<path d="m9.5 5 7 7-7 7"/>',
  'chevron-down': '<path d="m5 9.5 7 7 7-7"/>',
  check: '<path d="m4.5 12.5 5 5 10-11"/>',
  user: '<circle cx="12" cy="8" r="4"/><path d="M4.5 20.5c1.2-4 4.2-5.5 7.5-5.5s6.3 1.5 7.5 5.5"/>',
  logout: '<path d="M14 5H6.5A1.5 1.5 0 0 0 5 6.5v11A1.5 1.5 0 0 0 6.5 19H14"/><path d="M17 8.5 20.5 12 17 15.5M10 12h10"/>',
  disc: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2.4"/>',
  shuffle: '<path d="M3.5 7h3.2c1.6 0 2.6.8 3.6 2.2l4.4 6.6c1 1.4 2 2.2 3.6 2.2h2.2"/><path d="M18 5.5 20.5 7l-2.5 1.8M18 16.5 20.5 18l-2.5 1.8"/><path d="M3.5 17h3.2c1.6 0 2.6-.8 3.6-2.2"/><path d="M14.7 9.2c1-1.4 2-2.2 3.6-2.2h2.2"/>',
  repeat: '<path d="M6 8.5h12.5a1 1 0 0 1 1 1v3"/><path d="m17 5.5 2.5 3-2.5 3"/><path d="M18 15.5H5.5a1 1 0 0 1-1-1v-3"/><path d="m7 18.5-2.5-3 2.5-3"/>',
  'repeat-one': '<path d="M6 8.5h12.5a1 1 0 0 1 1 1v3"/><path d="m17 5.5 2.5 3-2.5 3"/><path d="M18 15.5H5.5a1 1 0 0 1-1-1v-3"/><path d="m7 18.5-2.5-3 2.5-3"/><path d="M12 10.5v3.5"/>',
  star: '<path d="m12 4 2.3 5 5.4.7-4 3.6 1 5.4-4.7-2.7L7.3 18.7l1-5.4-4-3.6 5.4-.7z"/>',
  'star-filled': '<path d="m12 4 2.3 5 5.4.7-4 3.6 1 5.4-4.7-2.7L7.3 18.7l1-5.4-4-3.6 5.4-.7z"/>',
  upload: '<path d="M12 16V4.5"/><path d="m7.5 9 4.5-4.5L16.5 9"/><path d="M4.5 15.5V19A1.5 1.5 0 0 0 6 20.5h12a1.5 1.5 0 0 0 1.5-1.5v-3.5"/>',
  'arrow-right': '<path d="M4.5 12h15M14 6.5l5.5 5.5L14 17.5"/>',
  music: '<path d="M9 18V6.5l10-2v10.8"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="16.5" cy="15.3" r="2.5"/>',
  sparkles: '<path d="M12 3.5 13.6 8 18 9.6 13.6 11.2 12 15.7l-1.6-4.5L6 9.6 10.4 8z"/><path d="M18 15.5l.8 2.2 2.2.8-2.2.8-.8 2.2-.8-2.2-2.2-.8 2.2-.8z"/>',
  camera: '<path d="M4 8.5h3l1.4-2h7.2l1.4 2h3A1.5 1.5 0 0 1 21.5 10v8A1.5 1.5 0 0 1 20 19.5H4A1.5 1.5 0 0 1 2.5 18v-8A1.5 1.5 0 0 1 4 8.5z"/><circle cx="12" cy="13.7" r="3.4"/>',
  'arrow-up': '<path d="M12 19V5M6 11l6-6 6 6"/>',
  download: '<path d="M12 4v11.5"/><path d="m7.5 11 4.5 4.5L16.5 11"/><path d="M4.5 19.5h15"/>',
  dot: '<circle cx="12" cy="12" r="3"/>'
}

const isFilled = computed(() => props.filled || FILLED.has(props.name))
const inner = computed(() => paths[props.name] || paths.dot)
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    :fill="isFilled ? 'currentColor' : 'none'"
    :stroke="isFilled ? 'none' : 'currentColor'"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    v-html="inner"
  />
</template>
