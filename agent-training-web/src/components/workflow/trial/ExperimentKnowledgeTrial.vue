<template>
  <KnowledgeTrialPanel
    v-if="experiment && enabled"
    :experiment="experiment"
    :dataset-id="dataset.id"
    :model-id="selection?.id ?? null"
    :question="question"
    :disabled="false"
  >
    <p class="hint">先保存当前工作流。试验只读取「{{ dataset.name }}」，不会改动节点配置或提交答案。</p>
    <el-input
      v-model="question" aria-label="试验问题" placeholder="输入想检索的问题" type="textarea"
      :rows="2" maxlength="500" resize="vertical"
    />
    <WorkflowModelSelect :selection="selection" @select="selection = $event" />
  </KnowledgeTrialPanel>
</template>

<script setup lang="ts">
import { inject, ref, watch } from 'vue'
import labApi from '@/api/labApi'
import type { DatasetItem } from '@/api/knowledgeApi'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import WorkflowModelSelect from '../nodes/shared/WorkflowModelSelect.vue'
import KnowledgeTrialPanel from './KnowledgeTrialPanel.vue'
import { experimentTrialKey } from './experimentTrial'

defineProps<{ dataset: DatasetItem }>()
const experiment = inject(experimentTrialKey, null)
const enabled = ref(false)
const question = ref('')
const selection = ref<WorkflowModel | null>(null)

watch(() => experiment?.value, (scope, _, onCleanup) => {
  enabled.value = false
  question.value = ''
  selection.value = null
  if (!scope) return
  const controller = new AbortController()
  onCleanup(() => controller.abort())
  void labApi.knowledgeTrialsEnabled(controller.signal, true).then(available => {
    if (!controller.signal.aborted) enabled.value = available === true
  }).catch(() => {})
}, { immediate: true })
</script>

<style scoped>
.hint { margin: 0; font-size: 12px; color: var(--text-color-secondary); }
</style>
