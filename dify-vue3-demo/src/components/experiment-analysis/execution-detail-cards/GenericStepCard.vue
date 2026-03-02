<template>
  <StepCardFrame
    :step="step"
    :type-label="typeLabelDisplay"
    :title="step.title || step.node_id || fallbackTitle"
    :card-class="stepCardClass"
  >
    <!-- 聊天工作流 Answer 节点：友好展示 answer 正文 + 附件数量 -->
    <div v-if="isAnswerLikeOutput" class="edp-generic-section">
      <span class="edp-generic-section__label">回复</span>
      <div v-if="answerDisplayText" class="edp-answer-box">
        <div class="edp-answer-content markdown-body" v-html="answerDisplayHtml"></div>
      </div>
      <div v-if="answerFilesSummary" class="edp-answer-files">{{ answerFilesSummary }}</div>
      <div v-if="!answerDisplayText && !answerFilesSummary" class="edp-generic-empty">(无内容)</div>
    </div>
    <!-- 已知节点类型：结构化展示输入/输出（与 Dify 约定一致） -->
    <template v-else-if="structuredView">
      <div v-if="structuredView.inputFields.length" class="edp-generic-section">
        <span class="edp-generic-section__label">输入</span>
        <div class="edp-generic-box edp-structured">
          <div v-for="(f, i) in structuredView.inputFields" :key="'in-' + i" class="edp-structured-row">
            <span class="edp-structured-label">{{ f.label }}</span>
            <span class="edp-structured-value">{{ f.value }}</span>
          </div>
        </div>
      </div>
      <div v-if="structuredView.outputFields.length" class="edp-generic-section">
        <span class="edp-generic-section__label">输出</span>
        <div class="edp-generic-box edp-structured">
          <div v-for="(f, i) in structuredView.outputFields" :key="'out-' + i" class="edp-structured-row">
            <span class="edp-structured-label">{{ f.label }}</span>
            <span class="edp-structured-value">{{ f.value }}</span>
          </div>
        </div>
      </div>
      <div v-if="structuredView.inputFields.length === 0 && structuredView.outputFields.length === 0" class="edp-generic-empty">(无输入输出)</div>
    </template>
    <!-- 未知类型或无结构化：原始 JSON -->
    <template v-else>
      <div v-if="hasInputs" class="edp-generic-section">
        <span class="edp-generic-section__label">输入</span>
        <div class="edp-generic-box">
          <pre class="edp-pre">{{ formatJson(step.inputs) }}</pre>
        </div>
      </div>
      <div v-if="hasOutputs" class="edp-generic-section">
        <span class="edp-generic-section__label">输出</span>
        <div class="edp-generic-box">
          <pre class="edp-pre">{{ formatJson(step.outputs) }}</pre>
        </div>
      </div>
      <div v-if="!hasInputs && !hasOutputs" class="edp-generic-empty">(无输入输出)</div>
    </template>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { stripThinkFromText } from '@/utils/traceOutput'
import { getToolCardConfig, getToolCardConfigByTitle } from '@/components/workflow/tools'
import { formatJson } from './shared'
import type { ParsedStep } from './shared'
import StepCardFrame from './StepCardFrame.vue'

const props = defineProps<{
  step: ParsedStep
  stepIndex: number
}>()

const fallbackTitle = computed(() => `节点 ${(props.stepIndex ?? 0) + 1}`)

const hasInputs = computed(() => props.step.inputs && Object.keys(props.step.inputs).length > 0)
const hasOutputs = computed(() => props.step.outputs && Object.keys(props.step.outputs).length > 0)

const normalizedNodeType = computed(() => (props.step.node_type || '').toLowerCase().replace(/_/g, '-'))

/** 类型标签展示（与 workflow 节点类型一致） */
const typeLabelDisplay = computed(() => {
  const t = normalizedNodeType.value
  const labels: Record<string, string> = {
    'code': '代码执行',
    'http-request': 'HTTP 请求',
    'if-else': 'IF-ELSE',
    'question-classifier': '问题分类',
    'tool': '工具',
    'variable-aggregator': '变量聚合器',
    'assigner': '变量赋值',
    'parameter-extractor': '参数提取',
    'document-extractor': '文档解析',
    'list-operator': '列表操作',
    'loop': '循环',
    'loop-start': '循环开始',
    'loop-end': '退出循环',
    'iteration': '迭代',
    'iteration-start': '迭代开始',
    'answer': '直接回复',
    'template-transform': '模板转换'
  }
  return labels[t] || props.step.node_type || '节点'
})

/** 卡片样式类（与 StepCardFrame 中 edp-card--xxx 对应） */
const stepCardClass = computed(() => {
  const t = normalizedNodeType.value
  const map: Record<string, string> = {
    'code': 'edp-card--code',
    'http-request': 'edp-card--http',
    'if-else': 'edp-card--ifelse',
    'question-classifier': 'edp-card--question-classifier',
    'tool': 'edp-card--tool',
    'variable-aggregator': 'edp-card--variable-aggregator',
    'assigner': 'edp-card--assigner',
    'parameter-extractor': 'edp-card--parameter-extractor',
    'document-extractor': 'edp-card--document-extractor',
    'list-operator': 'edp-card--list-operator',
    'loop': 'edp-card--loop',
    'iteration': 'edp-card--iteration',
    'answer': 'edp-card--answer',
    'template-transform': 'edp-card--template'
  }
  return map[t] || 'edp-card--generic'
})

/** 聊天工作流 Answer 节点输出形如 { answer: string, files?: any[] }，友好展示不展示原始 JSON */
const isAnswerLikeOutput = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  return out && typeof out.answer === 'string'
})

const answerDisplayText = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  const text = out?.answer
  if (typeof text !== 'string') return ''
  return stripThinkFromText(text).trim()
})

const answerDisplayHtml = computed(() =>
  answerDisplayText.value ? renderMarkdown(answerDisplayText.value) : ''
)

const answerFilesSummary = computed(() => {
  const out = props.step.outputs as Record<string, unknown> | undefined
  const files = out?.files
  if (!Array.isArray(files)) return ''
  return files.length > 0 ? `附件：${files.length} 个文件` : ''
})

function fmtVal(v: unknown): string {
  if (v == null) return '—'
  if (typeof v === 'string') return v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  try {
    const s = JSON.stringify(v)
    return s.length > 200 ? s.slice(0, 200) + '…' : s
  } catch {
    return String(v)
  }
}

/** 按节点类型生成结构化输入/输出（与 Dify 约定一致） */
const structuredView = computed(() => {
  const step = props.step
  const type = normalizedNodeType.value
  const inp = (step.inputs || {}) as Record<string, unknown>
  const out = (step.outputs || {}) as Record<string, unknown>
  const inputFields: { label: string; value: string }[] = []
  const outputFields: { label: string; value: string }[] = []

  switch (type) {
    case 'code':
      Object.entries(inp).forEach(([k, v]) => { inputFields.push({ label: k, value: fmtVal(v) }) })
      if (out.result !== undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      else Object.entries(out).forEach(([k, v]) => { outputFields.push({ label: k, value: fmtVal(v) }) })
      break
    case 'http-request':
      if (inp.method != null) inputFields.push({ label: 'method', value: String(inp.method) })
      if (inp.url != null) inputFields.push({ label: 'url', value: String(inp.url) })
      if (inp.body != null) inputFields.push({ label: 'body', value: fmtVal(inp.body) })
      if (out.status_code != null) outputFields.push({ label: 'status_code', value: String(out.status_code) })
      if (out.body !== undefined) outputFields.push({ label: 'body', value: fmtVal(out.body) })
      break
    case 'if-else':
      if (inp.condition_result != null) inputFields.push({ label: '条件结果', value: fmtVal(inp.condition_result) })
      if (out.result != null) outputFields.push({ label: '分支', value: fmtVal(out.result) })
      break
    case 'question-classifier':
      if (inp.query != null) inputFields.push({ label: 'query', value: fmtVal(inp.query) })
      if (out.result != null || out.class != null) outputFields.push({ label: '分类', value: fmtVal(out.result ?? out.class) })
      break
    case 'tool': {
      const providerName = (inp.provider_name ?? '') as string
      const toolName = (inp.tool_name ?? '') as string
      const stepTitle = (step.title ?? '') as string
      let cardConfig = (providerName || toolName) ? getToolCardConfig(providerName, toolName) : undefined
      if (!cardConfig && stepTitle) cardConfig = getToolCardConfigByTitle(stepTitle)
      if (cardConfig) {
        cardConfig.inputFields.forEach((f) => {
          if (inp[f.key] !== undefined) inputFields.push({ label: f.label, value: fmtVal(inp[f.key]) })
        })
        cardConfig.outputFields.forEach((f) => {
          if (out[f.key] !== undefined) outputFields.push({ label: f.label, value: fmtVal(out[f.key]) })
        })
        if (inputFields.length === 0 && outputFields.length === 0) {
          if (inp.tool_name != null) inputFields.push({ label: '工具', value: String(inp.tool_name) })
          if (out.text !== undefined) outputFields.push({ label: '当前时间', value: fmtVal(out.text) })
          else if (out.result !== undefined) outputFields.push({ label: '结果', value: fmtVal(out.result) })
        }
      } else {
        if (inp.tool_name != null) inputFields.push({ label: '工具', value: String(inp.tool_name) })
        const hiddenOutputKeys = new Set(['files', 'json'])
        if (out.text !== undefined) outputFields.push({ label: '当前时间', value: fmtVal(out.text) })
        else if (out.result !== undefined) outputFields.push({ label: '结果', value: fmtVal(out.result) })
        else Object.entries(out).forEach(([k, v]) => { if (!hiddenOutputKeys.has(k)) outputFields.push({ label: k, value: fmtVal(v) }) })
      }
      break
    }
    case 'variable-aggregator':
      if (inp.variables != null) inputFields.push({ label: '变量', value: fmtVal(inp.variables) })
      if (out.result !== undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      break
    case 'assigner':
      if (inp.items != null) inputFields.push({ label: '赋值项', value: fmtVal(inp.items) })
      if (out.result !== undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      break
    case 'parameter-extractor':
      if (inp.query != null) inputFields.push({ label: 'query', value: fmtVal(inp.query) })
      if (out.result !== undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      break
    case 'document-extractor':
      if (inp.document != null || inp.file != null) inputFields.push({ label: '文档', value: fmtVal(inp.document ?? inp.file) })
      if (out.text != null) outputFields.push({ label: 'text', value: fmtVal(out.text) })
      if (out.result !== undefined && out.text === undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      break
    case 'list-operator':
      if (inp.list != null) inputFields.push({ label: 'list', value: fmtVal(inp.list) })
      if (inp.operation != null) inputFields.push({ label: 'operation', value: String(inp.operation) })
      if (out.result !== undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      break
    case 'loop':
    case 'loop-start':
    case 'loop-end':
      if (Object.keys(inp).length) Object.entries(inp).forEach(([k, v]) => { inputFields.push({ label: k, value: fmtVal(v) }) })
      if (Object.keys(out).length) Object.entries(out).forEach(([k, v]) => { outputFields.push({ label: k, value: fmtVal(v) }) })
      break
    case 'iteration':
    case 'iteration-start':
      if (inp.iterator != null) inputFields.push({ label: 'iterator', value: fmtVal(inp.iterator) })
      if (out.result !== undefined) outputFields.push({ label: 'result', value: fmtVal(out.result) })
      else if (Object.keys(out).length) Object.entries(out).forEach(([k, v]) => { outputFields.push({ label: k, value: fmtVal(v) }) })
      break
    case 'template-transform':
      Object.entries(inp).forEach(([k, v]) => { if (k !== 'template') inputFields.push({ label: k, value: fmtVal(v) }) })
      if (out.output != null) outputFields.push({ label: 'output', value: fmtVal(out.output) })
      break
    default:
      return null
  }

  if (inputFields.length === 0 && outputFields.length === 0 && (hasInputs.value || hasOutputs.value))
    return null
  return { inputFields, outputFields }
})
</script>

<style scoped>
.edp-generic-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-generic-box {
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid var(--panel-border);
  overflow: hidden;
}

.edp-pre {
  margin: 0;
  padding: 10px 12px;
  font-size: 12px;
  line-height: 1.5;
  overflow-x: auto;
  max-height: 200px;
  overflow-y: auto;
  font-family: ui-monospace, monospace;
  color: #334155;
}

.edp-generic-empty {
  color: var(--panel-muted);
  font-size: 13px;
}

.edp-structured {
  padding: 10px 12px;
}
.edp-structured-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 12px;
}
.edp-structured-row:last-child {
  margin-bottom: 0;
}
.edp-structured-label {
  font-weight: 600;
  color: var(--panel-muted);
  min-width: 80px;
}
.edp-structured-value {
  flex: 1;
  word-break: break-word;
  color: #334155;
  font-family: ui-monospace, monospace;
}

.edp-answer-box {
  border-radius: 8px;
  background: linear-gradient(135deg, #f0fdf4 0%, #ecfdf5 100%);
  border: 1px solid rgba(16, 185, 129, 0.25);
  padding: 12px 14px;
  border-left: 3px solid #10b981;
}
.edp-answer-content {
  font-size: 13px;
  line-height: 1.6;
  color: #334155;
  max-height: 280px;
  overflow-y: auto;
}
.edp-answer-content :deep(pre),
.edp-answer-content :deep(code) {
  background: #e2e8f0;
  border-radius: 4px;
  padding: 2px 6px;
}
.edp-answer-files {
  margin-top: 8px;
  font-size: 12px;
  color: var(--panel-muted);
}
</style>
