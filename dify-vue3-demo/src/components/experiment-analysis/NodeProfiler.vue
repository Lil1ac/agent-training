<template>
  <div class="node-profiler">
    <p class="node-profiler-desc">各节点耗时与 Token 占比，便于发现瓶颈与「吞金」节点。</p>
    <div v-if="rows.length === 0" class="node-profiler-empty">
      <span>暂无节点级数据</span>
    </div>
    <div v-else class="node-profiler-content">
      <div class="node-profiler-timeline">
        <div
          v-for="(row, i) in rows"
          :key="i"
          class="node-profiler-bar-wrap"
          :title="`${row.title}: ${row.durationText}${row.tokens >= 0 ? ', ' + row.tokens + ' Token' : ''}`"
        >
          <span class="node-profiler-label">{{ row.title }}</span>
          <div class="node-profiler-bar-track">
            <div
              class="node-profiler-bar node-profiler-bar--duration"
              :style="{ width: row.durationPct + '%' }"
            />
          </div>
          <span class="node-profiler-meta">{{ row.durationText }}</span>
          <span v-if="row.tokens >= 0" class="node-profiler-meta node-profiler-meta--token">{{ row.tokens }} Token</span>
        </div>
      </div>
      <el-table :data="rows" size="small" class="node-profiler-table" stripe>
        <el-table-column prop="title" label="节点" min-width="120" show-overflow-tooltip />
        <el-table-column prop="durationText" label="耗时" width="90" />
        <el-table-column label="耗时占比" width="100">
          <template #default="{ row }">
            {{ row.durationPct.toFixed(1) }}%
          </template>
        </el-table-column>
        <el-table-column label="Token" width="90">
          <template #default="{ row }">
            {{ row.tokens >= 0 ? row.tokens : '—' }}
          </template>
        </el-table-column>
        <el-table-column v-if="totalTokens > 0" label="Token 占比" width="100">
          <template #default="{ row }">
            {{ row.tokens >= 0 && totalTokens > 0 ? (row.tokens / totalTokens * 100).toFixed(1) + '%' : '—' }}
          </template>
        </el-table-column>
      </el-table>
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
</script>

<style scoped>
.node-profiler {
  padding: 12px 0;
  font-size: 13px;
}

.node-profiler-desc {
  margin: 0 0 14px;
  color: var(--panel-muted, #64748b);
  font-size: 12px;
}

.node-profiler-empty {
  padding: 24px;
  text-align: center;
  color: var(--panel-muted, #94a3b8);
}

.node-profiler-content {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.node-profiler-timeline {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.node-profiler-bar-wrap {
  display: grid;
  grid-template-columns: 120px 1fr 70px 80px;
  align-items: center;
  gap: 10px;
}

.node-profiler-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--panel-text, #0f172a);
}

.node-profiler-bar-track {
  height: 20px;
  background: var(--panel-bg, #f1f5f9);
  border-radius: 4px;
  overflow: hidden;
}

.node-profiler-bar {
  height: 100%;
  border-radius: 4px;
  min-width: 2px;
}

.node-profiler-bar--duration {
  background: var(--el-color-primary, #00B578);
  opacity: 0.85;
}

.node-profiler-meta {
  font-size: 11px;
  font-family: 'JetBrains Mono', ui-monospace, monospace;
  color: var(--panel-muted, #64748b);
}

.node-profiler-meta--token {
  text-align: right;
}

.node-profiler-table {
  margin-top: 4px;
}
</style>
