<template>
  <div class="platform-brand">
    <span class="brand-symbol" aria-hidden="true"><el-icon><Collection /></el-icon></span>
    <div class="brand-text">
      <strong>Agent 学习平台</strong>
      <span v-if="space">{{ space }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { Collection } from '@element-plus/icons-vue'
defineProps<{ space?: string }>()
</script>

<style scoped>
.platform-brand {
  display: flex;
  align-items: center;
  gap: 11px;
  color: var(--student-text);
}
.brand-symbol {
  width: 38px;
  height: 38px;
  display: grid;
  place-items: center;
  flex: none;
  border-radius: 12px 12px 12px 4px;
  background: var(--brand-solid);
  color: var(--brand-on-solid);
  font-size: 23px;
}
.brand-text { display: grid; gap: 3px; }
.brand-text strong { font-size: 16px; font-weight: 700; line-height: 1.25; }
.brand-text span { color: var(--student-muted); font-size: 12px; line-height: 1.3; }
</style>
