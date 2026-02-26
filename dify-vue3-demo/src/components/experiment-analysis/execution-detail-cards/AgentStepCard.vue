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
      <!-- 执行轮次：ROUND / Thought / CALL -->
      <div v-if="agentLogEntries.length" class="edp-agent-section">
        <span class="edp-agent-section__label">执行轮次</span>
        <div class="edp-agent-rounds">
          <div
            v-for="(entry, i) in agentLogEntries"
            :key="i"
            class="edp-agent-round-item"
            :class="entryLabelClass(entry.label)"
          >
            <div class="edp-agent-round-head">
              <span class="edp-agent-round-label">{{ entry.label }}</span>
              <el-tag v-if="entry.status" :type="entry.status === 'success' ? 'success' : 'info'" size="small">{{ entry.status }}</el-tag>
            </div>
            <div v-if="entryContent(entry)" class="edp-agent-round-content markdown-body" v-html="entryContentHtml(entry)"></div>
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
  const tools = inp?.tools as Array<{ tool_name?: string; tool_label?: string }> | undefined
  if (!Array.isArray(tools)) return []
  return tools.map((t) => (t.tool_label ?? t.tool_name ?? '')).filter(Boolean)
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

function entryLabelClass(label: unknown): string {
  const l = String(label || '').toLowerCase()
  if (l.startsWith('round')) return 'edp-agent-round--round'
  if (l.includes('thought')) return 'edp-agent-round--thought'
  if (l.startsWith('call')) return 'edp-agent-round--call'
  return ''
}

function entryContent(entry: Record<string, unknown>): string {
  const data = entry.data as Record<string, unknown> | undefined
  const output = (data?.output ?? entry.output) as Record<string, unknown> | undefined
  if (!output) return ''
  const llm = output.llm_response
  if (typeof llm === 'string') return llm
  const tr = output.tool_response
  if (typeof tr === 'string') return tr
  const toolName = output.tool_call_name ?? output.tool_name
  const toolInput = output.tool_call_input
  if (toolName || toolInput) {
    const parts: string[] = []
    if (toolName) parts.push(`工具: ${toolName}`)
    if (toolInput && typeof toolInput === 'object') parts.push(`输入: ${JSON.stringify(toolInput)}`)
    if (typeof tr === 'string') parts.push(`结果: ${tr}`)
    return parts.join('\n')
  }
  return ''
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
  background: linear-gradient(135deg, #f5f3ff 0%, #ede9fe 100%);
  border-bottom: 1px solid var(--edp-border, #e2e8f0);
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
  gap: 20px;
}

.edp-agent-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--edp-muted, #64748b);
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
  color: var(--edp-muted, #64748b);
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
  background: #f8fafc;
  border-radius: 6px;
}

.edp-agent-meta-line {
  font-size: 12px;
  color: var(--edp-muted, #64748b);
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
  gap: 12px;
}

.edp-agent-round-item {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid #e2e8f0;
  background: #fafafa;
}

.edp-agent-round-item.edp-agent-round--round {
  background: #f5f3ff;
  border-color: #ddd6fe;
}

.edp-agent-round-item.edp-agent-round--thought {
  background: #eff6ff;
  border-color: #bfdbfe;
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
  color: #334155;
}

.edp-agent-round-content {
  font-size: 12px;
  line-height: 1.5;
  max-height: 200px;
  overflow-y: auto;
}

.edp-agent-output {
  padding: 12px 14px;
  background: #f8fafc;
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
  color: var(--edp-muted, #64748b);
}

.edp-meta-item {
  font-variant-numeric: tabular-nums;
}

.edp-muted {
  color: var(--edp-muted, #64748b);
  font-size: 13px;
}

.markdown-body :deep(pre),
.markdown-body :deep(code) {
  background: #f1f5f9;
  border-radius: 4px;
}
</style>
