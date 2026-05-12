<template>
  <StepCardFrame
    :step="step"
    type-label="循环"
    :title="step.title || '循环'"
    card-class="edp-card--loop"
  >
    <div class="edp-loop-section">
      <!-- 运行中：展示循环配置 -->
      <template v-if="isRunning">
        <div class="edp-loop-row">
          <span class="edp-loop-label">状态</span>
          <span class="edp-loop-value edp-loop-value--running">运行中</span>
        </div>
        <div v-if="loopLength != null" class="edp-loop-row">
          <span class="edp-loop-label">计划轮数</span>
          <span class="edp-loop-value">{{ loopLength }}</span>
        </div>
        <div v-if="loopCount != null" class="edp-loop-row">
          <span class="edp-loop-label">循环次数</span>
          <span class="edp-loop-value">{{ loopCount }}</span>
        </div>
        <div v-if="hasInitialInputs" class="edp-loop-subsection">
          <span class="edp-loop-sublabel">初始输入</span>
          <div class="edp-loop-box">
            <div v-for="f in initialInputFields" :key="f.key" class="edp-loop-initial-row">
              <span class="edp-loop-label">{{ f.key }}</span>
              <div class="edp-loop-value-cell">
                <template v-if="f.expandable && !expandedSet.has(f.key)">
                  <span class="edp-loop-value">{{ f.preview }}</span>
                  <button type="button" class="edp-loop-expand-btn" @click="toggleExpand(f.key)">展开</button>
                </template>
                <span v-else class="edp-loop-value">{{ f.display }}</span>
              </div>
            </div>
          </div>
        </div>
      </template>

      <!-- 已完成：展示轮数、耗时、输出摘要 -->
      <template v-else>
        <div v-if="loopRound != null" class="edp-loop-row">
          <span class="edp-loop-label">完成轮数</span>
          <span class="edp-loop-value edp-loop-value--highlight">{{ loopRound }} 轮</span>
        </div>
        <div v-if="durationMapSummary.length" class="edp-loop-subsection">
          <span class="edp-loop-sublabel">每轮耗时</span>
          <div class="edp-loop-box">
            <div v-for="(line, i) in durationMapSummary" :key="i" class="edp-loop-dur-line">{{ line }}</div>
          </div>
        </div>
        <div v-if="resultPreview" class="edp-loop-subsection">
          <span class="edp-loop-sublabel">结果</span>
          <div class="edp-loop-result">{{ resultPreview }}</div>
        </div>
        <div v-if="!loopRound && !resultPreview && !durationMapSummary.length" class="edp-loop-empty">
          （循环已结束，无输出）
        </div>
      </template>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const TRUNCATE_LEN = 80

const props = defineProps<{
  step: ParsedStep
}>()

const expandedSet = ref(new Set<string>())
function toggleExpand(key: string) {
  expandedSet.value = new Set(expandedSet.value).add(key)
}

const isRunning = computed(() => props.step.event === 'loop_started')

const loopRound = computed(() => {
  const step = props.step
  if (step.loop_round != null) return step.loop_round
  const out = step.outputs as Record<string, unknown> | undefined
  return out?.loop_round != null ? Number(out.loop_round) : null
})

const meta = computed(() => (props.step as Record<string, unknown>).metadata as Record<string, unknown> | undefined)
const loopLength = computed(() => meta.value?.loop_length as number | undefined)
const inputs = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const loopCount = computed(() => {
  const v = inputs.value?.loop_count ?? inputs.value?.loop_count
  return v != null ? Number(v) : null
})

const sysKeys = ['sys.files', 'sys.user_id', 'sys.app_id', 'sys.workflow_id', 'sys.workflow_run_id']
const displayInputs = computed(() => {
  const inp = inputs.value
  const out: Record<string, unknown> = {}
  Object.entries(inp).forEach(([k, v]) => {
    if (sysKeys.includes(k) || k.startsWith('sys.')) return
    out[k] = v
  })
  return out
})
const hasInitialInputs = computed(() => Object.keys(displayInputs.value).length > 0)

/** 初始输入展示顺序：loop_count 优先，然后 num、context、result，其余按 key 排序 */
const INITIAL_INPUT_ORDER = ['loop_count', 'num', 'context', 'result']

const initialInputFields = computed(() => {
  const inp = displayInputs.value
  const keys = Object.keys(inp)
  const ordered = [...INITIAL_INPUT_ORDER.filter(k => keys.includes(k)), ...keys.filter(k => !INITIAL_INPUT_ORDER.includes(k)).sort()]
  return ordered.map(key => {
    const v = inp[key]
    const display = formatInputValue(v)
    const expandable = typeof v === 'string' && v.length > TRUNCATE_LEN
    const preview = expandable ? v.slice(0, TRUNCATE_LEN) + '…' : display
    return { key, display, preview, expandable }
  })
})

function formatInputValue(v: unknown): string {
  if (v == null) return '—'
  if (typeof v === 'string') return v === '' ? '（空）' : v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  try {
    return JSON.stringify(v)
  } catch {
    return String(v)
  }
}

const execMeta = computed(() => (props.step.execution_metadata || {}) as Record<string, unknown>)
const loopDurationMap = computed(() => execMeta.value?.loop_duration_map as Record<string, number> | undefined)
const durationMapSummary = computed(() => {
  const map = loopDurationMap.value
  if (!map || typeof map !== 'object') return []
  return Object.entries(map)
    .sort(([a], [b]) => Number(a) - Number(b))
    .map(([round, sec]) => `第 ${Number(round) + 1} 轮: ${formatDuration(sec)}`)
})

function formatDuration(sec: number): string {
  if (sec >= 1) return `${sec.toFixed(2)}s`
  return `${(sec * 1000).toFixed(0)}ms`
}

const resultPreview = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  if (!out) return ''
  const result = out.result ?? out.text
  if (typeof result !== 'string') return ''
  return result.trim()
})
</script>

<style scoped>
.edp-loop-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-loop-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 12px;
}

.edp-loop-label,
.edp-loop-sublabel {
  font-weight: 600;
  color: var(--panel-muted);
  min-width: 72px;
  flex-shrink: 0;
}

.edp-loop-value {
  word-break: break-word;
  color: var(--panel-text);
}

.edp-loop-value--running {
  color: #0369a1;
  font-weight: 500;
}

.edp-loop-value--highlight {
  font-weight: 600;
  color: #0369a1;
}

.edp-loop-subsection {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-loop-sublabel {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-loop-box {
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-loop-initial-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 12px;
  margin-bottom: 8px;
}

.edp-loop-initial-row:last-child {
  margin-bottom: 0;
}

.edp-loop-value-cell {
  flex: 1;
  min-width: 0;
  word-break: break-word;
  color: var(--panel-text);
}

.edp-loop-value-cell .edp-loop-value {
  white-space: pre-wrap;
}

.edp-loop-expand-btn {
  margin-left: 6px;
  padding: 2px 8px;
  font-size: 11px;
  color: var(--text-color-secondary);
  background: var(--el-fill-color-light);
  border: none;
  border-radius: 4px;
  cursor: pointer;
  flex-shrink: 0;
}

.edp-loop-expand-btn:hover {
  background: var(--el-fill-color);
  color: var(--text-color-secondary);
}

.edp-loop-dur-line {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--text-color-secondary);
}

.edp-loop-result {
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  max-height: 400px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--card-border);
}

.edp-loop-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
