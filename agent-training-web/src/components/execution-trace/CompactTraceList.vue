<template>
  <!-- 只改变窄栏下的排版，详情、分页、状态和耗时保持与表格相同的数据来源。 -->
  <div class="compact-traces">
    <button v-for="row in rows" :key="row.id" type="button" class="trace-item"
      :aria-pressed="row.id === selected" @click="$emit('select', row)">
      <span class="trace-item__heading">
        <strong><slot name="task" :row="row" /></strong>
        <el-tag :type="getStatusTagType(row.status)" size="small" effect="light">{{ traceStatusLabel(row.status) }}</el-tag>
      </span>
      <span class="trace-item__summary"><slot name="summary" :row="row" /></span>
      <span class="trace-item__facts">
        <time>{{ formatDateTime(row.createdAt) }}</time>
        <span>{{ formatDurationMs(row.durationMs) }}</span>
        <slot name="metric" :row="row" />
        <el-icon aria-hidden="true"><ArrowRight /></el-icon>
      </span>
    </button>
    <el-empty v-if="!rows.length" description="暂无运行记录" :image-size="64" />
  </div>
</template>

<script setup lang="ts">
import { ArrowRight } from '@element-plus/icons-vue'
import type { ExecutionTrace } from '@/api/types'
import { formatDateTime, formatDurationMs, getStatusTagType, traceStatusLabel } from '@/utils/executionTraceFormat'

defineProps<{ rows: ExecutionTrace[]; selected?: string }>()
defineEmits<{ select: [trace: ExecutionTrace] }>()
</script>

<style scoped>
.compact-traces { display: none; min-width: 0; }
.trace-item {
  display: grid;
  gap: 6px;
  width: 100%;
  padding: 14px 8px;
  color: var(--student-text);
  background: transparent;
  border: 0;
  border-top: 1px solid var(--portal-line);
  text-align: start;
  font: 14px/1.45 var(--font-body);
  cursor: pointer;
}
.trace-item__heading, .trace-item__facts { display: flex; align-items: center; gap: 6px 12px; }
.trace-item__heading { justify-content: space-between; }
.trace-item__heading strong { overflow-wrap: anywhere; font-weight: 620; }
.trace-item__summary { min-width: 0; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; font-size: 13px; color: var(--portal-secondary); }
.trace-item__facts { flex-wrap: wrap; font-size: 12px; color: var(--student-muted); font-variant-numeric: tabular-nums; }
.trace-item__facts .el-icon { margin-left: auto; }
.trace-item[aria-pressed="true"] { background: var(--student-accent-soft); }
.trace-item:focus-visible { outline-offset: -2px; }
@media (hover: hover) {
  .trace-item:hover { background: var(--student-hover); }
}
@container records (max-width: 790px) {
  .compact-traces { display: block; overflow-y: auto; }
}
</style>
