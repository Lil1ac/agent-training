<template>
  <section aria-label="知识库问答判题" class="knowledge-grading">
    <header class="knowledge-grading__header">
      <div>
        <h3>知识库问答判题</h3>
        <p>平台核对检索与引用，并自动评估回答是否符合题目要求。</p>
      </div>
      <el-switch
        :model-value="model?.enabled ?? false"
        :disabled="!model || disabled || (unavailable && !model.enabled)"
        aria-label="启用知识库问答判题"
        @update:model-value="setEnabled(Boolean($event))"
      />
    </header>

    <div v-if="loadFailed" class="knowledge-grading__body" role="status">
      <p>判题配置暂时无法加载。</p>
      <el-button size="small" @click="$emit('reload')">重试</el-button>
    </div>
    <p v-else-if="!model" class="knowledge-grading__body" role="status">正在加载判题配置…</p>
    <div v-else-if="model.enabled" class="knowledge-grading__body">
      <p v-if="unavailable" role="alert">请先配置含 question 输入、知识检索节点和 answer 输出的参考工作流，或关闭判题。</p>
      <el-form label-position="top" size="small" class="knowledge-grading__form knowledge-grading__form--resources">
        <el-form-item label="判题共享知识库" for="knowledge-qa-dataset">
          <el-select
            id="knowledge-qa-dataset"
            :model-value="model.datasetId ?? undefined"
            :disabled="disabled"
            :loading="resourcesLoading"
            :no-data-text="resourcesFailed ? '知识库载入失败' : '没有已就绪的共享知识库'"
            class="knowledge-grading__select"
            placeholder="选择判题共享知识库"
            filterable
            @update:model-value="updateResource('datasetId', $event)"
          >
            <el-option v-if="unknownDataset" :label="model.datasetId ?? ''" :value="model.datasetId ?? ''" disabled />
            <el-option v-for="item in datasets" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
          <p>发布时，参考流程会使用此知识库检索。</p>
        </el-form-item>
        <el-form-item label="评分模型" for="knowledge-qa-judge-model">
          <el-select
            id="knowledge-qa-judge-model"
            :model-value="model.judgeModelId ?? undefined"
            :disabled="disabled"
            :loading="resourcesLoading"
            :no-data-text="resourcesFailed ? '模型载入失败' : '没有可用的评分模型'"
            class="knowledge-grading__select"
            placeholder="选择评分模型"
            filterable
            @update:model-value="updateResource('judgeModelId', $event)"
          >
            <el-option v-if="unknownJudge" :label="model.judgeModelId ?? ''" :value="model.judgeModelId ?? ''" disabled />
            <el-option v-for="item in judges" :key="item.id" :label="`${item.model} · ${item.providerLabel}`" :value="item.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <div v-if="resourcesFailed || unknownDataset || unknownJudge" class="knowledge-grading__status" role="status">
        <p>{{ resourcesFailed ? '暂时无法加载判题资源。' : '当前配置的知识库或评分模型不可用，请检查资源后重新选择。' }}</p>
        <el-button size="small" :loading="resourcesLoading" @click="loadResources">刷新资源</el-button>
      </div>
      <p>有资料依据时，填写可检索到的资料原文和条款编号。资料未覆盖时，说明期望的回应。</p>

      <fieldset v-for="(item, index) in model.cases" :key="index" class="knowledge-grading__case" :disabled="disabled">
        <legend>隐藏用例 {{ index + 1 }}</legend>
        <el-form label-position="top" size="small" class="knowledge-grading__form">
          <el-form-item label="用例名称" :for="`knowledge-qa-name-${index}`">
            <el-input :id="`knowledge-qa-name-${index}`" :model-value="item.name" :disabled="disabled"
              maxlength="80" @update:model-value="updateCase(index, 'name', $event)" />
          </el-form-item>
          <el-form-item label="测试问题" :for="`knowledge-qa-question-${index}`">
            <el-input :id="`knowledge-qa-question-${index}`" :model-value="item.question" :disabled="disabled"
              type="textarea" :rows="2" maxlength="500" @update:model-value="updateCase(index, 'question', $event)" />
          </el-form-item>
          <el-form-item label="预期事实或回应" :for="`knowledge-qa-expected-facts-${index}`">
            <el-input :id="`knowledge-qa-expected-facts-${index}`" :model-value="item.expectedFacts" :disabled="disabled"
              type="textarea" :rows="3" maxlength="1000" @update:model-value="updateCase(index, 'expectedFacts', $event)" />
          </el-form-item>
          <el-form-item label="参考资料" :for="`knowledge-qa-reference-text-${index}`">
            <el-input :id="`knowledge-qa-reference-text-${index}`" :model-value="item.referenceText" :disabled="disabled"
              type="textarea" :rows="3" maxlength="2000" @update:model-value="updateCase(index, 'referenceText', $event)" />
          </el-form-item>
          <el-form-item label="条款编号（资料未覆盖时留空）" :for="`knowledge-qa-citation-${index}`">
            <el-input :id="`knowledge-qa-citation-${index}`" :model-value="item.citation ?? ''" :disabled="disabled"
              maxlength="34" placeholder="例如 L-01" @update:model-value="updateCase(index, 'citation', $event)" />
          </el-form-item>
        </el-form>
        <KnowledgeTrialPanel
          v-if="trialsEnabled"
          :key="`${taskId}-${index}-${model.cases.length}`"
          :dataset-id="model.datasetId"
          :model-id="model.judgeModelId"
          :question="item.question"
          :disabled="disabled || !resourcesLoaded || unknownDataset || unknownJudge"
        />
        <el-button type="danger" text size="small" :disabled="disabled" @click="removeCase(index)">删除此用例</el-button>
      </fieldset>

      <div class="knowledge-grading__row">
        <el-button size="small" type="primary" plain :disabled="disabled || model.cases.length >= 6"
          @click="addCase">添加隐藏用例</el-button>
        <p>{{ model.cases.length }} / 6 个用例</p>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import knowledgeApi, { type DatasetItem } from '@/api/knowledgeApi'
import { modelCatalogApi, type WorkflowModel } from '@/api/modelCatalogApi'
import type { KnowledgeQaGradingCase, KnowledgeQaGradingConfig } from '@/api/taskManageApi'
import useAuth from '@/composables/useAuth'
import labApi from '@/api/labApi'
import KnowledgeTrialPanel from '@/components/workflow/trial/KnowledgeTrialPanel.vue'

const model = defineModel<KnowledgeQaGradingConfig | null>({ required: true })
const props = defineProps<{ disabled: boolean; unavailable: boolean; loadFailed: boolean; taskId?: string }>()
defineEmits<{ reload: [] }>()

const { user } = useAuth()
const datasets = ref<DatasetItem[]>([])
const judges = ref<Array<WorkflowModel & { id: string }>>([])
const resourcesLoading = ref(false)
const resourcesFailed = ref(false)
const resourcesLoaded = ref(false)
const trialsEnabled = ref(false)
let resourceRequest = 0
const unknownDataset = computed(() => Boolean(resourcesLoaded.value && model.value?.datasetId
  && !datasets.value.some(item => item.id === model.value?.datasetId)))
const unknownJudge = computed(() => Boolean(resourcesLoaded.value && model.value?.judgeModelId
  && !judges.value.some(item => item.id === model.value?.judgeModelId)))

async function loadResources() {
  const userId = user.value?.id
  const request = ++resourceRequest
  resourcesLoading.value = true
  resourcesFailed.value = false
  resourcesLoaded.value = false
  trialsEnabled.value = false
  try {
    if (!userId) throw new Error('Missing user')
    const [sources, catalogue, trials] = await Promise.all([
      knowledgeApi.listStudentDatasets({ userId, taskId: props.taskId }),
      modelCatalogApi.get('llm'),
      labApi.knowledgeTrialsEnabled()
    ])
    if (request !== resourceRequest) return
    datasets.value = (sources ?? []).filter(item => item.visibility === 'TEACHER_SHARED'
      && item.syncStatus === 'READY' && !item.rebuilding
      && (item.readyDocuments ?? 0) > 0 && item.readyDocuments === item.totalDocuments)
    judges.value = (catalogue.models ?? []).filter((item): item is WorkflowModel & { id: string } => Boolean(item.id))
    trialsEnabled.value = trials
    resourcesLoaded.value = true
  } catch {
    if (request === resourceRequest) resourcesFailed.value = true
  } finally {
    if (request === resourceRequest) resourcesLoading.value = false
  }
}

watch([() => model.value?.enabled, () => props.taskId, () => user.value?.id], ([enabled], _, onCleanup) => {
  // 切换任务或关闭判题时使前一组结果失效，试验开关与本次资源目录一起刷新。
  onCleanup(() => { resourceRequest++ })
  if (enabled) void loadResources()
}, { immediate: true })

function setEnabled(enabled: boolean) {
  if (model.value) model.value = { ...model.value, enabled }
}

function updateResource(field: 'datasetId' | 'judgeModelId', value: string) {
  if (model.value) model.value = { ...model.value, [field]: value }
}

function addCase() {
  if (!model.value || model.value.cases.length >= 6) return
  model.value = { ...model.value, cases: [...model.value.cases, {
    name: '', question: '', expectedFacts: '', referenceText: '', citation: null
  }] }
}

function removeCase(index: number) {
  if (model.value) model.value = { ...model.value, cases: model.value.cases.filter((_, i) => i !== index) }
}

function updateCase(index: number, field: keyof KnowledgeQaGradingCase, value: string) {
  if (model.value) model.value = { ...model.value, cases: model.value.cases.map((item, i) =>
    i === index ? { ...item, [field]: field === 'citation' && !value ? null : value } : item) }
}
</script>

<style scoped>
.knowledge-grading {
  border: 1px solid var(--card-border);
  border-radius: 10px;
  background: var(--card-bg);
  overflow: hidden;
}

.knowledge-grading__header,
.knowledge-grading__row,
.knowledge-grading__status {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 8px 12px;
}

.knowledge-grading__header,
.knowledge-grading__body {
  padding: 10px 14px;
}

.knowledge-grading__body {
  border-top: 1px solid var(--card-border);
  display: grid;
  gap: 12px;
  justify-items: start;
}

.knowledge-grading h3 {
  margin: 0;
  font-size: 13px;
}

.knowledge-grading p {
  margin: 0;
  color: var(--text-color-secondary);
  font-size: 12px;
}

.knowledge-grading__case {
  justify-self: stretch;
  min-width: 0;
  margin: 0;
  padding: 8px 12px;
  border: 1px solid var(--card-border);
  border-radius: 8px;
}

.knowledge-grading__case legend {
  padding-inline: 4px;
  color: var(--text-color);
  font-size: 12px;
}

.knowledge-grading__case > button {
  margin-top: 8px;
}

.knowledge-grading__form {
  width: 100%;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr));
  gap: 8px 12px;
}

.knowledge-grading__form--resources {
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 260px), 1fr));
}

.knowledge-grading__form :deep(.el-form-item) {
  min-width: 0;
  margin: 0;
}

.knowledge-grading__select {
  width: 100%;
}

.knowledge-grading__row {
  width: 100%;
}
</style>
