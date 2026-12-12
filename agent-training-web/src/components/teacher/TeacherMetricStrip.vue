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
defineProps<{ label: string; items: { label: string; value: number | string; note?: string }[] }>()
</script>

<style scoped>
.teacher-metrics {
  display: grid;
  grid-template-columns: repeat(var(--count), minmax(0, 1fr));
  align-items: center;
  margin: 0;
  padding: 20px 0;
  border-block: 1px solid var(--student-border);
}
.teacher-metrics div { min-width: 0; padding-inline: clamp(12px, 2vw, 30px); border-inline-start: 1px solid var(--student-border); }
.teacher-metrics div:first-child { border: 0; padding-inline-start: 0; }
.teacher-metrics dt { font-size: 13px; color: var(--student-muted); }
.teacher-metrics dd { margin: 5px 0 0; font-size: clamp(22px, 2.4vw, 36px); line-height: 1.2; font-weight: 650; font-variant-numeric: tabular-nums; }
.teacher-metrics div:first-child dd { color: var(--student-accent); }
.teacher-metrics small { display: block; margin-top: 5px; color: var(--student-muted); font-size: 12px; }
@media (max-width: 680px) {
  .teacher-metrics { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; padding: 14px 0; }
  .teacher-metrics div { padding: 0; border: 0; }
}
</style>
