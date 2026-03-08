<template>
  <div class="node-profiler">
    <div class="node-profiler__head">
      <p class="node-profiler__desc">各节点耗时与 Token 占比，便于发现瓶颈与「吞金」节点。</p>
      <div v-if="rows.length > 0" class="node-profiler__summary">
        <span class="node-profiler__summary-item">
          <span class="node-profiler__summary-label">总耗时</span>
          <span class="node-profiler__summary-value">{{ totalDurationText }}</span>
        </span>
        <span v-if="totalTokens > 0" class="node-profiler__summary-item">
          <span class="node-profiler__summary-label">总 Token</span>
          <span class="node-profiler__summary-value">{{ totalTokens }}</span>
        </span>
      </div>
    </div>
    <div v-if="rows.length === 0" class="node-profiler__empty">
      <span class="node-profiler__empty-icon">—</span>
      <p class="node-profiler__empty-text">暂无节点级数据</p>
      <p class="node-profiler__empty-hint">本次运行未记录各节点耗时与 Token</p>
    </div>
    <div v-else class="node-profiler__content">
      <section class="node-profiler__section">
        <h4 class="node-profiler__section-title">耗时分布</h4>
        <div class="node-profiler__timeline">
          <div
            v-for="(row, i) in rows"
            :key="i"
            class="node-profiler__bar-wrap"
            :title="`${row.title}: ${row.durationText}${row.tokens >= 0 ? ', ' + row.tokens + ' Token' : ''}`"
          >
            <span class="node-profiler__label">{{ row.title }}</span>
            <div class="node-profiler__track">
              <div
                class="node-profiler__bar"
                :style="{ width: row.durationPct + '%' }"
              />
            </div>
            <span class="node-profiler__meta">{{ row.durationText }}</span>
            <span v-if="row.tokens >= 0" class="node-profiler__meta node-profiler__meta--token">{{ row.tokens }}</span>
          </div>
        </div>
      </section>
      <section class="node-profiler__section">
        <h4 class="node-profiler__section-title">明细</h4>
        <div class="node-profiler__table-wrap">
          <el-table :data="rows" size="small" class="node-profiler__table">
            <el-table-column prop="title" label="节点" min-width="120" show-overflow-tooltip />
            <el-table-column prop="durationText" label="耗时" width="88" align="right" />
            <el-table-column label="占比" width="72" align="right">
              <template #default="{ row }">
                {{ row.durationPct.toFixed(1) }}%
              </template>
            </el-table-column>
            <el-table-column label="Token" width="72" align="right">
              <template #default="{ row }">
                {{ row.tokens >= 0 ? row.tokens : '—' }}
              </template>
            </el-table-column>
            <el-table-column v-if="totalTokens > 0" label="Token 占比" width="88" align="right">
              <template #default="{ row }">
                {{ row.tokens >= 0 && totalTokens > 0 ? (row.tokens / totalTokens * 100).toFixed(1) + '%' : '—' }}
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import { parseNodeSteps, getSummaryFromParsedLogs } from '@/utils/executionTraceParse'

const props = defineProps<{
  trace: ExecutionTrace
}>()

function stepToken(step: ParsedStep): number {
  const out = step.outputs as Record<string, unknown> | undefined
  if (!out) return -1
  const usage = out.usage as { total_tokens?: number } | undefined
  if (usage?.total_tokens != null) return Number(usage.total_tokens)
  if (typeof out.total_tokens === 'number') return out.total_tokens
  return -1
}

function formatDuration(seconds: number | undefined | null): string {
  if (seconds == null) return '—'
  if (seconds < 1) return `${(seconds * 1000).toFixed(0)} ms`
  return `${seconds.toFixed(2)} s`
}

const rows = computed(() => {
  const steps = parseNodeSteps(props.trace)
  if (steps.length === 0) return []
  const totalMs = (props.trace.durationMs ?? 0) / 1000
  const totalSec = totalMs > 0 ? totalMs : steps.reduce((s, st) => s + (st.elapsed_time ?? 0), 0)
  return steps.map((step) => {
    const elapsed = step.elapsed_time ?? 0
    const pct = totalSec > 0 ? (elapsed / totalSec) * 100 : 0
    const tokens = stepToken(step)
    return {
      title: step.title || step.node_type || step.node_id || '节点',
      durationText: formatDuration(step.elapsed_time),
      durationPct: pct,
      tokens
    }
  })
})

const totalTokens = computed(() => {
  const summary = getSummaryFromParsedLogs(props.trace.parsedLogs)
  const t = summary?.total_tokens
  return typeof t === 'number' ? t : 0
})

const totalDurationText = computed(() => formatDuration((props.trace.durationMs ?? 0) / 1000))
</script>

<style scoped>
/* 实训系统风格：与执行详情一致 */
.node-profiler {
  --np-bg: var(--panel-bg, #f5f2ed);
  --np-surface: var(--panel-surface, #fdfcfa);
  --np-border: var(--panel-border, #e8e4dd);
  --np-text: var(--panel-text, #1c1917);
  --np-muted: var(--panel-muted, #57534e);
  --np-accent: var(--panel-accent, #0d5c54);
  --np-accent-light: rgba(13, 92, 84, 0.12);
  padding: 14px 16px;
  font-size: 13px;
  min-height: 0;
  overflow-y: auto;
  background: var(--np-bg);
}

.node-profiler__head {
  margin-bottom: 16px;
}

.node-profiler__desc {
  margin: 0 0 10px;
  color: var(--np-muted);
  font-size: 12px;
  line-height: 1.5;
}

.node-profiler__summary {
  display: flex;
  align-items: center;
  gap: 20px;
}

.node-profiler__summary-item {
  display: inline-flex;
  flex-direction: column;
  gap: 2px;
}

.node-profiler__summary-label {
  font-size: 10px;
  font-weight: 600;
  color: var(--np-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.node-profiler__summary-value {
  font-size: 14px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--np-accent);
}

.node-profiler__empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 40px 24px;
  text-align: center;
}

.node-profiler__empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  margin-bottom: 12px;
  font-size: 20px;
  color: var(--np-border);
  background: var(--np-surface);
  border: 1px dashed var(--np-border);
  border-radius: 12px;
}

.node-profiler__empty-text {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 500;
  color: var(--np-text);
}

.node-profiler__empty-hint {
  margin: 0;
  font-size: 12px;
  color: var(--np-muted);
  line-height: 1.45;
}

.node-profiler__content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.node-profiler__section {
  background: var(--np-surface);
  border: 1px solid var(--np-border);
  border-radius: 10px;
  padding: 14px 16px;
}

.node-profiler__section-title {
  margin: 0 0 12px;
  font-size: 12px;
  font-weight: 600;
  color: var(--np-text);
  letter-spacing: 0.02em;
}

.node-profiler__timeline {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.node-profiler__bar-wrap {
  display: grid;
  grid-template-columns: 130px 1fr 72px 56px;
  align-items: center;
  gap: 12px;
}

.node-profiler__label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-weight: 500;
  color: var(--np-text);
}

.node-profiler__track {
  height: 22px;
  background: var(--np-accent-light);
  border-radius: 6px;
  overflow: hidden;
}

.node-profiler__bar {
  height: 100%;
  border-radius: 6px;
  min-width: 4px;
  background: var(--np-accent);
  transition: width 0.25s ease;
}

.node-profiler__meta {
  font-size: 11px;
  font-family: ui-monospace, 'JetBrains Mono', monospace;
  font-variant-numeric: tabular-nums;
  color: var(--np-muted);
  text-align: right;
}

.node-profiler__meta--token {
  min-width: 3ch;
}

.node-profiler__table-wrap {
  border-radius: 8px;
  overflow: hidden;
  border: 1px solid var(--np-border);
}

.node-profiler__table :deep(.el-table) {
  --el-table-border-color: var(--np-border);
  --el-table-header-bg-color: var(--np-bg);
}

.node-profiler__table :deep(.el-table th.el-table__cell) {
  font-size: 11px;
  font-weight: 600;
  color: var(--np-muted);
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.node-profiler__table :deep(.el-table td.el-table__cell) {
  font-size: 12px;
  color: var(--np-text);
}

.node-profiler__table :deep(.el-table__row:hover > td) {
  background: var(--np-accent-light) !important;
}
</style>
