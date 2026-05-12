<template>
  <StepCardFrame
    :step="step"
    type-label="问题分类"
    :title="step.title || '问题分类'"
    card-class="edp-card--question-classifier"
  >
    <div class="edp-qc-section">
      <!-- 推理过程：步骤化展示，便于实训理解 -->
      <div v-if="hasReasoningSteps" class="edp-qc-block edp-qc-reasoning">
        <span class="edp-qc-label">推理过程</span>
        <ol class="edp-qc-steps">
          <li>
            <span class="edp-qc-step-num">1</span>
            <span class="edp-qc-step-title">输入文本</span>
            <span class="edp-qc-step-value">{{ reasoningInputText }}</span>
          </li>
          <li>
            <span class="edp-qc-step-num">2</span>
            <span class="edp-qc-step-title">候选分类</span>
            <div class="edp-qc-options">
              <span
                v-for="opt in categoriesFromPrompt"
                :key="String(opt.category_id)"
                class="edp-qc-option"
                :class="{ 'edp-qc-option--selected': isOptionSelected(opt) }"
              >
                {{ opt.category_name }}
                <template v-if="isOptionSelected(opt)">
                  <em class="edp-qc-option-tag">已选中</em>
                </template>
              </span>
            </div>
          </li>
          <li v-if="classificationInstructionsText">
            <span class="edp-qc-step-num">3</span>
            <span class="edp-qc-step-title">分类说明</span>
            <span class="edp-qc-step-value">{{ classificationInstructionsText }}</span>
          </li>
        </ol>
      </div>

      <!-- 无 process_data 时的简版：仅 query + 结果 -->
      <template v-else>
        <div v-if="queryValue" class="edp-qc-block">
          <span class="edp-qc-label">query</span>
          <pre class="edp-qc-value">{{ queryValue }}</pre>
        </div>
        <div v-if="categoriesFromPrompt.length" class="edp-qc-block">
          <span class="edp-qc-label">所有选项</span>
          <div class="edp-qc-options">
            <span
              v-for="opt in categoriesFromPrompt"
              :key="String(opt.category_id)"
              class="edp-qc-option"
              :class="{ 'edp-qc-option--selected': isOptionSelected(opt) }"
            >
              {{ opt.category_name }}
              <template v-if="isOptionSelected(opt)">
                <em class="edp-qc-option-tag">已选中</em>
              </template>
            </span>
          </div>
        </div>
        <div v-else-if="hasClassification" class="edp-qc-block">
          <span class="edp-qc-label">分类结果</span>
          <div class="edp-qc-result">
            <span class="edp-qc-class-name">{{ classDisplayName }}</span>
          </div>
        </div>
        <div v-else-if="classValueLegacy" class="edp-qc-block">
          <span class="edp-qc-label">分类</span>
          <pre class="edp-qc-value">{{ classValueLegacy }}</pre>
        </div>
      </template>

      <div v-if="usageSummary" class="edp-qc-usage">{{ usageSummary }}</div>
      <div v-if="!queryValue && !hasClassification && !classValueLegacy && !categoriesFromPrompt.length" class="edp-qc-empty">(无输入输出)</div>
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
const processData = computed(() => (props.step.process_data || {}) as Record<string, unknown>)

const queryValue = computed(() =>
  inp.value.query !== undefined ? formatValueFull(inp.value.query) : ''
)

/** Dify 问题分类器 outputs：class_name、class_id */
const classDisplayName = computed(() => {
  const v = out.value.class_name
  if (v != null && String(v).trim() !== '') return String(v)
  return ''
})

const classId = computed(() => {
  const v = out.value.class_id
  return v != null ? String(v) : ''
})

const hasClassification = computed(() => classDisplayName.value !== '')

/** 兼容旧格式：result / class 字段 */
const classValueLegacy = computed(() => {
  if (hasClassification.value) return ''
  if (out.value.result !== undefined) return formatValueFull(out.value.result)
  if (out.value.class !== undefined) return formatValueFull(out.value.class)
  return ''
})

/** 从 process_data.prompts 最后一条 user 消息中解析出的 payload（Dify 问题分类器传入模型的 JSON） */
interface PromptPayload {
  input_text?: string[]
  categories?: { category_id: string; category_name: string }[]
  classification_instructions?: string[]
}
const promptPayload = computed((): PromptPayload | null => {
  const prompts = processData.value.prompts as { role?: string; text?: string }[] | undefined
  if (!Array.isArray(prompts)) return null
  const userMessages = prompts.filter((p) => p?.role === 'user')
  const lastUser = userMessages[userMessages.length - 1]
  if (!lastUser?.text) return null
  let raw = String(lastUser.text).trim()
  raw = raw.replace(/^```(?:json)?\s*/i, '').replace(/\s*```$/i, '').trim()
  try {
    const parsed = JSON.parse(raw) as PromptPayload
    return parsed && typeof parsed === 'object' ? parsed : null
  } catch {
    const match = raw.match(/\{[\s\S]*\}/)
    if (match) {
      try {
        return JSON.parse(match[0]) as PromptPayload
      } catch {
        return null
      }
    }
    return null
  }
})

/** 候选分类列表（所有选项），供实训展示 */
const categoriesFromPrompt = computed(() => {
  const payload = promptPayload.value
  if (!payload?.categories || !Array.isArray(payload.categories)) return []
  return payload.categories.map((c) => ({
    category_id: String(c.category_id ?? ''),
    category_name: String(c.category_name ?? ''),
  }))
})

/** 分类说明文案（来自 classification_instructions） */
const classificationInstructionsText = computed(() => {
  const payload = promptPayload.value
  const arr = payload?.classification_instructions
  if (!Array.isArray(arr)) return ''
  const parts = arr.map((s) => String(s).trim()).filter(Boolean)
  return parts.length ? parts.join('；') : ''
})

/** 推理过程步骤 1 的输入文本（与传给模型的 input_text 一致） */
const reasoningInputText = computed(() => {
  const payload = promptPayload.value
  if (payload?.input_text && Array.isArray(payload.input_text) && payload.input_text.length > 0) {
    return String(payload.input_text[0])
  }
  return queryValue.value || '—'
})

/** 是否有完整推理过程可展示（有候选分类或输入文本 + 有输出） */
const hasReasoningSteps = computed(() => {
  const hasInput = !!reasoningInputText.value && reasoningInputText.value !== '—'
  const hasOptions = categoriesFromPrompt.value.length > 0
  const hasOutput = hasClassification.value || !!classValueLegacy.value
  return (hasInput || hasOptions) && hasOutput
})

/** 当前选项是否为模型选中的结果 */
function isOptionSelected(opt: { category_id: string; category_name: string }): boolean {
  if (classId.value && String(opt.category_id) === String(classId.value)) return true
  if (classDisplayName.value && String(opt.category_name).trim() === String(classDisplayName.value).trim()) return true
  return false
}

/** 展示 token/费用摘要（与 Dify outputs.usage 一致） */
const usageSummary = computed(() => {
  const usage = out.value.usage as Record<string, unknown> | undefined
  if (!usage || typeof usage !== 'object') return ''
  const tokens = usage.total_tokens ?? usage.completion_tokens
  const price = usage.total_price
  const parts: string[] = []
  if (tokens != null) parts.push(`Token: ${tokens}`)
  if (price != null) parts.push(`费用: ${price}`)
  return parts.length ? parts.join(' · ') : ''
})
</script>

<style scoped>
.edp-qc-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-qc-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-qc-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-qc-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 400px;
  overflow-y: auto;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-qc-result {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f5f3ff;
  border: 1px solid var(--card-border);
}

.edp-qc-class-name {
  font-size: 13px;
  font-weight: 600;
  color: #6d28d9;
}

.edp-qc-usage {
  font-size: 11px;
  color: var(--panel-muted);
}

.edp-qc-empty {
  color: var(--panel-muted);
  font-size: 13px;
}

/* 推理过程（实训用） */
.edp-qc-reasoning {
  background: linear-gradient(180deg, #faf9fc 0%, #f5f3ff 100%);
  border: 1px solid var(--card-border);
  border-radius: 12px;
  padding: 16px 18px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.04);
}

.edp-qc-steps {
  margin: 0;
  padding-left: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-qc-steps > li {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 8px 12px;
}

.edp-qc-step-num {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #6d28d9;
  background: #ede9fe;
  border-radius: 50%;
}

.edp-qc-step-title {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color-secondary);
}

.edp-qc-step-value {
  font-size: 13px;
  color: var(--text-color);
  line-height: 1.5;
  word-break: break-word;
}

.edp-qc-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.edp-qc-option {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 10px;
  font-size: 12px;
  color: var(--text-color-secondary);
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-fill-color);
  border-radius: 6px;
}

.edp-qc-option--selected {
  color: #5b21b6;
  background: linear-gradient(135deg, #ede9fe 0%, #e9d5ff 100%);
  border-color: #8b5cf6;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(139, 92, 246, 0.15);
}

.edp-qc-option-tag {
  font-size: 10px;
  font-style: normal;
  color: #6d28d9;
  margin-left: 4px;
  opacity: 0.95;
}
</style>
