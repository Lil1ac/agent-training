<template>
  <StepCardFrame
    :step="step"
    type-label="迭代"
    :title="step.title || '迭代'"
    card-class="edp-card--iteration"
  >
    <div class="edp-iter-section">
      <!-- 运行中：与循环一致，计划轮数 + 迭代列表 -->
      <template v-if="isRunning">
        <div class="edp-iter-row">
          <span class="edp-iter-label">状态</span>
          <span class="edp-iter-value edp-iter-value--running">运行中</span>
        </div>
        <div v-if="plannedSteps != null" class="edp-iter-row">
          <span class="edp-iter-label">计划轮数</span>
          <span class="edp-iter-value">{{ plannedSteps }}</span>
        </div>
        <div v-if="iteratorList.length" class="edp-iter-subsection">
          <span class="edp-iter-sublabel">迭代列表</span>
          <div class="edp-iter-box">
            <div v-for="(item, idx) in iteratorList" :key="idx" class="edp-iter-dur-line">
              第 {{ idx + 1 }} 项: {{ formatItem(item) }}
            </div>
          </div>
        </div>
      </template>

      <!-- 已完成：与循环一致，完成轮数 → 每轮耗时 → 结果 → 用量 -->
      <template v-else-if="hasStructuredData">
        <div v-if="outputList.length > 0" class="edp-iter-row">
          <span class="edp-iter-label">完成轮数</span>
          <span class="edp-iter-value edp-iter-value--highlight">{{ outputList.length }} 轮</span>
        </div>
        <div v-if="durationMapSummary.length" class="edp-iter-subsection">
          <span class="edp-iter-sublabel">每轮耗时</span>
          <div class="edp-iter-box">
            <div v-for="(line, i) in durationMapSummary" :key="i" class="edp-iter-dur-line">{{ line }}</div>
          </div>
        </div>
        <div v-if="resultPreview" class="edp-iter-subsection">
          <span class="edp-iter-sublabel">结果</span>
          <div class="edp-iter-result">{{ resultPreview }}</div>
        </div>
        <div v-if="usageSummary" class="edp-iter-row">
          <span class="edp-iter-label">用量</span>
          <span class="edp-iter-value">{{ usageSummary }}</span>
        </div>
        <div v-if="!outputList.length && !durationMapSummary.length && !resultPreview && !usageSummary" class="edp-iter-empty">
          （迭代已结束，无输出）
        </div>
      </template>

      <template v-else>
        <div v-if="iteratorValue" class="edp-iter-row">
          <span class="edp-iter-label">iterator</span>
          <span class="edp-iter-value">{{ iteratorValue }}</span>
        </div>
        <div v-if="outputFields.length" class="edp-iter-box">
          <div v-for="(f, i) in outputFields" :key="i" class="edp-iter-row">
            <span class="edp-iter-label">{{ f.label }}</span>
            <span class="edp-iter-value">{{ f.value }}</span>
          </div>
        </div>
        <div v-if="!iteratorValue && !outputFields.length" class="edp-iter-empty">（无输入输出）</div>
      </template>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)
const meta = computed(() => (props.step.execution_metadata || {}) as Record<string, unknown>)
/** iteration_started 事件可能带 metadata.iteration_length */
const stepMeta = computed(() => (props.step as Record<string, unknown>).metadata as Record<string, unknown> | undefined)

/** 运行中：无 output 且为 iteration_started，或有 iteration_length 无 output */
const isRunning = computed(() => {
  if (props.step.event === 'iteration_started') return true
  const hasOutput = Array.isArray(out.value?.output) && (out.value?.output as unknown[]).length > 0
  const iterationLength = stepMeta.value?.iteration_length ?? meta.value?.iteration_length
  return iterationLength != null && !hasOutput
})

/** 计划轮数：metadata.iteration_length 或 inputs 数组长度 */
const plannedSteps = computed(() => {
  const n = stepMeta.value?.iteration_length ?? meta.value?.iteration_length
  if (typeof n === 'number' && !Number.isNaN(n)) return n
  const arr = inp.value.iterator_selector ?? inp.value.iterator
  return Array.isArray(arr) ? arr.length : null
})

/** 输入：inputs.iterator_selector 或 inputs.iterator，待迭代列表 */
const iteratorList = computed((): unknown[] => {
  const raw = inp.value.iterator_selector ?? inp.value.iterator
  return Array.isArray(raw) ? raw : []
})

/** 输出：outputs.output，每轮结果组成的数组 */
const outputList = computed((): unknown[] => {
  const raw = out.value.output
  return Array.isArray(raw) ? raw : []
})

const hasStructuredData = computed(() => iteratorList.value.length > 0 || outputList.value.length > 0)

/** 与循环一致：结果整块展示，多轮用换行拼接 */
const resultPreview = computed(() => {
  const list = outputList.value
  if (!list.length) return ''
  return list
    .map((item, i) => {
      const text = formatItem(item)
      return text ? `${i + 1}. ${text}` : ''
    })
    .filter(Boolean)
    .join('\n\n')
})

function formatItem(item: unknown): string {
  if (item == null) return '—'
  if (typeof item === 'string') return item
  if (typeof item === 'number' || typeof item === 'boolean') return String(item)
  return formatValueFull(item)
}

/** 每轮耗时：execution_metadata.iteration_duration_map，与循环一致格式 */
const durationMapSummary = computed(() => {
  const map = meta.value.iteration_duration_map as Record<string, number> | undefined
  if (!map || typeof map !== 'object') return []
  return Object.entries(map)
    .sort(([a], [b]) => Number(a) - Number(b))
    .map(([round, sec]) => `第 ${Number(round) + 1} 轮: ${formatDuration(sec)}`)
})

function formatDuration(sec: number): string {
  if (sec >= 1) return `${sec.toFixed(2)}s`
  return `${(sec * 1000).toFixed(0)}ms`
}

/** 总用量：execution_metadata.total_tokens、total_price */
const usageSummary = computed(() => {
  const tokens = meta.value.total_tokens
  const price = meta.value.total_price
  const parts: string[] = []
  if (tokens != null) parts.push(`Token: ${tokens}`)
  if (price != null) parts.push(`费用: ${price}`)
  return parts.length ? parts.join(' · ') : ''
})

/** 兼容：无列表时的 iterator 原始值 */
const iteratorValue = computed(() =>
  inp.value.iterator !== undefined && !Array.isArray(inp.value.iterator)
    ? formatValueFull(inp.value.iterator)
    : inp.value.iterator_selector !== undefined && !Array.isArray(inp.value.iterator_selector)
      ? formatValueFull(inp.value.iterator_selector)
      : ''
)

const outputFields = computed(() => {
  if (outputList.value.length > 0) return []
  if (out.value.result !== undefined) {
    return [{ label: 'result', value: formatValueFull(out.value.result) }]
  }
  if (Object.keys(out.value).length) {
    return Object.entries(out.value).map(([k, v]) => ({ label: k, value: formatValueFull(v) }))
  }
  return []
})
</script>

<style scoped>
.edp-iter-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-iter-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 12px;
}

.edp-iter-label,
.edp-iter-sublabel {
  font-weight: 600;
  color: var(--panel-muted);
  min-width: 72px;
  flex-shrink: 0;
}

.edp-iter-value {
  word-break: break-word;
  color: var(--panel-text);
}

.edp-iter-value--running {
  color: #1d4ed8;
  font-weight: 500;
}

.edp-iter-value--highlight {
  font-weight: 600;
  color: #1d4ed8;
}

.edp-iter-subsection {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-iter-sublabel {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-iter-box {
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-iter-dur-line {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
  color: var(--text-color-secondary);
  margin-bottom: 4px;
}

.edp-iter-dur-line:last-child {
  margin-bottom: 0;
}

.edp-iter-result {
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

.edp-iter-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
