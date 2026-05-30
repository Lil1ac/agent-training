<template>
  <RagStepCard
    v-if="isRagStep(step)"
    :step="step"
    :step-index="stepIndex ?? 0"
    :all-steps="allSteps ?? [step]"
  />
  <AgentStepCard v-else-if="isAgentStep(step)" :step="step" />
  <LlmStepCard
    v-else-if="isLlmStep(step)"
    :step="step"
    :trace="trace!"
    :dify-app-mode="difyAppMode"
  />
  <TemplateTransformStepCard
    v-else-if="(step.node_type || '').toLowerCase() === 'template-transform'"
    :step="step"
  />
  <StartStepCard
    v-else-if="(step.node_type || '').toLowerCase() === 'start'"
    :step="step"
  />
  <EndStepCard
    v-else-if="(step.node_type || '').toLowerCase() === 'end'"
    :step="step"
  />
  <LoopStepCard
    v-else-if="(step.node_type || '').toLowerCase() === 'loop'"
    :step="step"
  />
  <CodeStepCard
    v-else-if="isCodeStep(step)"
    :step="step"
    :trace="trace"
    :node-config="(nodeConfigByNodeId && step.node_id) ? nodeConfigByNodeId[step.node_id] : undefined"
  />
  <AssignerStepCard v-else-if="isAssignerStep(step)" :step="step" />
  <VariableAggregatorStepCard
    v-else-if="isVariableAggregatorStep(step)"
    :step="step"
  />
  <HttpRequestStepCard v-else-if="isHttpRequestStep(step)" :step="step" />
  <IfElseStepCard v-else-if="isIfElseStep(step)" :step="step" />
  <QuestionClassifierStepCard
    v-else-if="isQuestionClassifierStep(step)"
    :step="step"
  />
  <ToolStepCard v-else-if="isToolStep(step)" :step="step" />
  <ParameterExtractorStepCard
    v-else-if="isParameterExtractorStep(step)"
    :step="step"
  />
  <DocumentExtractorStepCard
    v-else-if="isDocumentExtractorStep(step)"
    :step="step"
  />
  <ListOperatorStepCard v-else-if="isListOperatorStep(step)" :step="step" />
  <IterationStepCard v-else-if="isIterationStep(step)" :step="step" />
  <AnswerStepCard v-else-if="isAnswerStep(step)" :step="step" />
  <GenericStepCard v-else :step="step" :step-index="stepIndex ?? 0" />
</template>

<script setup lang="ts">
import { isRagStep } from '@/components/experiment-analysis/shared/ragStep'
import type { ExecutionTrace, ParsedStep } from '@/api/types'
import {
  isAgentStep,
  isLlmStep,
  isCodeStep,
  isAssignerStep,
  isVariableAggregatorStep,
  isHttpRequestStep,
  isIfElseStep,
  isQuestionClassifierStep,
  isToolStep,
  isParameterExtractorStep,
  isDocumentExtractorStep,
  isListOperatorStep,
  isIterationStep,
  isAnswerStep
} from './execution-detail-cards/shared'
import RagStepCard from './execution-detail-cards/RagStepCard.vue'
import AgentStepCard from './execution-detail-cards/AgentStepCard.vue'
import LlmStepCard from './execution-detail-cards/LlmStepCard.vue'
import TemplateTransformStepCard from './execution-detail-cards/TemplateTransformStepCard.vue'
import StartStepCard from './execution-detail-cards/StartStepCard.vue'
import EndStepCard from './execution-detail-cards/EndStepCard.vue'
import LoopStepCard from './execution-detail-cards/LoopStepCard.vue'
import CodeStepCard from './execution-detail-cards/CodeStepCard.vue'
import AssignerStepCard from './execution-detail-cards/AssignerStepCard.vue'
import VariableAggregatorStepCard from './execution-detail-cards/VariableAggregatorStepCard.vue'
import HttpRequestStepCard from './execution-detail-cards/HttpRequestStepCard.vue'
import IfElseStepCard from './execution-detail-cards/IfElseStepCard.vue'
import QuestionClassifierStepCard from './execution-detail-cards/QuestionClassifierStepCard.vue'
import ToolStepCard from './execution-detail-cards/ToolStepCard.vue'
import ParameterExtractorStepCard from './execution-detail-cards/ParameterExtractorStepCard.vue'
import DocumentExtractorStepCard from './execution-detail-cards/DocumentExtractorStepCard.vue'
import ListOperatorStepCard from './execution-detail-cards/ListOperatorStepCard.vue'
import IterationStepCard from './execution-detail-cards/IterationStepCard.vue'
import AnswerStepCard from './execution-detail-cards/AnswerStepCard.vue'
import GenericStepCard from './execution-detail-cards/GenericStepCard.vue'

defineProps<{
  step: ParsedStep
  stepIndex?: number
  allSteps?: ParsedStep[]
  trace?: ExecutionTrace | null
  /** 按 nodeId 的代码节点配置（画布），供 CodeStepCard 展示代码 */
  nodeConfigByNodeId?: Record<string, { code?: string; code_language?: string }>
  difyAppMode?: string
}>()
</script>
