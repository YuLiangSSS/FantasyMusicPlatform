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
  headphones: '<path d="M4.5 14v-2a7.5 7.5 0 0 1 15 0v2"/><rect x="3.2" y="13" width="4.2" height="7.2" rx="1.6"/><rect x="16.6" y="13" width="4.2" height="7.2" rx="1.6"/>',
  download: '<path d="M12 4v11.5"/><path d="m7.5 11 4.5 4.5L16.5 11"/><path d="M4.5 19.5h15"/>',
  dot: '<circle cx="12" cy="12" r="3"/>',
  settings: '<path d="M4 7h8M18.5 7H20M4 17h1.5M12 17h8"/><circle cx="15.5" cy="7" r="2.4"/><circle cx="8.5" cy="17" r="2.4"/>',
  lock: '<rect x="4.5" y="10.5" width="15" height="10" rx="2.5"/><path d="M8 10.5V7.8a4 4 0 0 1 8 0v2.7"/><circle cx="12" cy="15.5" r="1.2"/>',
  shield: '<path d="M12 3.5 19 6v5.5c0 4.3-3 7.5-7 9-4-1.5-7-4.7-7-9V6z"/><path d="m9 12 2 2 4-4"/>',
  flag: '<path d="M6 3.5v17"/><path d="M6 4.5h9.6l-1.7 3.7 1.7 3.7H6z"/>',
  chart: '<path d="M4 20V10"/><path d="M10 20V4"/><path d="M16 20v-7"/><path d="M22 20H2"/>',
  mail: '<rect x="3.5" y="5.5" width="17" height="13" rx="2.5"/><path d="m4.5 8 7.5 5.5L19.5 8"/>',
  phone: '<path d="M7.5 3.5h2l1.5 4-2 1.5a11 11 0 0 0 6 6l1.5-2 4 1.5v2c0 1.4-1.1 2.5-2.5 2.5A15.5 15.5 0 0 1 5 6c0-1.4 1.1-2.5 2.5-2.5z"/>',
  bell: '<path d="M6.5 9.5a5.5 5.5 0 0 1 11 0c0 4.5 1.5 5.5 1.5 5.5H5s1.5-1 1.5-5.5z"/><path d="M10 18.5a2 2 0 0 0 4 0"/>',
  refresh: '<path d="M20 11a8 8 0 0 0-13.7-5.6L4 7.5"/><path d="M4 4.5v3h3"/><path d="M4 13a8 8 0 0 0 13.7 5.6L20 16.5"/><path d="M20 19.5v-3h-3"/>',
  send: '<path d="M20.5 3.5 3.8 10.2a.6.6 0 0 0 0 1.1l6.3 2.4 2.4 6.3a.6.6 0 0 0 1.1 0z"/><path d="M9.8 14.2 20.5 3.5"/>',
  eye: '<path d="M2.5 12S6 6.5 12 6.5 21.5 12 21.5 12 18 17.5 12 17.5 2.5 12 2.5 12z"/><circle cx="12" cy="12" r="2.8"/>',
  message: '<path d="M20.5 12a8.5 8.5 0 0 1-12.3 7.6L3.5 20.5l1-4.4A8.5 8.5 0 1 1 20.5 12z"/><path d="M8.5 11h7M8.5 14.5h4.5"/>',
  crown: '<path d="M4 8.5 7.5 11 12 5l4.5 6L20 8.5 18.2 18H5.8z"/><path d="M5.8 20h12.4"/>',
  gem: '<path d="M6 4h12l3 5-9 11L3 9z"/><path d="M3 9h18M9 4 7.5 9 12 20M15 4l1.5 5L12 20"/>',
  forum: '<path d="M4 5.5h10.5A1.5 1.5 0 0 1 16 7v5a1.5 1.5 0 0 1-1.5 1.5H9L4.5 17.5V5.5z"/><path d="M18 9.5h1.5A1.5 1.5 0 0 1 21 11v5.5L17.5 15H12"/>',
  'eye-off': '<path d="m4 4 16 16"/><path d="M9.9 5.1A9.8 9.8 0 0 1 12 4.9c6 0 9.5 5.5 9.5 5.5a17 17 0 0 1-2.7 3.2"/><path d="M6.3 6.8A17 17 0 0 0 2.5 10.4s3.5 5.5 9.5 5.5a9.6 9.6 0 0 0 3.3-.6"/><path d="M9.8 10.2a3 3 0 0 0 4.2 4.2"/>'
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
