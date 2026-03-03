<template>
  <StepCardFrame
    :step="step"
    type-label="代码执行"
    :title="step.title || '代码执行'"
    card-class="edp-card--code"
  >
    <div class="edp-code-section">
      <!-- 代码块：专属样式（始终展示，无代码时显示占位） -->
      <div class="edp-code-block edp-code-block--source">
        <div class="edp-code-block-header">
          <span class="edp-code-label">代码</span>
          <span v-if="codeLanguage" class="edp-code-lang-badge">{{ codeLanguage }}</span>
        </div>
        <div class="edp-code-block-body">
          <pre v-if="codeText" class="edp-code-source"><code>{{ codeText }}</code></pre>
          <div v-else class="edp-code-placeholder">（无代码或未记录）</div>
        </div>
      </div>

      <!-- 输入（除 code/language 外的其他入参） -->
      <div v-if="inputFields.length" class="edp-code-block">
        <span class="edp-code-label">输入</span>
        <div class="edp-code-box">
          <div v-for="(f, i) in inputFields" :key="'in-' + i" class="edp-code-row">
            <span class="edp-code-key">{{ f.label }}</span>
            <div class="edp-code-value-wrap">
              <span v-if="f.expandable && !expandedSet.has(f.expandId)" class="edp-code-preview">
                {{ f.preview }}
                <button type="button" class="edp-code-expand-btn" @click="toggleExpand(f.expandId)">展开</button>
              </span>
              <pre v-else class="edp-code-value">{{ f.value }}</pre>
            </div>
          </div>
        </div>
      </div>

      <!-- 输出 -->
      <div v-if="outputFields.length" class="edp-code-block">
        <span class="edp-code-label">输出</span>
        <div class="edp-code-box">
          <div v-for="(f, i) in outputFields" :key="'out-' + i" class="edp-code-row">
            <span class="edp-code-key">{{ f.label }}</span>
            <div class="edp-code-value-wrap">
              <span v-if="f.expandable && !expandedSet.has(f.expandId)" class="edp-code-preview">
                {{ f.preview }}
                <button type="button" class="edp-code-expand-btn" @click="toggleExpand(f.expandId)">展开</button>
              </span>
              <pre v-else class="edp-code-value">{{ f.value }}</pre>
            </div>
          </div>
        </div>
      </div>

      <!-- 运行中 -->
      <div v-if="isRunning" class="edp-code-running">执行中…</div>

      <!-- 无数据 -->
      <div v-if="!inputFields.length && !outputFields.length && !isRunning" class="edp-code-empty">(无输入输出)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import type { ExecutionTrace, ParsedStep } from './shared'

const TRUNCATE_LEN = 80

/** 代码节点配置（来自画布节点 data），SSE 不返回代码时从此处取 */
export interface CodeNodeConfig {
  code?: string
  code_language?: string
}

const props = defineProps<{
  step: ParsedStep
  /** 执行记录：SSE 不返回代码，需从 trace.inputs（运行输入）取代码 */
  trace?: ExecutionTrace | null
  /** 当前工作流中该节点的配置（画布/属性面板里的代码），优先用于展示代码 */
  nodeConfig?: CodeNodeConfig | null
}>()

const expandedSet = ref(new Set<string>())
function toggleExpand(id: string) {
  expandedSet.value = new Set(expandedSet.value).add(id)
}

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)
const processData = computed(() => (props.step.process_data || {}) as Record<string, unknown>)
/** 运行输入（发起执行时传入），SSE 不会回带代码，代码只在此处 */
const runInputs = computed(() => (props.trace?.inputs && typeof props.trace.inputs === 'object' ? props.trace.inputs : {}) as Record<string, unknown>)

/** 可能的代码字段键（兼容 Dify / 不同后端） */
const CODE_KEYS = ['code', 'code_content', 'script'] as const

/** 代码内容：优先从节点配置（画布）取，再 trace.inputs、step.inputs，SSE 不返回代码 */
const codeText = computed(() => {
  const cfg = props.nodeConfig
  if (cfg?.code != null) {
    const s = typeof cfg.code === 'string' ? cfg.code : formatValueFull(cfg.code)
    if (s.trim()) return s
  }
  const sources = [runInputs.value, inp.value, processData.value] as Record<string, unknown>[]
  for (const src of sources) {
    for (const key of CODE_KEYS) {
      const raw = src[key]
      if (raw != null) {
        const s = formatValueFull(raw)
        if (s.trim()) return s
      }
    }
  }
  return ''
})

/** 代码语言标签：优先节点配置，再 trace.inputs，再 step.inputs */
const codeLanguage = computed(() => {
  const cfg = props.nodeConfig
  if (cfg?.code_language != null) {
    const s = typeof cfg.code_language === 'string' ? cfg.code_language : formatValueFull(cfg.code_language)
    if (s) return s
  }
  const lang = runInputs.value.language ?? runInputs.value.code_language ?? inp.value.language ?? inp.value.code_language
  if (lang == null) return ''
  const s = formatValueFull(lang)
  return s || ''
})

/** 输入中忽略的键（代码/语言在专属代码块中展示，不再在「输入」里重复） */
const INPUT_SKIP_KEYS = new Set(['code', 'code_content', 'script', 'language', 'code_language'])

const inputFields = computed(() => {
  return Object.entries(inp.value)
    .filter(([k]) => !INPUT_SKIP_KEYS.has(k))
    .map(([k, v]) => toDisplayField(k, formatValueFull(v), 'in'))
})

const outputFields = computed(() => {
  if (out.value.result !== undefined) {
    return [toDisplayField('result', formatValueFull(out.value.result), 'out')]
  }
  return Object.entries(out.value).map(([k, v]) => toDisplayField(k, formatValueFull(v), 'out'))
})

function toDisplayField(label: string, value: string, prefix: 'in' | 'out') {
  const expandId = `${prefix}-${label}`
  const str = value
  const expandable = str.length > TRUNCATE_LEN
  const preview = expandable ? str.slice(0, TRUNCATE_LEN) + '…' : str
  return { label, value, preview, expandable, expandId }
}

/** 运行中：无输出且有输入或为 node_started */
const isRunning = computed(() => {
  if (props.step.event === 'node_started') return true
  const hasOut = Object.keys(out.value).length > 0
  const hasIn = Object.keys(inp.value).length > 0
  return hasIn && !hasOut
})
</script>

<style scoped>
.edp-code-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-code-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

/* 代码块专属样式 */
.edp-code-block--source {
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--panel-border);
  background: #1e293b;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.08);
}

.edp-code-block-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 14px;
  background: #0f172a;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
}

.edp-code-block--source .edp-code-label {
  color: #94a3b8;
}

.edp-code-lang-badge {
  font-size: 10px;
  font-weight: 600;
  padding: 2px 8px;
  border-radius: 4px;
  background: #334155;
  color: #cbd5e1;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  font-family: ui-monospace, 'SF Mono', 'Cascadia Code', Consolas, monospace;
}

.edp-code-block-body {
  max-height: 320px;
  overflow: auto;
  padding: 12px 14px;
}

.edp-code-source {
  margin: 0;
  font-family: ui-monospace, 'SF Mono', 'Cascadia Code', 'JetBrains Mono', Consolas, monospace;
  font-size: 13px;
  line-height: 1.6;
  color: #e2e8f0;
  white-space: pre;
  word-break: normal;
  tab-size: 4;
}

.edp-code-source code {
  font-family: inherit;
  font-size: inherit;
  color: inherit;
}

.edp-code-placeholder {
  margin: 0;
  font-size: 13px;
  color: #64748b;
  font-style: italic;
}

.edp-code-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-code-box {
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-code-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 12px;
}

.edp-code-row:last-child {
  margin-bottom: 0;
}

.edp-code-key {
  font-weight: 600;
  color: #475569;
  font-family: ui-monospace, monospace;
}

.edp-code-value-wrap {
  min-height: 0;
}

.edp-code-preview {
  display: inline;
  white-space: pre-wrap;
  word-break: break-word;
}

.edp-code-expand-btn {
  margin-left: 6px;
  padding: 2px 8px;
  font-size: 11px;
  color: #64748b;
  background: #e2e8f0;
  border: none;
  border-radius: 4px;
  cursor: pointer;
}

.edp-code-expand-btn:hover {
  background: #cbd5e1;
  color: #475569;
}

.edp-code-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: #334155;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 320px;
  overflow-y: auto;
}

.edp-code-running {
  font-size: 12px;
  color: var(--panel-muted);
  font-style: italic;
}

.edp-code-empty {
  color: var(--panel-muted);
  font-size: 13px;
}
</style>
