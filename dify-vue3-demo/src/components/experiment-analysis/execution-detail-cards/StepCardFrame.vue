<template>
  <section class="edp-card" :class="cardClass">
    <div class="edp-card-head">
      <span class="edp-card-type">{{ typeLabel }}</span>
      <span class="edp-card-title">{{ title }}</span>
      <span v-if="elapsedTime != null" class="edp-card-duration">{{ formatDurationSeconds(elapsedTime) }}</span>
    </div>
    <div class="edp-card-body">
      <slot />
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { formatDurationSeconds } from './shared'

const props = defineProps<{
  step: { elapsed_time?: number | null }
  typeLabel: string
  title: string
  /** 可选：卡片修饰类，如 edp-card--generic、edp-card--start */
  cardClass?: string
}>()

const elapsedTime = computed(() => props.step?.elapsed_time ?? null)
</script>

<style scoped>
.edp-card {
  border: 1px solid var(--edp-border, #e2e8f0);
  border-radius: 8px;
  overflow: hidden;
  background: var(--edp-card, #fff);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: #f8fafc;
  border-bottom: 1px solid var(--edp-border, #e2e8f0);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  padding: 2px 6px;
  background: #e2e8f0;
  border-radius: 4px;
}

.edp-card-title {
  font-weight: 600;
  color: var(--edp-text, #0f172a);
}

.edp-card-duration {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  color: var(--edp-muted, #64748b);
  font-size: 12px;
}

.edp-card-body {
  padding: 12px 14px;
  font-size: 13px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
