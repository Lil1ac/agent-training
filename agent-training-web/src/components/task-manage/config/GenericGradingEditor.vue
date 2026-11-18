<template>
  <section ref="editor" aria-label="通用判题" class="generic-grading">
    <header class="generic-grading__header">
      <div>
        <h3>通用判题</h3>
        <p>为本任务配置隐藏输入、输出检查和可选的模型评审。</p>
      </div>
      <el-switch :model-value="model?.enabled ?? false" aria-label="启用通用判题"
        :disabled="!model || disabled || (!!unavailable && !model.enabled)"
        @update:model-value="setEnabled(Boolean($event))" />
    </header>

    <div v-if="loadFailed" class="generic-grading__body" role="status">
      <p>判题配置暂时无法加载。</p>
      <el-button size="small" @click="$emit('reload')">重试</el-button>
    </div>
    <p v-else-if="!model" class="generic-grading__body" role="status">正在加载判题配置…</p>
    <div v-else-if="model.enabled || model.cases.length || unavailable" class="generic-grading__body">
      <p v-if="unavailable" role="status">{{ unavailable }}</p>
      <template v-if="model.enabled || model.cases.length">
        <el-form v-if="needsResources" label-position="top" size="small" class="generic-grading__grid">
          <el-form-item v-if="showDataset" label="课程共享知识库">
            <el-select v-model="model.datasetId" aria-label="通用判题课程共享知识库" filterable clearable :value-on-clear="null"
              :loading="resourcesLoading" :disabled="disabled">
              <el-option v-if="model.datasetId && !datasets.some(item => item.id === model?.datasetId)"
                :label="model.datasetId" :value="model.datasetId" disabled />
              <el-option v-for="item in datasets" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="showJudge" label="评分模型">
            <el-select v-model="model.judgeModelId" aria-label="通用判题评分模型" filterable clearable :value-on-clear="null"
              :loading="resourcesLoading" :disabled="disabled">
              <el-option v-if="model.judgeModelId && !judges.some(item => item.id === model?.judgeModelId)"
                :label="model.judgeModelId" :value="model.judgeModelId" disabled />
              <el-option v-for="item in judges" :key="item.id" :label="`${item.model} · ${item.providerLabel}`" :value="item.id" />
            </el-select>
          </el-form-item>
        </el-form>
        <div v-if="needsResources && resourcesFailed" role="status" class="generic-grading__row">
          <p>暂时无法加载判题资源。</p>
          <el-button size="small" :loading="resourcesLoading" @click="loadResources">刷新资源</el-button>
        </div>
        <fieldset v-for="(item, index) in model.cases" :key="caseState(item).id" class="generic-case" :disabled="disabled">
          <legend>隐藏用例 {{ index + 1 }}</legend>
          <el-form label-position="top" size="small" class="generic-grading__grid">
            <el-form-item label="用例名称" :for="`generic-grading-case-${index}`">
              <el-input v-model="item.name" :id="`generic-grading-case-${index}`" maxlength="80" :disabled="disabled" />
            </el-form-item>
            <el-form-item v-for="input in inputs" :key="input.name" :label="`${input.label}${input.required ? '（必填）' : ''}`"
              :for="`generic-grading-input-${index}-${input.name}`">
              <el-input v-model="item.inputs[input.name]" :id="`generic-grading-input-${index}-${input.name}`"
                :type="input.multiline ? 'textarea' : 'text'" :rows="2" :maxlength="input.maxLength" :disabled="disabled" />
            </el-form-item>
          </el-form>
          <GenericGradingCheckEditor v-for="(check, checkIndex) in item.checks" :key="check.id" v-model="item.checks[checkIndex]"
            :disabled="disabled" :position="checkIndex + 1" :outputs="outputs" :retrieval-nodes="retrievalNodes"
            @remove="item.checks.splice(checkIndex, 1)" />
          <div class="generic-grading__row">
            <div class="generic-grading__actions">
              <el-button plain size="small" :disabled="disabled || item.checks.length >= MAX_CHECKS" @click="addCheck(item)">添加检查项</el-button>
              <el-button plain size="small" :disabled="disabled || model.cases.length < 2 || !remainingChecks(item)"
                @click="openReuse(item)">从其他用例复制检查项</el-button>
            </div>
            <div class="generic-grading__actions">
              <el-button plain size="small" :loading="previewCaseId === caseState(item).id && previewLoading"
                :disabled="disabled || !!unavailable || !model.enabled || previewLoading"
                @click="runPreview(item)">用参考工作流试判</el-button>
              <el-button plain size="small" :disabled="disabled || model.cases.length >= MAX_CASES" @click="copyCase(item)">复制用例</el-button>
              <el-button text type="danger" size="small" :disabled="disabled" @click="model.cases.splice(index, 1)">删除此用例</el-button>
            </div>
          </div>
          <section v-if="previewCaseId === caseState(item).id" aria-label="试判结果" aria-live="polite" class="generic-preview">
            <header class="generic-grading__actions">
              <h4>试判结果</h4>
              <el-tag v-if="previewResult" size="small" :type="evaluationTagType(previewResult.status)">
                {{ evaluationStatusLabels[previewResult.status] }}
              </el-tag>
            </header>
            <p v-if="previewLoading">正在运行参考工作流…</p>
            <p v-else-if="previewError">{{ previewError }}</p>
            <template v-else-if="previewResult">
              <p v-if="previewResult.reason">{{ previewResult.reason }}</p>
              <template v-if="previewResult.output != null">
                <h5>实际输出</h5>
                <pre>{{ previewResult.output }}</pre>
              </template>
              <template v-if="previewRules.length">
                <h5>规则检查</h5>
                <ul class="generic-preview__list">
                  <li v-for="rule in previewRules" :key="rule.code">
                    <div class="generic-grading__actions">
                      <strong>{{ rule.label || '工作流检查' }}</strong>
                      <el-tag size="small" :type="evaluationTagType(rule.status)" effect="plain">
                        {{ checkStatusLabels[rule.status] }}
                      </el-tag>
                    </div>
                    <p v-if="rule.condition">{{ rule.condition }}</p>
                    <p>{{ rule.message }}</p>
                  </li>
                </ul>
              </template>
              <template v-if="previewResult.evidence?.length">
                <h5>执行证据</h5>
                <ul class="generic-preview__list">
                  <li v-for="(entry, evidenceIndex) in previewResult.evidence" :key="evidenceIndex">
                    <strong v-if="entry.citation">[{{ entry.citation }}]</strong>
                    <pre>{{ entry.text }}</pre>
                  </li>
                </ul>
              </template>
              <template v-if="previewResult.judgments?.length">
                <h5>模型建议</h5>
                <ul class="generic-preview__list">
                  <li v-for="judgment in previewResult.judgments" :key="judgment.code">
                    <div class="generic-grading__actions">
                      <strong>{{ judgment.label }}</strong>
                      <el-tag size="small" :type="evaluationTagType(judgment.status)" effect="plain">
                        {{ modelAdviceLabels[judgment.status] }}
                      </el-tag>
                    </div>
                    <p v-if="judgment.criterion">{{ judgment.criterion }}</p>
                    <p v-if="judgment.message">{{ judgment.message }}</p>
                    <pre v-if="judgment.evidence">{{ judgment.evidence }}</pre>
                  </li>
                </ul>
              </template>
            </template>
          </section>
        </fieldset>
        <div class="generic-grading__row">
          <el-button size="small" type="primary" plain :disabled="disabled || model.cases.length >= MAX_CASES" @click="addCase">添加隐藏用例</el-button>
          <p>{{ model.cases.length }} / {{ MAX_CASES }} 个用例</p>
        </div>
      </template>
    </div>
    <el-dialog :model-value="!!reuseTarget" title="从其他用例复制检查项" width="min(620px, 94vw)" append-to-body destroy-on-close
      @update:model-value="(open: boolean) => { if (!open) closeReuse() }">
      <div class="grading-reuse">
        <el-select :model-value="reuseSourceId" placeholder="选择来源用例" aria-label="来源用例" @change="selectReuseSource">
          <el-option v-for="source in reuseSources" :key="source.id" :value="source.id" :label="source.label" />
        </el-select>
        <p v-if="reuseSource && !reuseSource.checks.length">这个用例暂无检查项。</p>
        <el-checkbox-group v-else-if="reuseOptions.length" v-model="selectedCheckIds" class="grading-reuse__checks" aria-label="选择检查项">
          <el-checkbox v-for="option in reuseOptions" :key="option.check.id" :value="option.check.id"
            :aria-label="option.label" :disabled="!!option.disabledReason">
            <strong>{{ option.label }}</strong>
            <span class="grading-reuse__type">{{ checkTypeLabels[option.check.type] }}</span>
            <span class="grading-reuse__condition">{{ previewCondition(option.check) }}</span>
            <span v-if="option.disabledReason" class="grading-reuse__condition">{{ option.disabledReason }}</span>
          </el-checkbox>
        </el-checkbox-group>
      </div>
      <template #footer>
        <div class="grading-reuse__footer">
          <span role="status">已选 {{ selectedCheckIds.length }} 项，可复制 {{ reuseCapacity }} 项</span>
          <div class="generic-grading__actions">
            <el-button @click="closeReuse">取消</el-button>
            <el-button type="primary" :disabled="disabled || !selectedCheckIds.length" @click="applyReuse">复制检查项</el-button>
          </div>
        </div>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, toRaw, watch } from 'vue'
import knowledgeApi, { type DatasetItem } from '@/api/knowledgeApi'
import labApi, { type EvaluationCaseResult } from '@/api/labApi'
import { modelCatalogApi, type WorkflowModel } from '@/api/modelCatalogApi'
import type { GenericGradingCase, GenericGradingCheck, GenericGradingConfig } from '@/api/taskManageApi'
import { evaluationStatusLabels, evaluationTagType } from '@/components/workflow/composables/useEvaluationResult'
import useAuth from '@/composables/useAuth'
import type { ApiResponse } from '@/utils/request'
import { randomUUID } from '@/utils/uuid'
import { deepClone, stableStringify } from '@/utils/workflowGraph'
import GenericGradingCheckEditor from './GenericGradingCheckEditor.vue'

const model = defineModel<GenericGradingConfig | null>({ required: true })
const props = defineProps<{
  disabled: boolean
  unavailable?: string
  loadFailed: boolean
  taskId: string
  inputs: Array<{ name: string; label: string; required: boolean; multiline: boolean; maxLength: number }>
  outputs: string[]
  retrievalNodes: Array<{ id: string; title: string }>
}>()
defineEmits<{ reload: [] }>()

const MAX_CASES = 6
const MAX_CHECKS = 12
const MAX_NAME_LENGTH = 80
const editor = ref<HTMLElement>()
const caseStates = new WeakMap<GenericGradingCase, { id: string; placeholder?: { id: string; signature: string } }>()

function caseState(item: GenericGradingCase) {
  const raw = toRaw(item)
  let state = caseStates.get(raw)
  if (!state) {
    state = { id: randomUUID() }
    caseStates.set(raw, state)
  }
  return state
}

const reuseTargetId = ref('')
const reuseSourceId = ref('')
const selectedCheckIds = ref<string[]>([])
const cases = computed(() => model.value?.cases ?? [])
const previewCaseId = ref('')
const previewResult = shallowRef<EvaluationCaseResult | null>(null)
const previewError = ref('')
const previewLoading = ref(false)
const previewedCase = computed(() => cases.value.find(item => caseState(item).id === previewCaseId.value))
const previewRules = computed(() => (previewResult.value?.checks ?? []).map(result => {
  const check = previewedCase.value?.checks.find(item => item.id === result.code)
  return { ...result, label: result.label || check?.label, condition: check && previewCondition(check) }
}))
const checkStatusLabels = { PASSED: '通过', FAILED: '未通过', REVIEW_REQUIRED: '待核验' }
const modelAdviceLabels = { PASSED: '建议通过', FAILED: '建议不通过', REVIEW_REQUIRED: '暂无可靠建议' }
let previewRequest: AbortController | undefined
let previewSignature = ''

const reuseTarget = computed(() => cases.value.find(item => caseState(item).id === reuseTargetId.value))
const reuseSource = computed(() => cases.value.find(item => item !== reuseTarget.value && caseState(item).id === reuseSourceId.value))
const reuseSources = computed(() => cases.value.flatMap((item, index) => item === reuseTarget.value ? [] : [{
  id: caseState(item).id, label: `用例 ${index + 1} · ${item.name.trim() || '未命名'}`
}]))
const reuseCapacity = computed(() => reuseTarget.value ? remainingChecks(reuseTarget.value) : 0)

const checkTypeLabels = {
  FIELD_TYPE: '字段存在且类型正确', EQUALS: '等于指定值', IN_SET: '属于允许值', CONTAINS: '包含指定文本',
  RETRIEVED: '检查检索结果', CITATION: '检查引用', SEMANTIC: '模型语义评审'
}

const fieldTypeLabels = { STRING: '文本', NUMBER: '数字', BOOLEAN: '布尔值', ARRAY: '数组', OBJECT: '对象', STRING_ARRAY: '文本数组' }

const reuseOptions = computed(() => {
  const targetNames = useExistingCheckNames(reuseTarget.value)
  const selectedIds = new Set(selectedCheckIds.value)
  const sourceChecks = reuseSource.value?.checks ?? []
  const selectedNames = new Set(sourceChecks.filter(check => selectedIds.has(check.id)).map(check => check.label.trim()).filter(Boolean))
  return sourceChecks.map(check => {
    const name = check.label.trim()
    let disabledReason = ''
    if (name && targetNames.has(name)) disabledReason = '目标用例已有同名检查项'
    else if (!selectedIds.has(check.id)) {
      if (name && selectedNames.has(name)) disabledReason = '已选同名检查项'
      else if (selectedIds.size >= reuseCapacity.value) disabledReason = '已达检查项数量上限'
    }
    return { check, label: name || '未命名检查项', disabledReason }
  })
})

// 只识别在当前编辑器里自动添加且从未修改的默认项，避免移除老师留下的规则。
watch(cases, items => {
  for (const item of items) {
    const state = caseState(item)
    if (!state.placeholder) continue
    const original = item.checks.find(check => check.id === state.placeholder?.id)
    if (!original || stableStringify(original) !== state.placeholder.signature) {
      state.placeholder = undefined
    }
  }
}, { deep: true, flush: 'sync' })
watch(() => props.taskId, closeReuse)

// 用例或资源改变后，旧结果不再对应当前草稿；同一任务的其他用例可以继续编辑。
watch(previewedCase, item => {
  if (previewCaseId.value && (!item || stableStringify(item) !== previewSignature)) resetPreview()
}, { deep: true, flush: 'sync' })
watch([() => props.taskId, () => props.disabled, () => props.unavailable,
  () => model.value?.enabled, () => model.value?.datasetId, () => model.value?.judgeModelId], resetPreview, { flush: 'sync' })
onBeforeUnmount(resetPreview)

function resetPreview() {
  previewRequest?.abort()
  previewRequest = undefined
  previewCaseId.value = ''
  previewResult.value = null
  previewError.value = ''
  previewLoading.value = false
}

async function runPreview(item: GenericGradingCase) {
  const config = model.value
  if (props.disabled || props.unavailable || !config?.enabled || previewLoading.value) return
  resetPreview()
  const request = new AbortController()
  previewRequest = request
  previewSignature = stableStringify(item)
  previewCaseId.value = caseState(item).id
  previewLoading.value = true
  try {
    const result = await labApi.previewGenericEvaluation(props.taskId, {
      testCase: deepClone(item), datasetId: config.datasetId, judgeModelId: config.judgeModelId
    }, request.signal)
    if (!request.signal.aborted) previewResult.value = result
  } catch (error) {
    if (request.signal.aborted) return
    const fallback = '试判请求失败，请重试。'
    if (isAxiosError<ApiResponse<unknown>>(error)) {
      const response = error.response?.data
      previewError.value = response?.error?.message || response?.message || fallback
    } else {
      previewError.value = error instanceof Error ? error.message : fallback
    }
  } finally {
    if (!request.signal.aborted) {
      previewRequest = undefined
      previewLoading.value = false
    }
  }
}

const { user } = useAuth()
const checks = computed(() => model.value?.cases.flatMap(item => item.checks) ?? [])
const needsDataset = computed(() => Boolean(model.value?.enabled && props.retrievalNodes.length > 0) || checks.value.some(check =>
  check.type === 'RETRIEVED' || check.type === 'CITATION' || !!check.retrievalNodeId))
const needsJudge = computed(() => checks.value.some(check => check.type === 'SEMANTIC'))
const showDataset = computed(() => needsDataset.value || !!model.value?.datasetId)
const showJudge = computed(() => needsJudge.value || !!model.value?.judgeModelId)
const needsResources = computed(() => showDataset.value || showJudge.value)
const datasets = ref<DatasetItem[]>([])
const judges = ref<Array<WorkflowModel & { id: string }>>([])
const resourcesLoading = ref(false)
const resourcesFailed = ref(false)
let resourceRequest = 0

async function loadResources() {
  const userId = user.value?.id
  const request = ++resourceRequest
  resourcesLoading.value = true
  resourcesFailed.value = false
  try {
    if (showDataset.value && !userId) throw new Error('缺少登录用户')
    const [sources, catalogue] = await Promise.all([
      showDataset.value && userId ? knowledgeApi.listStudentDatasets({ userId, taskId: props.taskId }) : Promise.resolve([]),
      showJudge.value ? modelCatalogApi.get('llm') : Promise.resolve(null)
    ])
    if (request !== resourceRequest) return
    datasets.value = (sources ?? []).filter(item => item.visibility === 'TEACHER_SHARED' && item.syncStatus === 'READY'
      && !item.rebuilding && (item.readyDocuments ?? 0) > 0 && item.readyDocuments === item.totalDocuments)
    judges.value = (catalogue?.models ?? []).filter((item): item is WorkflowModel & { id: string } => Boolean(item.id))
  } catch {
    if (request === resourceRequest) resourcesFailed.value = true
  } finally {
    if (request === resourceRequest) resourcesLoading.value = false
  }
}

watch([showDataset, showJudge, () => props.taskId], () => {
  if (needsResources.value) void loadResources()
}, { immediate: true })
onBeforeUnmount(() => { resourceRequest += 1 })

function setEnabled(enabled: boolean) {
  if (model.value) model.value.enabled = enabled
}

function addCase() {
  if (!model.value || model.value.cases.length >= MAX_CASES) return
  const item: GenericGradingCase = { name: '', inputs: {}, checks: [] }
  addCheck(item)
  const check = item.checks[0]
  caseState(item).placeholder = { id: check.id, signature: stableStringify(check) }
  model.value.cases.push(item)
}

function addCheck(item: GenericGradingCase) {
  if (item.checks.length >= MAX_CHECKS) return
  item.checks.push({ id: randomUUID(), label: '', type: 'FIELD_TYPE', output: props.outputs[0], outputFormat: 'TEXT', valueType: 'STRING' })
}

function uniqueCopyName(sourceName: string) {
  const names = new Set(cases.value.map(item => item.name.trim()))
  const base = sourceName.trim() || '隐藏用例'
  let sequence = 1
  while (true) {
    const suffix = sequence === 1 ? '（副本）' : `（副本 ${sequence}）`
    const prefix = base.slice(0, MAX_NAME_LENGTH - suffix.length).replace(/[\uD800-\uDBFF]$/, '').trimEnd()
    const name = prefix + suffix
    if (!names.has(name)) return name
    sequence++
  }
}

function cloneCheck(check: GenericGradingCheck): GenericGradingCheck {
  return { ...deepClone(check), id: randomUUID() }
}

async function copyCase(source: GenericGradingCase) {
  if (props.disabled || cases.value.length >= MAX_CASES) return
  const sourceIndex = cases.value.indexOf(source)
  if (sourceIndex < 0) return
  const copy = { name: uniqueCopyName(source.name), inputs: deepClone(source.inputs), checks: source.checks.map(cloneCheck) }
  cases.value.splice(sourceIndex + 1, 0, copy)
  await nextTick()
  const index = cases.value.findIndex(item => toRaw(item) === copy)
  if (index >= 0) editor.value?.querySelector<HTMLInputElement>(`#generic-grading-case-${index}`)?.focus()
}

function hasDefaultPlaceholder(item: GenericGradingCase) {
  const state = caseState(item).placeholder
  return !!state && item.checks.length === 1 && stableStringify(item.checks[0]) === state.signature
}

function remainingChecks(item: GenericGradingCase) {
  return MAX_CHECKS - (hasDefaultPlaceholder(item) ? 0 : item.checks.length)
}

function useExistingCheckNames(item?: GenericGradingCase) {
  return new Set(item?.checks.map(check => check.label.trim()).filter(Boolean))
}

function openReuse(item: GenericGradingCase) {
  if (props.disabled || cases.value.length < 2 || !remainingChecks(item)) return
  selectReuseSource('')
  reuseTargetId.value = caseState(item).id
}

function selectReuseSource(id: string) {
  selectedCheckIds.value = []
  reuseSourceId.value = id
}

function closeReuse() {
  selectReuseSource('')
  reuseTargetId.value = ''
}

function applyReuse() {
  const target = reuseTarget.value
  const ids = new Set(selectedCheckIds.value)
  if (props.disabled || !target || !ids.size || ids.size > reuseCapacity.value) return
  // 按来源中的顺序复制。已存在的检查项保留原对象和原 ID。
  const selected = reuseOptions.value.filter(option => ids.has(option.check.id) && !option.disabledReason)
  if (selected.length !== ids.size) return
  const retained = hasDefaultPlaceholder(target) ? [] : target.checks
  target.checks = [...retained, ...selected.map(option => cloneCheck(option.check))]
  closeReuse()
}

function previewCondition(check: GenericGradingCheck) {
  const output = check.output ? [check.output, check.path].filter(Boolean).join(' → ') : ''
  const reference = check.retrievalNodeId ? props.retrievalNodes.find(node => node.id === check.retrievalNodeId)?.title || check.retrievalNodeId : ''
  const conditions = {
    FIELD_TYPE: check.valueType && fieldTypeLabels[check.valueType],
    EQUALS: JSON.stringify(check.expected),
    IN_SET: check.values?.map(value => JSON.stringify(value)).join('、'),
    CONTAINS: JSON.stringify(check.expected),
    RETRIEVED: reference,
    CITATION: check.citation || '不引用资料',
    SEMANTIC: check.criterion
  }
  const context = check.type === 'RETRIEVED' ? '' : reference
  return [output, conditions[check.type], context, check.referenceText].filter(Boolean).join(' · ') || '尚未填写条件'
}
</script>

<style scoped>
.generic-grading {
  border: 1px solid var(--card-border);
  border-radius: 10px;
  background: var(--card-bg);
  overflow: hidden;
}

.generic-grading__header,
.generic-grading__row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 8px 12px;
}

.generic-grading__header,
.generic-grading__body {
  padding: 10px 14px;
}

.generic-grading__body,
.generic-case {
  display: grid;
  gap: 12px;
}

.generic-grading__body {
  border-top: 1px solid var(--card-border);
}

.generic-grading__body > .el-button {
  justify-self: start;
}

.generic-grading h3 {
  margin: 0;
  font-size: 13px;
}

.generic-grading p {
  margin: 0;
  color: var(--text-color-secondary);
  font-size: 12px;
}

.generic-case {
  min-width: 0;
  margin: 0;
  padding: 12px;
  border: 1px solid var(--card-border);
  border-radius: 8px;
}

.generic-case legend {
  padding-inline: 4px;
  font-size: 12px;
}

.generic-grading__grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 230px), 1fr));
  gap: 8px 12px;
}

.generic-grading__grid :deep(.el-form-item) {
  min-width: 0;
  margin: 0;
}

.generic-grading__grid :deep(.el-select) {
  width: 100%;
}

.generic-grading__actions,
.grading-reuse__footer {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.generic-grading__actions :deep(.el-button) {
  margin: 0;
}

.generic-preview {
  display: grid;
  gap: 8px;
  padding: 12px 0 0;
  border-top: 1px solid var(--card-border);
}

.generic-preview h4,
.generic-preview h5,
.generic-preview pre,
.generic-preview__list {
  margin: 0;
}

.generic-preview h4,
.generic-preview h5,
.generic-preview__list strong {
  font-size: 12px;
}

.generic-preview__list {
  display: grid;
  gap: 8px;
  padding: 0;
  list-style: none;
}

.generic-preview__list li {
  display: grid;
  gap: 4px;
  min-width: 0;
  overflow-wrap: anywhere;
}

.generic-preview pre {
  max-height: 240px;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font-size: 12px;
}

.grading-reuse {
  display: grid;
  gap: 12px;
}

.grading-reuse p {
  margin: 0;
}

.grading-reuse__checks {
  display: grid;
  gap: 10px;
  max-height: min(48vh, 400px);
  overflow-y: auto;
}

.grading-reuse__checks :deep(.el-checkbox) {
  height: auto;
  margin: 0;
  align-items: flex-start;
  white-space: normal;
}

.grading-reuse__checks :deep(.el-checkbox__input) {
  margin-top: 3px;
}

.grading-reuse__checks :deep(.el-checkbox__label) {
  min-width: 0;
  overflow-wrap: anywhere;
}

.grading-reuse__type {
  margin-inline-start: 8px;
}

.grading-reuse__condition {
  display: block;
  color: var(--text-color-secondary);
}

.grading-reuse__footer {
  justify-content: space-between;
}
</style>
