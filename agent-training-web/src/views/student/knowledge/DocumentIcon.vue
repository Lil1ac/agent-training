<template>
  <span class="file-icon" :class="'type-' + extension" aria-hidden="true">
    <span>{{ extension }}</span>
  </span>
</template>

<script setup lang="ts">
import { computed } from 'vue'
const props = defineProps<{ name: string }>()
const extension = computed(() => {
  const ext = props.name.match(/\.([a-z0-9]{1,4})$/i)?.[1]?.toUpperCase()
  return ext || 'FILE'
})
</script>

<style scoped>
.file-icon {
  display: grid; flex: none; place-items: end center; position: relative; width: 34px; height: 42px;
  border-radius: 5px; color: var(--student-accent);
  background: color-mix(in srgb, currentColor 12%, var(--student-surface));
  clip-path: polygon(0 0, 68% 0, 100% 26%, 100% 100%, 0 100%);
}
.file-icon::before {
  content: ''; position: absolute; inset: 0 0 auto auto; width: 11px; height: 11px;
  border-bottom-left-radius: 3px; background: currentColor; opacity: .45;
}
.file-icon span { font: 700 10px/1 var(--font-body); padding-bottom: 8px; }
.type-TXT { color: var(--portal-cyan); }
.type-PDF { color: var(--status-fail-color); }
.type-PNG, .type-JPG, .type-JPEG { color: var(--portal-violet); }
</style>
