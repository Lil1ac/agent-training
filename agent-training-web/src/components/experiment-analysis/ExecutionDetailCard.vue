<template>
  <RagStepCard
    v-if="isRagStep(step)"
    :step="step"
    :step-index="stepIndex ?? 0"
    :all-steps="allSteps ?? [step]"
  />
  <EndStepCard v-else-if="step.node_type === 'end'" :step="step" />
  <CodeStepCard
    v-else-if="step.node_type === 'code'"
    :step="step"
  />
  <GenericStepCard v-else :step="step" />
</template>

<script setup lang="ts">
import { isRagStep } from '@/components/experiment-analysis/shared/ragStep'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import CodeStepCard from './execution-detail-cards/CodeStepCard.vue'
import EndStepCard from './execution-detail-cards/EndStepCard.vue'
import GenericStepCard from './execution-detail-cards/GenericStepCard.vue'
import RagStepCard from './execution-detail-cards/RagStepCard.vue'

defineProps<{
  step: ParsedStep
  stepIndex?: number
  allSteps?: ParsedStep[]
  trace?: ExecutionTrace | null
  workflowMode?: string
}>()
</script>
