<template>
  <StepCardFrame
    :step="step"
    type-label="Agent"
    :title="stepTitle"
    card-class="edp-card--agent"
  >
      <!-- 输入：query、instruction、model、tools -->
      <div class="edp-agent-section">
        <span class="edp-agent-section__label">输入</span>
        <div class="edp-agent-inputs">
          <div v-if="agentQuery" class="edp-agent-query">
            <span class="edp-agent-query-label">query</span>
            <div class="edp-agent-query-value">{{ agentQuery }}</div>
          </div>
          <div v-if="agentInstruction" class="edp-agent-block">
            <span class="edp-agent-block-label">instruction</span>
            <div class="edp-agent-block-value">{{ agentInstruction }}</div>
          </div>
          <div v-if="agentModel" class="edp-agent-meta-line">模型: {{ agentModel }}</div>
          <div v-if="agentTools.length" class="edp-agent-tools">
            <span class="edp-agent-tools-label">工具</span>
            <div class="edp-agent-tools-list">
              <el-tag v-for="(t, i) in agentTools" :key="i" size="small" class="edp-agent-tool-tag">{{ t }}</el-tag>
            </div>
          </div>
        </div>
      </div>
      <!-- 执行轮次：按轮分组，每轮下展示 思考 / 工具调用 -->
      <div v-if="roundsWithEntries.length" class="edp-agent-section">
        <span class="edp-agent-section__label">执行轮次</span>
        <div class="edp-agent-rounds">
          <div
            v-for="(group, gi) in roundsWithEntries"
            :key="gi"
            class="edp-agent-round-group"
          >
            <div class="edp-agent-round-group-title">{{ group.roundLabel }}</div>
            <div class="edp-agent-round-group-body">
              <template v-for="(entry, ei) in group.entries" :key="gi + '-' + ei">
                <div
                  v-if="entryHasVisibleContent(entry)"
                  class="edp-agent-round-item"
                  :class="entryLabelClass(entry.label)"
                >
                  <div class="edp-agent-round-head">
                    <span class="edp-agent-round-label">{{ entryDisplayLabel(entry) }}</span>
                    <el-tag v-if="entry.status" :type="entry.status === 'success' ? 'success' : 'info'" size="small">{{ entry.status }}</el-tag>
                  </div>
                  <div v-if="entryContent(entry)" class="edp-agent-round-content markdown-body" v-html="entryContentHtml(entry)"></div>
                </div>
              </template>
            </div>
          </div>
        </div>
      </div>
      <!-- 最终输出 -->
      <div class="edp-agent-section">
        <span class="edp-agent-section__label">最终输出</span>
        <div class="edp-agent-output markdown-body" v-html="finalOutputHtml"></div>
        <div class="edp-agent-meta">
          <span v-if="stepElapsedTime != null" class="edp-meta-item">耗时 {{ formatDurationSeconds(stepElapsedTime) }}</span>
          <span v-if="usage.total_tokens != null" class="edp-meta-item">Token: {{ usage.total_tokens }}</span>
          <span v-if="usage.total_price != null" class="edp-meta-item">成本: {{ usage.total_price }}</span>
        </div>
      </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { extractThinkBlock } from '@/utils/traceOutput'
import { getToolCardConfig, getWorkflowToolsList, getToolDisplayLabel } from '@/components/workflow/tools'
import { formatDurationSeconds } from './shared'
import type { ParsedStep } from './shared'
import StepCardFrame from './StepCardFrame.vue'

const props = defineProps<{
  step: ParsedStep
}>()

/** 兼容 step 为 { data: { inputs, outputs, ... } } 的格式 */
const stepData = computed(() => (props.step as Record<string, unknown>).data as Record<string, unknown> | undefined)
const stepInputs = computed(() => (props.step.inputs ?? stepData.value?.inputs) as Record<string, unknown> | undefined)
const stepOutputs = computed(() => (props.step.outputs ?? stepData.value?.outputs) as Record<string, unknown> | undefined)
const stepMeta = computed(() => (props.step.execution_metadata ?? stepData.value?.execution_metadata) as Record<string, unknown> | undefined)
const stepTitle = computed(() => (props.step.title ?? stepData.value?.title) as string || 'Agent')
const stepElapsedTime = computed(() => {
  const v = props.step.elapsed_time ?? stepData.value?.elapsed_time
  return typeof v === 'number' ? v : undefined
})

const agentQuery = computed(() => {
  const inp = stepInputs.value
  if (!inp) return ''
  const q = inp.query ?? inp.query_text
  return typeof q === 'string' ? q : ''
})

const agentInstruction = computed(() => {
  const inp = stepInputs.value
  if (!inp) return ''
  const i = inp.instruction
  return typeof i === 'string' ? i : ''
})

const agentModel = computed(() => {
  const inp = stepInputs.value
  if (!inp) return ''
  const m = inp.model as Record<string, unknown> | undefined
  return (m?.model ?? m?.model_name) as string || ''
})

const agentTools = computed(() => {
  const inp = stepInputs.value
  const tools = inp?.tools as Array<{ tool_name?: string; tool_label?: string; provider_name?: string }> | undefined
  if (!Array.isArray(tools)) return []
  return tools
    .map((t) => t.tool_label ?? getToolDisplayLabel(t.provider_name ?? '', t.tool_name ?? '') ?? t.tool_name ?? '')
    .filter(Boolean)
})

/** 从 outputs.json 或 execution_metadata.agent_log 取轮次列表 */
const agentLogEntries = computed(() => {
  const out = stepOutputs.value
  const json = out?.json as Array<Record<string, unknown>> | undefined
  if (Array.isArray(json) && json.length) return json
  const meta = stepMeta.value
  const log = meta?.agent_log as Array<Record<string, unknown>> | undefined
  return Array.isArray(log) ? log : []
})

/** 按 ROUND 分组：每遇到 ROUND 开始新组，该 ROUND 后的 Thought/CALL 归入该组（不含 ROUND 条本身，仅作分组标题） */
const roundsWithEntries = computed(() => {
  const list = agentLogEntries.value
  const groups: { roundLabel: string; entries: Record<string, unknown>[] }[] = []
  let current: { roundLabel: string; entries: Record<string, unknown>[] } | null = null
  for (const entry of list) {
    const label = String(entry?.label ?? '').toLowerCase()
    if (label.startsWith('round')) {
      const num = label.replace(/\D/g, '') || '1'
      current = { roundLabel: `第 ${num} 轮`, entries: [] }
      groups.push(current)
    } else if (current) {
      current.entries.push(entry)
    }
  }
  if (groups.length === 0 && list.length > 0) {
    groups.push({ roundLabel: '执行过程', entries: list })
  }
  return groups
})

function entryLabelClass(label: unknown): string {
  const l = String(label || '').toLowerCase()
  if (l.startsWith('round')) return 'edp-agent-round--round'
  if (l.includes('thought')) return 'edp-agent-round--thought'
  if (l.startsWith('call')) return 'edp-agent-round--call'
  return ''
}

/** 是否展示该条目：思考类仅在有 <think> 内容时展示，其余有标题或内容即展示 */
function entryHasVisibleContent(entry: Record<string, unknown>): boolean {
  const label = String(entry?.label ?? '').toLowerCase()
  const content = entryContent(entry)
  if (label.includes('thought')) return !!content
  return !!(entryDisplayLabel(entry) || content)
}

/** 条目标题：ROUND → 第 N 轮，Thought → 思考，CALL → 调用 · 工具名 */
function entryDisplayLabel(entry: Record<string, unknown>): string {
  const label = String(entry?.label ?? '')
  const lower = label.toLowerCase()
  if (lower.startsWith('round')) {
    const num = label.replace(/\D/g, '') || '1'
    return `第 ${num} 轮`
  }
  if (lower.includes('thought')) return '思考'
  if (lower.startsWith('call ')) {
    const toolName = label.slice(5).trim()
    const list = getWorkflowToolsList()
    const def = list.find((t) => t.tool_name === toolName)
    return def ? `调用 · ${def.label}` : `调用 · ${toolName}`
  }
  return label
}

function entryContent(entry: Record<string, unknown>): string {
  const data = entry.data as Record<string, unknown> | undefined
  const label = String(entry?.label ?? '').toLowerCase()
  const isThought = label.includes('thought')
  const isCall = label.startsWith('call ')

  if (isThought) {
    let raw = ''
    const out = data?.output
    if (typeof out === 'string' && out.trim()) raw = out
    else if (out && typeof out === 'object' && !Array.isArray(out)) {
      const llm = (out as Record<string, unknown>).llm_response
      if (typeof llm === 'string' && llm.trim()) raw = llm
    }
    if (!raw) return ''
    // 思考框只展示 <think>...</think> 内的内容，非思考模型无 think 标签则显示空
    const thinkOnly = extractThinkBlock(raw)
    return thinkOnly
  }

  const output = (data?.output ?? entry.output) as Record<string, unknown> | undefined
  if (!output || typeof output !== 'object') return ''

  if (isCall) {
    const tr = output.tool_response
    if (typeof tr === 'string' && tr.trim()) return tr
    const toolName = (output.tool_call_name ?? output.tool_name ?? label.slice(5).trim()) as string
    const parsedToolName = typeof toolName === 'string' && toolName.toUpperCase().startsWith('CALL ')
      ? toolName.slice(5).trim()
      : String(toolName ?? '')
    const cardConfig = parsedToolName ? getToolCardConfig('', parsedToolName) : undefined
    if (cardConfig?.outputFields?.length) {
      const lines = cardConfig.outputFields
        .filter((f) => output[f.key] != null && output[f.key] !== '')
        .map((f) => `${f.label}：${formatToolOutputValue(output[f.key])}`)
      if (lines.length) return lines.join('\n')
    }
    return ''
  }

  const llm = output.llm_response
  return typeof llm === 'string' && llm.trim() ? llm : ''
}

function formatToolOutputValue(v: unknown): string {
  if (v == null) return '—'
  if (typeof v === 'string') return v
  if (typeof v === 'number' || typeof v === 'boolean') return String(v)
  try {
    const s = JSON.stringify(v)
    return s.length > 120 ? s.slice(0, 120) + '…' : s
  } catch {
    return String(v)
  }
}

function entryContentHtml(entry: Record<string, unknown>): string {
  const text = entryContent(entry)
  return text ? renderMarkdown(text) : ''
}

const finalOutputHtml = computed(() => {
  const out = stepOutputs.value
  const text = typeof out?.text === 'string' ? out.text : ''
  const withoutThink = text.replace(/<think>[\s\S]*?<\/think>/gi, '').trim()
  return withoutThink ? renderMarkdown(withoutThink) : '<p class="edp-muted">(无输出)</p>'
})

const usage = computed(() => {
  const out = stepOutputs.value
  const u = out?.usage as Record<string, unknown> | undefined
  if (u) return { total_tokens: u.total_tokens, total_price: u.total_price }
  const meta = stepMeta.value
  return {
    total_tokens: meta?.total_tokens,
    total_price: meta?.total_price
  }
})
</script>

<style scoped>
.edp-card {
  border: 1px solid var(--panel-border);
  border-radius: 8px;
  overflow: hidden;
  background: var(--panel-surface);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: linear-gradient(135deg, #f5f3ff 0%, #ede9fe 100%);
  border-bottom: 1px solid var(--panel-border);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: #5b21b6;
  text-transform: uppercase;
  padding: 2px 6px;
  background: #ddd6fe;
  border-radius: 4px;
}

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
  gap: 20px;
}

.edp-agent-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 8px;
}

.edp-agent-query {
  padding: 10px 12px;
  background: #eff6ff;
  border-radius: 8px;
  border-left: 4px solid #0ea5e9;
  margin-bottom: 10px;
}

.edp-agent-query-label,
.edp-agent-block-label,
.edp-agent-tools-label {
  display: block;
  font-size: 10px;
  font-weight: 600;
  color: var(--panel-muted);
  margin-bottom: 4px;
}

.edp-agent-query-value,
.edp-agent-block-value {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 13px;
  color: #0f172a;
}

.edp-agent-block {
  margin-bottom: 10px;
  padding: 8px 10px;
  background: var(--panel-bg);
  border-radius: 6px;
}

.edp-agent-meta-line {
  font-size: 12px;
  color: var(--panel-muted);
  margin-bottom: 8px;
}

.edp-agent-tools-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.edp-agent-tool-tag {
  font-size: 11px;
}

.edp-agent-rounds {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.edp-agent-round-group {
  border: 1px solid var(--card-border);
  border-radius: 10px;
  overflow: hidden;
  background: #fafafa;
}

.edp-agent-round-group-title {
  padding: 8px 14px;
  font-size: 12px;
  font-weight: 700;
  color: #5b21b6;
  background: linear-gradient(135deg, #f5f3ff 0%, #ede9fe 100%);
  border-bottom: 1px solid var(--el-fill-color-light);
}

.edp-agent-round-group-body {
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.edp-agent-round-item {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--card-border);
  background: #fff;
}

.edp-agent-round-item.edp-agent-round--round {
  background: #f5f3ff;
  border-color: #ddd6fe;
}

.edp-agent-round-item.edp-agent-round--thought {
  background: var(--think-bg);
  border-color: var(--think-border);
}

.edp-agent-round-item.edp-agent-round--call {
  background: #f0fdf4;
  border-color: #bbf7d0;
}

.edp-agent-round-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.edp-agent-round-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color);
}

.edp-agent-round-content {
  font-size: 12px;
  line-height: 1.5;
  max-height: 200px;
  overflow-y: auto;
}

.edp-agent-output {
  padding: 12px 14px;
  background: var(--panel-bg);
  border-radius: 8px;
  min-height: 48px;
  max-height: 280px;
  overflow-y: auto;
}

.edp-agent-meta {
  margin-top: 10px;
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  font-size: 12px;
  color: var(--panel-muted);
}

.edp-meta-item {
  font-variant-numeric: tabular-nums;
}

.edp-muted {
  color: var(--panel-muted);
  font-size: 13px;
}

.markdown-body :deep(pre),
.markdown-body :deep(code) {
  background: var(--markdown-code-bg);
  border-radius: var(--markdown-code-radius);
}
</style>
