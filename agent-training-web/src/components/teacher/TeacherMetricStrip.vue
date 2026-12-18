<template>
  <dl class="teacher-metrics" :aria-label="label" :style="{ '--count': items.length }">
    <div v-for="item in items" :key="item.label" :class="item.tone">
      <dt><el-icon aria-hidden="true"><component :is="item.icon" /></el-icon>{{ item.label }}</dt>
      <dd>{{ item.value }}</dd>
      <small v-if="item.note">{{ item.note }}</small>
    </div>
  </dl>
</template>

<script setup lang="ts">
import type { Component } from 'vue'

defineProps<{
  label: string
  items: { label: string; value: number | string; note?: string; icon: Component; tone?: string }[]
}>()
</script>

<style scoped>
.teacher-metrics {
  display: grid;
  grid-template-columns: repeat(var(--count), minmax(0, 1fr));
  margin: 0;
  padding: 20px 0;
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  background: var(--student-surface);
  box-shadow: var(--portal-shadow);
  flex: none;
  color: var(--student-text);
}
.teacher-metrics div { min-width: 0; padding-inline: clamp(14px, 1.8vw, 28px); }
.teacher-metrics div + div { border-left: 1px solid var(--student-border); }
.teacher-metrics dt { display: flex; gap: 8px; align-items: center; font-size: 13px; line-height: 1.45; color: var(--student-muted); }
.teacher-metrics .el-icon { font-size: 18px; color: var(--student-accent); }
.teacher-metrics .success .el-icon { color: var(--status-success-color); }
.teacher-metrics .warning .el-icon { color: var(--student-warning); }
.teacher-metrics .danger .el-icon { color: var(--status-fail-color); }
.teacher-metrics .violet .el-icon { color: var(--portal-violet); }
.teacher-metrics dd { margin: 8px 0 0; font: 660 clamp(22px, 2.15vw, 32px)/1.2 var(--font-display); font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.teacher-metrics small { display: block; margin-top: 5px; color: var(--student-muted); font-size: 12px; }
@media (max-width: 1020px) {
  .teacher-metrics div { padding-inline: 12px; }
  .teacher-metrics dt { gap: 6px; }
}
@media (max-width: 680px) {
  .teacher-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 18px 0; padding: 16px 0; }
  .teacher-metrics div:nth-child(odd) { border: 0; }
  .teacher-metrics div:last-child:nth-child(odd) { grid-column: 1 / -1; display: flex; align-items: center; gap: 12px; border-top: 1px solid var(--portal-line); padding-top: 12px; }
  .teacher-metrics div:last-child:nth-child(odd) dd { margin: 0; font-size: 19px; }
  .teacher-metrics dd { margin-top: 4px; }
}
</style>
