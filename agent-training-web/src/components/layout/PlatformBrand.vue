<template>
  <div class="platform-brand">
    <img class="brand-symbol" :src="logo" width="32" height="32" alt="" />
    <strong>Agent 学习平台</strong>
  </div>
</template>

<script setup lang="ts">
const logo = import.meta.env.BASE_URL.replace(/\/?$/, '/') + 'favicon.svg'
</script>

<style scoped>
.platform-brand { display: flex; align-items: center; gap: 10px; color: var(--student-text); font: 16px/1.3 var(--font-display); white-space: nowrap; }
.brand-symbol { flex: none; }
</style>
