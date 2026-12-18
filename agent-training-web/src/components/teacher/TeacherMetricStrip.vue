<template>
  <dl class="teacher-metrics" :aria-label="label" :style="{ '--count': items.length }">
    <div v-for="item in items" :key="item.label">
      <dt>{{ item.label }}</dt>
      <dd>{{ item.value }}</dd>
      <small v-if="item.note">{{ item.note }}</small>
    </div>
  </dl>
</template>

<script setup lang="ts">
defineProps<{
  label: string
  items: { label: string; value: number | string; note?: string }[]
}>()
</script>

<style scoped>
.teacher-metrics {
  display: grid;
  grid-template-columns: repeat(var(--count), minmax(0, 1fr));
  margin: 0;
  padding: 16px 0;
  border: 1px solid var(--student-border);
  border-radius: var(--portal-radius);
  background: var(--student-surface);
  box-shadow: var(--portal-shadow);
  flex: none;
  color: var(--student-text);
}
.teacher-metrics div { min-width: 0; padding-inline: clamp(14px, 1.8vw, 28px); }
.teacher-metrics div + div { border-left: 1px solid var(--student-border); }
.teacher-metrics dt { font-size: 13px; line-height: 1.45; color: var(--student-muted); }
.teacher-metrics dd { margin: 6px 0 0; font: 600 clamp(21px, 2vw, 28px)/1.25 var(--font-display); font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.teacher-metrics small { display: block; margin-top: 5px; color: var(--student-muted); font-size: 12px; }
@media (max-width: 1020px) {
  .teacher-metrics div { padding-inline: 12px; }
}
@media (max-width: 680px) {
  .teacher-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 18px 0; padding: 16px 0; }
  .teacher-metrics div:nth-child(odd) { border: 0; }
  .teacher-metrics div:last-child:nth-child(odd) { grid-column: 1 / -1; display: flex; align-items: center; gap: 12px; border-top: 1px solid var(--portal-line); padding-top: 12px; }
  .teacher-metrics div:last-child:nth-child(odd) dd { margin: 0; font-size: 19px; }
  .teacher-metrics dd { margin-top: 4px; }
}
</style>
