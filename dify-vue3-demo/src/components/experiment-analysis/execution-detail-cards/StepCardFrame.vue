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
  border: 1px solid var(--node-card-border);
  border-radius: var(--node-card-radius);
  overflow: hidden;
  background: var(--node-card-bg);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: var(--node-card-head-bg);
  border-bottom: 1px solid var(--node-card-border);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  text-transform: uppercase;
  padding: 2px 6px;
  background: var(--node-type-generic);
  border-radius: 4px;
}

/* 按节点类型区分卡片头部颜色 */
.edp-card.edp-card--start .edp-card-head { background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%); }
.edp-card.edp-card--start .edp-card-type { background: var(--node-type-start); }

.edp-card.edp-card--end .edp-card-head { background: linear-gradient(135deg, #fff1f2 0%, #ffe4e6 100%); }
.edp-card.edp-card--end .edp-card-type { background: var(--node-type-end); }

.edp-card.edp-card--llm .edp-card-head { background: linear-gradient(135deg, #f5f3ff 0%, #ede9fe 100%); }
.edp-card.edp-card--llm .edp-card-type { background: var(--node-type-llm); }

.edp-card.edp-card--agent .edp-card-head { background: linear-gradient(135deg, #ecfeff 0%, #cffafe 100%); }
.edp-card.edp-card--agent .edp-card-type { background: var(--node-type-agent); }

.edp-card.edp-card--rag .edp-card-head { background: linear-gradient(135deg, #ecfdf5 0%, #d1fae5 100%); }
.edp-card.edp-card--rag .edp-card-type { background: var(--node-type-rag); }

.edp-card.edp-card--generic .edp-card-head { background: var(--node-card-head-bg); }
.edp-card.edp-card--generic .edp-card-type { background: var(--node-type-generic); }

.edp-card-title {
  font-weight: 600;
  color: var(--panel-text);
}

.edp-card-duration {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  color: var(--panel-muted);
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
