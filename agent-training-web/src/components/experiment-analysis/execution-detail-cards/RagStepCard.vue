<template>
  <StepCardFrame
    :step="step"
    type-label="知识库检索"
    :title="step.title || '知识库检索'"
    card-class="edp-card--rag edp-card--funnel"
  >
    <div class="edp-funnel-body">
      <RagFunnelContent
        :query="getRagQuery(step)"
        :chunks="getRagChunks(step)"
        :selected-chunk-indices="selectedChunkIndices"
        :result-text="getRagResultText(step)"
        variant="card"
      />
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { getRagQuery, getRagChunks, getRagResultText } from '@/components/experiment-analysis/shared/ragStep'
import { isLlmStep, getLlmContextFromStep } from './shared'
import StepCardFrame from './StepCardFrame.vue'
import type { ParsedStep } from './shared'
import RagFunnelContent from './RagFunnelContent.vue'

const props = defineProps<{
  step: ParsedStep
  stepIndex: number
  allSteps: ParsedStep[]
}>()

const selectedChunkIndices = computed(() => {
  const chunks = getRagChunks(props.step)
  const context = contextUsedByNextLlm(props.stepIndex)
  if (!context) return []
  const indices: number[] = []
  for (let ci = 0; ci < chunks.length; ci++) {
    const chunk = chunks[ci]
    const content = (chunk?.content ?? chunk?.text ?? '').trim()
    if (!content) continue
    const norm = (s: string) => s.replace(/\s+/g, ' ').trim().slice(0, 200)
    const contentNorm = norm(content)
    if (context.includes(contentNorm) || context.includes(content.slice(0, 100))) {
      indices.push(ci)
    }
  }
  return indices
})

function contextUsedByNextLlm(ragStepIndex: number): string {
  const steps = props.allSteps
  for (let i = ragStepIndex + 1; i < steps.length; i++) {
    if (isLlmStep(steps[i])) {
      return getLlmContextFromStep(steps[i])
    }
  }
  return ''
}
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

.edp-card-body.edp-funnel-body {
  padding: 12px 14px;
  font-size: 13px;
}
</style>
