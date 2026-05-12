<template>
  <StepCardFrame
    :step="step"
    :type-label="llmTypeLabel"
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
      <!-- Prompt：聊天工作流区分 系统 / 历史记录 / 当前输入；普通工作流保持原有平铺 -->
      <div class="edp-llm-section">
        <span class="edp-llm-section__label">Prompt</span>
        <template v-if="processDataPrompts.length > 0">
          <!-- 聊天工作流或推断有多轮时：系统 → 历史记录（若有）→ 当前输入 -->
          <template v-if="usePartitionView">
            <div class="edp-prompt-three-colors">
              <div
                v-for="(p, i) in systemBlocks"
                :key="'sys-' + i"
                class="edp-prompt-block edp-prompt-system"
              >
                <span class="edp-prompt-block-label">系统 (System)</span>
                <div class="edp-prompt-content" v-html="highlightPrompt(p.text ?? '')"></div>
              </div>
            </div>
            <div v-if="historyBlocks.length > 0" class="edp-history-wrap">
              <span class="edp-llm-section__label edp-history-label">历史记录 (Conversation History)</span>
              <div class="edp-prompt-three-colors edp-history-blocks">
                <div
                  v-for="(p, i) in historyBlocks"
                  :key="'hist-' + i"
                  class="edp-prompt-block edp-prompt-history"
                  :class="promptBlockClass(p.role ?? '')"
                >
                  <span class="edp-prompt-block-label">{{ promptRoleLabel(p.role ?? '') }}</span>
                  <div class="edp-prompt-content" v-html="highlightPrompt(p.text ?? '')"></div>
                </div>
              </div>
            </div>
            <div v-if="currentBlock" class="edp-current-wrap">
              <span class="edp-llm-section__label edp-current-label">当前输入 (Current Input)</span>
              <div class="edp-prompt-three-colors">
                <div
                  class="edp-prompt-block edp-prompt-current"
                  :class="promptBlockClass(currentBlock.role ?? '')"
                >
                  <span class="edp-prompt-block-label">{{ promptRoleLabel(currentBlock.role ?? '') }}</span>
                  <div class="edp-prompt-content" v-html="highlightPrompt(currentBlock.text ?? '')"></div>
                </div>
              </div>
            </div>
          </template>
          <!-- 无历史时（普通工作流）：按原样平铺 系统 / 用户 -->
          <div v-else class="edp-prompt-three-colors">
            <div
              v-for="(p, i) in processDataPrompts"
              :key="i"
              class="edp-prompt-block"
              :class="promptBlockClass(p.role ?? '')"
            >
              <span class="edp-prompt-block-label">{{ promptRoleLabel(p.role ?? '') }}</span>
              <div class="edp-prompt-content" v-html="highlightPrompt(p.text ?? '')"></div>
            </div>
          </div>
        </template>
        <div v-else class="edp-prompt-three-colors">
          <div class="edp-prompt-block">
            <div class="edp-prompt-content edp-prompt-fallback" v-html="highlightPrompt(fallbackPromptText)"></div>
          </div>
        </div>
      </div>
      <!-- 推理链 -->
      <div class="edp-llm-section">
        <span class="edp-llm-section__label">思考链</span>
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
import { getOutputText, getOutputTextWithoutThink, extractThinkBlock, stripThinkFromText, splitReasoningAndStructuredOutput } from '@/utils/traceOutput'
import { formatDurationSeconds } from './shared'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'
import type { ExecutionTrace } from './shared'

const props = withDefaults(
  defineProps<{
    step: ParsedStep
    trace: ExecutionTrace
    /** Dify 应用模式（如 advanced-chat），据此判断是否为聊天工作流，决定分区展示与「LLM 推理 (对话)」 */
    difyAppMode?: string
  }>(),
  { difyAppMode: undefined }
)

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

/** 是否有多轮历史（根据 prompt 数据推断，仅在未传 isChatWorkflow 时使用） */
const inferredHasHistory = computed(() => {
  const list = processDataPrompts.value
  if (list.length <= 1) return false
  const nonSystemBeforeLast = list.slice(0, -1).filter((p) => (p.role || '').toLowerCase() !== 'system')
  return nonSystemBeforeLast.length >= 1
})

/** 是否使用分区展示（系统/历史记录/当前输入）：仅用 difyAppMode 判定聊天工作流时用分区，否则按数据推断 */
const usePartitionView = computed(() => {
  if ((props.difyAppMode ?? '').toString().toLowerCase() === 'advanced-chat') return true
  return inferredHasHistory.value
})

const systemBlocks = computed((): PromptItem[] => {
  return processDataPrompts.value.filter((p) => (p.role || '').toLowerCase() === 'system')
})

const currentBlock = computed((): PromptItem | null => {
  const list = processDataPrompts.value
  return list.length > 0 ? list[list.length - 1]! : null
})

/** 历史记录：除系统消息外、且不是最后一条的所有消息 */
const historyBlocks = computed((): PromptItem[] => {
  const list = processDataPrompts.value
  if (list.length <= 1) return []
  return list.slice(0, -1).filter((p) => (p.role || '').toLowerCase() !== 'system')
})

/** 聊天工作流时展示「LLM 推理 (对话)」，普通工作流「LLM 推理」 */
const llmTypeLabel = computed(() => (usePartitionView.value ? 'LLM 推理 (对话)' : 'LLM 推理'))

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
  if (think) return renderMarkdown(think)
  const stripped = stripThinkFromText(full).trim()
  const { reasoning } = splitReasoningAndStructuredOutput(stripped)
  return reasoning ? renderMarkdown(reasoning) : '<p class="edp-muted">(无推理链)</p>'
})

const outputHtml = computed(() => {
  const out = props.step.outputs
  if (out && typeof (out as Record<string, unknown>).text === 'string') {
    const raw = (out as Record<string, string>).text
    const withoutThink = stripThinkFromText(raw).trim()
    const { structuredOutput } = splitReasoningAndStructuredOutput(withoutThink)
    const toShow = structuredOutput || withoutThink
    return toShow ? renderMarkdown(toShow) : '<p class="edp-muted">(无输出)</p>'
  }
  const text = getOutputTextWithoutThink(props.trace).trim()
  const { structuredOutput } = splitReasoningAndStructuredOutput(text)
  const toShow = structuredOutput || text
  return toShow ? renderMarkdown(toShow) : '<p class="edp-muted">(无输出)</p>'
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
  border: 1px solid var(--panel-border);
  border-radius: var(--panel-radius-sm);
  overflow: hidden;
  background: var(--panel-surface);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: var(--panel-bg);
  border-bottom: 1px solid var(--panel-border);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: var(--panel-muted);
  text-transform: uppercase;
  padding: 2px 6px;
  background: var(--el-fill-color-light);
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

.edp-llm-section {
  padding-bottom: 16px;
  border-bottom: 1px dashed var(--panel-border);
}

.edp-llm-section:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.edp-llm-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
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
  background: var(--panel-hover);
  border-radius: 6px;
  border: 1px solid var(--panel-border);
}

.edp-prompt-system {
  background: var(--context-system-bg);
  border-color: var(--context-system-border);
}

.edp-prompt-context {
  background: var(--context-knowledge-bg);
  border-color: var(--context-knowledge-border);
}

.edp-prompt-user {
  background: var(--context-user-bg);
  border-color: var(--context-user-border);
}

.edp-history-wrap {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--panel-border);
}

.edp-history-label {
  color: var(--panel-muted);
  font-size: 11px;
}

.edp-history-blocks {
  margin-top: 8px;
}

.edp-prompt-history .edp-prompt-content {
  color: var(--text-color-secondary);
  font-size: 12px;
}

.edp-current-wrap {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--panel-border);
}

.edp-current-label {
  color: var(--panel-text);
  font-weight: 700;
}

.edp-prompt-current {
  border-left: 3px solid #0ea5e9;
}

.edp-prompt-block-label {
  display: block;
  font-size: 10px;
  font-weight: 600;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: 6px;
}

.edp-prompt-content {
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
  line-height: 1.55;
  color: var(--text-color);
}

.edp-prompt-content :deep(.var-placeholder) {
  background: rgba(14, 165, 233, 0.2);
  padding: 0 4px;
  border-radius: 4px;
  border: 1px solid #0ea5e9;
  font-weight: 500;
}

.edp-prompt-fallback {
  color: var(--panel-muted);
  font-style: italic;
}

.edp-thought-bubble {
  padding: 12px 14px;
  background: var(--think-bg);
  border-radius: var(--node-card-radius);
  border-left: 4px solid var(--think-border);
  min-height: 48px;
  max-height: 260px;
  overflow-y: auto;
}

.edp-output-content {
  padding: 8px 10px;
  background: var(--panel-bg);
  border-radius: 6px;
  max-height: 280px;
  overflow-y: auto;
}

.edp-meta {
  margin-top: 6px;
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
