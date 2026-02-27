<template>
  <StepCardFrame
    :step="step"
    type-label="模板转换"
    :title="step.title || '模板转换'"
    card-class="edp-card--template"
  >
    <!-- 变量片段预览 -->
    <div v-if="groupedKeys.length" class="edp-tt-section">
      <span class="edp-tt-section__label">变量片段预览</span>
      <div class="edp-tt-grid">
        <div
          v-for="key in groupedKeys"
          :key="key"
          class="edp-tt-column"
        >
          <div class="edp-tt-column-title">
            {{ key }}
            <span class="edp-tt-count">共 {{ snippetGroups[key].length }} 条</span>
          </div>
          <div class="edp-tt-list">
            <div
              v-for="(item, idx) in snippetGroups[key]"
              :key="key + '-' + idx"
              class="edp-tt-item"
            >
              <div class="edp-tt-item-header">
                <span class="edp-tt-doc-name">{{ item.title || '未命名文档' }}</span>
                <span
                  v-if="item.datasetName"
                  class="edp-tt-dataset-name"
                >
                  {{ item.datasetName }}
                </span>
              </div>
              <div class="edp-tt-content">
                {{ item.content }}
              </div>
              <div class="edp-tt-meta">
                <span v-if="item.score != null">相似度 {{ item.score.toFixed(3) }}</span>
                <span v-if="item.position != null">· 片段位置 {{ item.position }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 模板输出 -->
    <div class="edp-tt-section">
      <span class="edp-tt-section__label">模板输出</span>
      <div class="edp-tt-output">
        <pre v-if="isMultiLineOutput" class="edp-tt-output-pre">{{ templateOutput }}</pre>
        <div v-else class="edp-tt-output-text">
          {{ templateOutput || '（无输出）' }}
        </div>
      </div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

type Snippet = {
  title?: string
  content: string
  datasetName?: string
  score?: number
  position?: number
}

const rawInputs = computed(() => (props.step.inputs ?? {}) as Record<string, unknown>)
const rawOutputs = computed(() => (props.step.outputs ?? {}) as Record<string, unknown>)

const snippetGroups = computed<Record<string, Snippet[]>>(() => {
  const result: Record<string, Snippet[]> = {}
  const inputs = rawInputs.value

  Object.entries(inputs).forEach(([key, value]) => {
    if (!Array.isArray(value)) return
    const arr = value as any[]
    const items: Snippet[] = []

    arr.forEach((raw) => {
      if (!raw || typeof raw !== 'object') return
      const content = (raw as any).content
      if (typeof content !== 'string') return

      const meta = (raw as any).metadata as any | undefined
      items.push({
        title: typeof (raw as any).title === 'string' ? (raw as any).title : undefined,
        content,
        datasetName: typeof meta?.dataset_name === 'string' ? meta.dataset_name : undefined,
        score: typeof meta?.score === 'number' ? meta.score : undefined,
        position: typeof meta?.segment_position === 'number' ? meta.segment_position : undefined
      })
    })

    if (items.length) {
      result[key] = items
    }
  })

  return result
})

const groupedKeys = computed(() => Object.keys(snippetGroups.value))

const templateOutput = computed(() => {
  const out = rawOutputs.value as any
  if (!out) return ''
  const direct = out.output ?? out.text
  if (typeof direct === 'string') return direct
  try {
    return JSON.stringify(out, null, 2)
  } catch {
    return String(out)
  }
})

const isMultiLineOutput = computed(() => {
  const text = templateOutput.value || ''
  return text.includes('\n') || text.length > 120
})
</script>

<style scoped>
.edp-tt-section {
  padding-bottom: 16px;
  border-bottom: 1px dashed var(--edp-border, #e2e8f0);
}

.edp-tt-section:last-child {
  border-bottom: none;
  padding-bottom: 0;
}

.edp-tt-section__label {
  display: block;
  font-size: 11px;
  font-weight: 700;
  color: var(--edp-muted, #64748b);
  text-transform: uppercase;
  letter-spacing: 0.05em;
  margin-bottom: 10px;
}

.edp-tt-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 10px;
}

.edp-tt-column {
  border-radius: 8px;
  background: #f9fafb;
  padding: 8px;
  display: flex;
  flex-direction: column;
  max-height: 260px;
}

.edp-tt-column-title {
  font-size: 12px;
  font-weight: 600;
  color: #111827;
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.edp-tt-count {
  font-size: 11px;
  color: #6b7280;
}

.edp-tt-list {
  overflow-y: auto;
  padding-right: 4px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-tt-item {
  background: #fff;
  border-radius: 6px;
  padding: 6px 8px;
  border: 1px solid #e5e7eb;
}

.edp-tt-item-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  margin-bottom: 4px;
}

.edp-tt-doc-name {
  font-size: 11px;
  font-weight: 600;
  color: #111827;
}

.edp-tt-dataset-name {
  font-size: 10px;
  color: #6b7280;
  background: #f3f4f6;
  padding: 1px 6px;
  border-radius: 999px;
}

.edp-tt-content {
  font-size: 12px;
  line-height: 1.5;
  color: #111827;
  margin: 2px 0 4px;
}

.edp-tt-meta {
  font-size: 10px;
  color: #9ca3af;
}

.edp-tt-output {
  border-radius: 8px;
  background: #f8fafc;
  border: 1px solid var(--edp-border, #e2e8f0);
  padding: 10px 12px;
  font-size: 12px;
  color: #0f172a;
}

.edp-tt-output-pre {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: ui-monospace, monospace;
  max-height: 260px;
  overflow-y: auto;
}

.edp-tt-output-text {
  white-space: pre-wrap;
  word-break: break-word;
}
</style>

