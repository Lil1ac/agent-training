<template>
  <div class="platform-brand">
    <img class="brand-symbol" :src="logo" width="40" height="40" alt="" />
    <div class="brand-text">
      <strong>Agent 学习平台</strong>
      <span v-if="space">{{ space }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
defineProps<{ space?: string }>()
const logo = import.meta.env.BASE_URL.replace(/\/?$/, '/') + 'favicon.svg'
</script>

<style scoped>
.platform-brand { display: flex; align-items: center; gap: 11px; color: var(--student-text); }
.brand-symbol { flex: none; }
.brand-text { display: grid; gap: 3px; }
.brand-text strong { font: 700 17px/1.25 var(--font-display); white-space: nowrap; }
.brand-text span { color: var(--student-muted); font-size: 12px; line-height: 1.3; }
</style>
