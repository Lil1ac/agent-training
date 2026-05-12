<template>
  <section class="edp-card" :class="cardClass">
    <div class="edp-card-head">
      <span class="edp-card-type">{{ typeLabel }}</span>
      <span class="edp-card-title">{{ title }}</span>
      <span v-if="elapsedTime != null" class="edp-card-duration">{{ formatDurationSeconds(elapsedTime) }}</span>
    </div>
    <div class="edp-card-body">
      <div v-if="stepError" class="edp-card-error">{{ stepError }}</div>
      <slot />
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { formatDurationSeconds } from './shared'
import { workflowErrorToChinese } from '@/utils/workflowErrorI18n'

const props = defineProps<{
  step: { elapsed_time?: number | null; error?: string | null }
  typeLabel: string
  title: string
  /** 可选：卡片修饰类，如 edp-card--generic、edp-card--start */
  cardClass?: string
}>()

const elapsedTime = computed(() => props.step?.elapsed_time ?? null)
const stepError = computed(() => {
  const err = props.step && 'error' in props.step ? props.step.error : null
  if (err == null || String(err).trim() === '') return null
  return workflowErrorToChinese(err)
})
</script>

<style scoped>
.edp-card {
  border: 1px solid var(--node-card-border);
  border-radius: var(--node-card-radius);
  overflow: hidden;
  background: var(--node-card-bg);
}

.edp-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 10px 14px;
  background: var(--node-card-head-bg);
  border-bottom: 1px solid var(--node-card-border);
  border-left: 3px solid var(--node-type-generic);
  font-size: 13px;
}

.edp-card-type {
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  text-transform: uppercase;
  padding: 2px 6px;
  background: var(--node-type-generic);
  border-radius: 4px;
}

/* 按节点类型区分卡片头部颜色（与画布、执行流主题色统一） */
.edp-card.edp-card--start .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-start) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-start) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-start); }
.edp-card.edp-card--start .edp-card-type { background: var(--node-type-start); }

.edp-card.edp-card--end .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-end) 12%, var(--card-bg)), color-mix(in srgb, var(--node-type-end) 6%, var(--card-bg))); border-left: 3px solid var(--node-type-end); }
.edp-card.edp-card--end .edp-card-type { background: var(--node-type-end); }

.edp-card.edp-card--llm .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-llm) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-llm) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-llm); }
.edp-card.edp-card--llm .edp-card-type { background: var(--node-type-llm); }

.edp-card.edp-card--agent .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-agent) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-agent) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-agent); }
.edp-card.edp-card--agent .edp-card-type { background: var(--node-type-agent); }

.edp-card.edp-card--rag .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-rag) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-rag) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-rag); }
.edp-card.edp-card--rag .edp-card-type { background: var(--node-type-rag); }

.edp-card.edp-card--generic .edp-card-head { background: var(--node-card-head-bg); border-left: 3px solid var(--node-type-generic); }
.edp-card.edp-card--generic .edp-card-type { background: var(--node-type-generic); }

.edp-card.edp-card--code .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-code) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-code) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-code); }
.edp-card.edp-card--code .edp-card-type { background: var(--node-type-code); }
.edp-card.edp-card--http .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-http-request) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-http-request) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-http-request); }
.edp-card.edp-card--http .edp-card-type { background: var(--node-type-http-request); }
.edp-card.edp-card--ifelse .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-if-else) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-if-else) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-if-else); }
.edp-card.edp-card--ifelse .edp-card-type { background: var(--node-type-if-else); }
.edp-card.edp-card--question-classifier .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-question-classifier) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-question-classifier) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-question-classifier); }
.edp-card.edp-card--question-classifier .edp-card-type { background: var(--node-type-question-classifier); }
.edp-card.edp-card--tool .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-tool) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-tool) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-tool); }
.edp-card.edp-card--tool .edp-card-type { background: var(--node-type-tool); }
.edp-card.edp-card--variable-aggregator .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-variable-aggregator) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-variable-aggregator) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-variable-aggregator); }
.edp-card.edp-card--variable-aggregator .edp-card-type { background: var(--node-type-variable-aggregator); }
.edp-card.edp-card--assigner .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-assigner) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-assigner) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-assigner); }
.edp-card.edp-card--assigner .edp-card-type { background: var(--node-type-assigner); }
.edp-card.edp-card--parameter-extractor .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-parameter-extractor) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-parameter-extractor) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-parameter-extractor); }
.edp-card.edp-card--parameter-extractor .edp-card-type { background: var(--node-type-parameter-extractor); }
.edp-card.edp-card--document-extractor .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-document-extractor) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-document-extractor) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-document-extractor); }
.edp-card.edp-card--document-extractor .edp-card-type { background: var(--node-type-document-extractor); }
.edp-card.edp-card--list-operator .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-list-operator) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-list-operator) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-list-operator); }
.edp-card.edp-card--list-operator .edp-card-type { background: var(--node-type-list-operator); }
.edp-card.edp-card--loop .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-loop) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-loop) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-loop); }
.edp-card.edp-card--loop .edp-card-type { background: var(--node-type-loop); }
.edp-card.edp-card--iteration .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-iteration) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-iteration) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-iteration); }
.edp-card.edp-card--iteration .edp-card-type { background: var(--node-type-iteration); }
.edp-card.edp-card--answer .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-answer) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-answer) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-answer); }
.edp-card.edp-card--answer .edp-card-type { background: var(--node-type-answer); }

.edp-card.edp-card--template .edp-card-head { background: linear-gradient(135deg, color-mix(in srgb, var(--node-type-template-transform) 14%, var(--card-bg)), color-mix(in srgb, var(--node-type-template-transform) 8%, var(--card-bg))); border-left: 3px solid var(--node-type-template-transform); }
.edp-card.edp-card--template .edp-card-type { background: var(--node-type-template-transform); }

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
  gap: 16px;
}

.edp-card-error {
  padding: 10px 12px;
  background: #fef2f2;
  border: 1px solid #fecaca;
  border-radius: 6px;
  color: #b91c1c;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
