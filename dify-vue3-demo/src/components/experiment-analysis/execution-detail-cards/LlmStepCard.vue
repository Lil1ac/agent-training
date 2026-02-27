<template>
  <StepCardFrame
    :step="step"
    type-label="LLM 推理"
    :title="step.title || 'LLM'"
    card-class="edp-card--llm"
  >
      <div v-if="inputContext" class="edp-llm-section">
        <span class="edp-llm-section__label">上下文 (Context)</span>
        <div class="edp-prompt-three-colors">
          <div class="edp-prompt-block edp-prompt-context">
            <div class="edp-prompt-content" v-html="highlightPrompt(inputContext)"></div>
          </div>
        </div>
      </div>
      <!-- Prompt：本次实际发给模型的 prompt（来自 process_data.prompts） -->
      <div class="edp-llm-section">
        <span class="edp-llm-section__label">Prompt</span>
        <div class="edp-prompt-three-colors">
          <template v-if="processDataPrompts.length > 0">
            <div
              v-for="(p, i) in processDataPrompts"
              :key="i"
              class="edp-prompt-block"
              :class="promptBlockClass(p.role ?? '')"
            >
              <span class="edp-prompt-block-label">{{ promptRoleLabel(p.role ?? '') }}</span>
              <div class="edp-prompt-content" v-html="highlightPrompt(p.text ?? '')"></div>
            </div>
          </template>
          <div v-else class="edp-prompt-block">
            <div class="edp-prompt-content edp-prompt-fallback" v-html="highlightPrompt(fallbackPromptText)"></div>
          </div>
        </div>
      </div>
      <!-- 推理链 -->
      <div class="edp-llm-section">
        <span class="edp-llm-section__label">推理链 (Thought)</span>
        <div class="edp-thought-bubble markdown-body" v-html="thoughtHtml"></div>
      </div>
      <!-- 输出与计费 -->
      <div class="edp-llm-section">
        <span class="edp-llm-section__label">输出 (Output)</span>
        <div class="edp-output-content markdown-body" v-html="outputHtml"></div>
        <div class="edp-meta">
          <span v-if="step.elapsed_time != null" class="edp-meta-item">耗时 {{ formatDurationSeconds(step.elapsed_time) }}</span>
          <span v-if="meta.total_tokens != null" class="edp-meta-item">Token: {{ meta.total_tokens }}</span>
          <span v-if="meta.total_price != null" class="edp-meta-item">成本: {{ meta.total_price }}</span>
        </div>
      </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import { getOutputText, getOutputTextWithoutThink, extractThinkBlock } from '@/utils/traceOutput'
import { formatDurationSeconds } from './shared'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'
import type { ExecutionTrace } from './shared'

const props = defineProps<{
  step: ParsedStep
  trace: ExecutionTrace
}>()

const inputContext = computed(() => {
  const inp = props.step.inputs as Record<string, string> | undefined
  if (!inp) return ''
  return inp.context ?? inp.retrieval_context ?? ''
})

interface PromptItem { role: string; text: string }
const processDataPrompts = computed((): PromptItem[] => {
  const pd = props.step.process_data as Record<string, unknown> | undefined
  if (!pd) return []
  const prompts = pd.prompts
  if (!Array.isArray(prompts)) return []
  return prompts
    .filter((p): p is Record<string, unknown> => p != null && typeof p === 'object')
    .map((p) => ({
      role: typeof p.role === 'string' ? p.role : '',
      text: typeof p.text === 'string' ? p.text : String(p.text ?? '')
    }))
})

function promptRoleLabel(role: string): string {
  const r = role.toLowerCase()
  if (r === 'system') return '系统 (System)'
  if (r === 'user') return '用户 (User)'
  if (r === 'assistant') return '助手 (Assistant)'
  return role || 'Prompt'
}

function promptBlockClass(role: string): string {
  const r = role.toLowerCase()
  if (r === 'system') return 'edp-prompt-system'
  if (r === 'user') return 'edp-prompt-user'
  return 'edp-prompt-context'
}

const fallbackPromptText = computed(() => {
  const inp = props.step.inputs as Record<string, string> | undefined
  if (!inp) return '(无本次 Prompt 数据)'
  const parts: string[] = []
  const sys = inp.system_prompt ?? inp.system
  const user = inp.user_message ?? inp.query ?? inp.message
  if (sys) parts.push('[系统]\n' + sys)
  if (user) parts.push('[用户]\n' + user)
  return parts.length ? parts.join('\n\n') : '(无本次 Prompt 数据)'
})

function highlightPrompt(text: string): string {
  if (!text) return ''
  return text
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/\{\{\s*([^}]+)\s*\}\}/g, '<span class="var-placeholder">{{ $1 }}</span>')
}

const thoughtHtml = computed(() => {
  const out = props.step.outputs
  if (out && typeof (out as Record<string, unknown>).thought === 'string') {
    return renderMarkdown((out as Record<string, string>).thought)
  }
  const full = getOutputText(props.trace)
  const think = extractThinkBlock(full)
  return think ? renderMarkdown(think) : '<p class="edp-muted">(无推理链)</p>'
})

const outputHtml = computed(() => {
  const out = props.step.outputs
  if (out && typeof (out as Record<string, unknown>).text === 'string') {
    return renderMarkdown((out as Record<string, string>).text)
  }
  const text = getOutputTextWithoutThink(props.trace)
  return text ? renderMarkdown(text) : '<p class="edp-muted">(无输出)</p>'
})

const meta = computed(() => {
  const m = props.step.execution_metadata as Record<string, unknown> | undefined
  if (!m) return {}
  return {
    total_tokens: m.total_tokens,
    total_price: m.total_price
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
  background: #f8fafc;
  border-bottom: 1px solid var(--edp-border, #e2e8f0);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  padding: 2px 6px;
  background: #e2e8f0;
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

.edp-llm-section {
  padding-bottom: 16px;
  border-bottom: 1px dashed var(--edp-border, #e2e8f0);
}

.edp-llm-section:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.edp-llm-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 10px;
}

.edp-prompt-three-colors {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.edp-prompt-block {
  padding: 10px 12px;
  background: #f1f5f9;
  border-radius: 6px;
  border: 1px solid #e2e8f0;
}

.edp-prompt-system {
  background: #f5f3ff;
  border-color: #ddd6fe;
}

.edp-prompt-context {
  background: #eff6ff;
  border-color: #bfdbfe;
}

.edp-prompt-user {
  background: #f0fdf4;
  border-color: #bbf7d0;
}

.edp-prompt-block-label {
  display: block;
  font-size: 10px;
  font-weight: 600;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: 6px;
}

.edp-prompt-content {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
  line-height: 1.55;
  color: #334155;
}

.edp-prompt-content :deep(.var-placeholder) {
  background: rgba(14, 165, 233, 0.2);
  padding: 0 4px;
  border-radius: 4px;
  border: 1px solid #0ea5e9;
  font-weight: 500;
}

.edp-prompt-fallback {
  color: var(--edp-muted, #64748b);
  font-style: italic;
}

.edp-thought-bubble {
  padding: 12px 14px;
  background: #eff6ff;
  border-radius: 8px;
  border-left: 4px solid #0ea5e9;
  min-height: 48px;
  max-height: 260px;
  overflow-y: auto;
}

.edp-output-content {
  padding: 10px 12px;
  background: #f8fafc;
  border-radius: 6px;
  min-height: 60px;
  max-height: 280px;
  overflow-y: auto;
}

.edp-meta {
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
