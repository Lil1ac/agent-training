<template>
  <section ref="editor" aria-label="通用判题" class="generic-grading">
    <header class="generic-grading__header">
      <div>
        <h3>{{ model?.practice ? '题库判题' : '通用判题' }}</h3>
        <p v-if="model?.practice">按输入和期望答案生成检查项，展开单个用例可调整权重和执行要求。</p>
        <p v-else>设置测试用例和评分规则，可用参考工作流预先验证。</p>
      </div>
      <el-button v-if="model?.practice && model.enabled && canSimulate" :disabled="disabled || !!unavailable"
        @click="openScene()">模拟环境</el-button>
      <el-button v-if="model?.practice && model.enabled" type="primary" :disabled="disabled || !!unavailable || !inputs.length"
        @click="batchOpen = true">批量生成规则</el-button>
      <el-switch v-else :model-value="model?.enabled ?? false" aria-label="启用通用判题"
        :disabled="!model || disabled || !!model.practice || (!!unavailable && !model.enabled)"
        @update:model-value="setEnabled(Boolean($event))" />
    </header>

    <PracticeScenarioEditor v-if="sceneOpen && model?.practice" :key="taskId" :cases="model.cases"
      :editing="sceneCase" @close="sceneOpen = false" @apply="applyScene" />
    <PracticeBatchEditor v-if="batchOpen && model?.practice" :key="taskId"
      :task-id="taskId" :config="model" :inputs="inputs" :outputs="outputs"
      :reference-dirty="referenceDirty" :disabled="disabled || !!unavailable"
      @close="batchOpen = false" @apply="applyBatch" />
    <PracticeSettingsEditor :teacher-graph="teacherGraph" v-if="model" v-model="model" :disabled="disabled" :trial="trial" :reference-dirty="referenceDirty" />
    <div v-if="loadFailed" class="generic-grading__body" role="status">
      <p>判题配置暂时无法加载。</p>
      <el-button size="small" @click="$emit('reload')">重试</el-button>
    </div>
    <p v-else-if="!model" class="generic-grading__body" role="status">正在加载判题配置…</p>
    <div v-else-if="model.enabled || model.cases.length || unavailable" class="generic-grading__body">
      <p v-if="unavailable" role="status">{{ unavailable }}</p>
      <template v-if="model.enabled || model.cases.length">
        <el-form v-if="showDataset || showJudge" label-position="top" size="small" class="generic-grading__grid">
          <el-form-item v-if="showDataset" label="判题共享知识库">
            <el-select v-model="model.datasetId" aria-label="判题共享知识库" filterable clearable :value-on-clear="null"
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
          <legend>{{ model.practice && item.sample != null ? '公开样例' : '隐藏用例' }} {{ index + 1 }}</legend>
          <button v-if="model.practice" type="button" class="generic-case__summary" :disabled="disabled"
            :aria-expanded="expanded.has(caseState(item).id)" @click="toggleCase(item)">
            <strong>{{ item.name || '未命名' }}</strong>
            <span>{{ Object.values(item.inputs).join(' · ') || '待填写输入' }}</span>
            <span>{{ caseSummary(item) }}</span>
            <b>{{ expanded.has(caseState(item).id) ? '收起' : '编辑' }}</b>
          </button>
          <template v-if="!model.practice || expanded.has(caseState(item).id)">
          <el-form v-if="model.practice" class="generic-grading__grid" label-position="top" size="small" :disabled="disabled">
            <el-form-item label="学生可见">
              <el-switch :model-value="item.sample != null" :aria-label="'公开样例 ' + (index + 1)" active-text="公开输入和期望输出"
                @change="item.sample = $event ? (item.scenario ? String(item.checks[0]?.expected ?? '') : '') : null" />
            </el-form-item>
            <el-form-item label="分值权重">
              <el-input-number v-model="item.weight" :min="1" :max="100" :precision="0" placeholder="默认 1" />
            </el-form-item>
            <el-form-item label="执行要求">
              <el-select v-model="item.action" filterable clearable :value-on-clear="null" placeholder="不限节点">
                <el-option v-for="(name, key) in actionNames" :key="key" :value="key" :label="name" />
              </el-select>
            </el-form-item>
            <el-form-item label="工具调用次数（精确匹配）">
              <el-input-number v-model="item.exactTools" :min="0" :max="256" :precision="0" placeholder="不限" />
            </el-form-item>
            <div v-if="inputs.length===1&&!item.scenario" class="dialogue">
              <div>
                <b>多轮对话</b>
                <el-button size="small" link type="primary" :disabled="(item.dialogue?.length||0)>=4"
                  @click="addQuestion(item)">增加前置提问</el-button>
              </div>
              <p v-if="item.dialogue?.length">按顺序运行同一张图，再用下方输入进行最后一轮。模型历史只包含实际回答。前置回答留空时只检查最后一轮。</p>
              <div class="exchange" v-for="(turn,j) in item.dialogue" :key="j">
                <el-input :aria-label="'第 '+(j+1)+' 轮问题'" v-model="turn.question" maxlength="2000" :placeholder="'第 '+(j+1)+' 轮问题'"/>
                <el-input v-model="turn.expected" maxlength="2000" placeholder="本轮预期原文（选填）"/>
                <el-button link @click="item.dialogue?.splice(j,1)">删除</el-button>
              </div>
            </div>
            <el-form-item v-if="item.sample != null" label="期望输出（展示给学生，实际得分依据下方检查项）" style="grid-column:1/-1">
              <el-input v-model="item.sample" type="textarea" :rows="2" maxlength="4000" :readonly="!!item.scenario" />
            </el-form-item>
          </el-form>
          <el-form label-position="top" size="small" class="generic-grading__grid">
            <el-form-item label="用例名称" :for="`generic-grading-case-${index}`">
              <el-input v-model="item.name" :id="`generic-grading-case-${index}`" maxlength="80" :disabled="disabled" />
            </el-form-item>
            <el-form-item v-for="input in inputs" :key="input.name" :label="`${input.label}${input.required ? '（必填）' : ''}`"
              :for="`generic-grading-input-${index}-${input.name}`">
              <el-input v-model="item.inputs[input.name]" :id="`generic-grading-input-${index}-${input.name}`"
                :type="input.multiline ? 'textarea' : 'text'" :rows="2" :maxlength="input.maxLength" :disabled="disabled" />
              <ImportDocumentText v-if="input.multiline" :limit="input.maxLength" :disabled="disabled" @apply="item.inputs[input.name]=$event" />
            </el-form-item>
          </el-form>
          <template v-for="(check, checkIndex) in item.checks" :key="check.id">
            <div v-if="item.scenario && check.id === 'scenario-answer'" class="generic-grading__row scene-answer">
              <div>
                <strong>环境推导答案　{{ check.expected }}</strong>
                <p>{{ item.scenario.target }} · {{ item.scenario.rows.length }} 行数据
                  {{ item.scenario.evidence ? ' · 核验工具证据' : '' }}
                  {{ ['room', 'order'].includes(item.scenario.kind) ? ' · 核对全部记录的最终状态' : '' }}
                </p>
              </div>
              <el-button size="small" :disabled="disabled" @click="openScene(item)">编辑模拟环境</el-button>
            </div>
            <GenericGradingCheckEditor v-else :practice="!!model.practice" v-model="item.checks[checkIndex]"
              :disabled="disabled" :position="checkIndex + 1" :outputs="outputs" :retrieval-nodes="retrievalNodes" :agent-nodes="agentNodes"
              :catalog="toolCatalog" :loading="resourcesLoading"
              @remove="item.checks.splice(checkIndex, 1)" />
          </template>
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
                <h5>语义评分</h5>
                <ul class="generic-preview__list">
                  <li v-for="judgment in previewResult.judgments" :key="judgment.code">
                    <div class="generic-grading__actions">
                      <strong>{{ judgment.label }}</strong>
                      <el-tag size="small" :type="evaluationTagType(judgment.status)" effect="plain">
                        {{ judgmentStatusLabels[judgment.status] }}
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
          </template>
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
import ImportDocumentText from '@/components/workflow/ImportDocumentText.vue'
import knowledgeApi, { type DatasetItem } from '@/api/knowledgeApi'
import labApi, { type EvaluationCaseResult } from '@/api/labApi'
import { modelCatalogApi, type WorkflowModel } from '@/api/modelCatalogApi'
import type { GenericGradingCase, GenericGradingCheck, GenericGradingConfig } from '@/api/taskManageApi'
import { evaluationStatusLabels, evaluationTagType } from '@/components/workflow/composables/useEvaluationResult'
import useAuth from '@/composables/useAuth'
import type { ApiResponse } from '@/utils/request'
import type { WorkflowToolCatalog } from '@/utils/workflowGraphSpec'
import { randomUUID } from '@/utils/uuid'
import { deepClone, stableStringify } from '@/utils/workflowGraph'
import PracticeSettingsEditor from './PracticeSettingsEditor.vue'
import type { PracticeTrial } from '@/views/practice/practiceTrial'
import PracticeBatchEditor from './PracticeBatchEditor.vue'
import PracticeScenarioEditor from './PracticeScenarioEditor.vue'
import { practiceLimit, type PracticeInput } from './practiceBatch'
import { actionNames } from '@/views/practice/practice'
import type { TrajectoryRule } from '@/api/taskManageApi'
import GenericGradingCheckEditor from './GenericGradingCheckEditor.vue'

const model = defineModel<GenericGradingConfig | null>({ required: true })
const props = defineProps<{
  teacherGraph?: unknown
  trial: PracticeTrial
  disabled: boolean
  unavailable?: string
  loadFailed: boolean
  taskId: string
  referenceDirty: boolean
  inputs: PracticeInput[]
  outputs: string[]
  agentNodes: Array<{ id: string; title: string; tools: string[] }>
  retrievalNodes: Array<{ id: string; title: string }>
}>()
defineEmits<{ reload: [] }>()

const MAX_CASES = computed(() => model.value?.practice ? practiceLimit : 6)
const MAX_CHECKS = 12
const MAX_NAME_LENGTH = 80
const editor = ref<HTMLElement>()
const caseStates = new WeakMap<GenericGradingCase, { id: string; placeholder?: { id: string; signature: string } }>()
const batchOpen = ref(false)
const sceneOpen = ref(false)
const sceneCase = shallowRef<GenericGradingCase>()
const canSimulate = computed(() => props.inputs.length === 1 && props.inputs[0]?.name === 'question' && props.outputs.includes('answer'))
const expanded = ref(new Set<string>())

watch([() => props.taskId, () => model.value], () => {
  batchOpen.value = false
  sceneOpen.value = false
  sceneCase.value = undefined
  expanded.value.clear()
})

function openScene(item?: GenericGradingCase) {
  sceneCase.value = item
  sceneOpen.value = true
}

function applyScene(items: GenericGradingCase[]) {
  if (!sceneOpen.value || !model.value?.practice || props.disabled || props.unavailable) return
  const index = sceneCase.value ? model.value.cases.indexOf(sceneCase.value) : -1
  model.value.cases = items
  if (index >= 0 && items[index]) expanded.value.add(caseState(items[index]).id)
  sceneOpen.value = false
}

function applyBatch(items: GenericGradingCase[]) {
  if (!batchOpen.value || !model.value?.practice || props.disabled || props.unavailable) return
  // 一次写回，追加时保留原检查项及其标识。已有试评结果由草稿变更监听器清空。
  model.value.cases = items
  batchOpen.value = false
}

function toggleCase(item: GenericGradingCase) {
  const id = caseState(item).id
  if (expanded.value.has(id)) expanded.value.delete(id)
  else expanded.value.add(id)
}

function caseSummary(item: GenericGradingCase) {
  const first = item.checks[0]
  const rule = first && item.checks.length === 1
    ? checkTypeLabels[first.type] + ' · ' + previewCondition(first)
    : item.checks.length + ' 条检查项'
  return [item.scenario && '模拟环境', item.action && actionNames[item.action], rule].filter(Boolean).join(' · ')
}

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
const checkStatusLabels = { PASSED: '通过', FAILED: '未通过', ERROR: '核验异常' }
const judgmentStatusLabels = { PASSED: '通过', FAILED: '未通过', ERROR: '评分异常' }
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
  JSON_EQUALS: 'JSON 结构和值相等', EXCLUDES: '不包含指定文本', TRAJECTORY: 'Agent 调用过程', LIVE_RESULT: '本次工具查询结果', RETRIEVED: '检查检索结果', CITATION: '检查引用', SEMANTIC: '模型语义评审'
}

const fieldTypeLabels = { STRING: '文本', NUMBER: '数字', BOOLEAN: '布尔值', ARRAY: '数组', OBJECT: '对象', STRING_ARRAY: '文本数组' }

const reuseOptions = computed(() => {
  const targetNames = useExistingCheckNames(reuseTarget.value)
  const selectedIds = new Set(selectedCheckIds.value)
  const sourceChecks = reuseSource.value?.checks.filter(c => !reuseSource.value?.scenario || c.id !== 'scenario-answer') ?? []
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
      testCase: deepClone(item), practice: config.practice, datasetId: config.datasetId, judgeModelId: config.judgeModelId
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
const needsDataset = computed(() => Boolean(model.value?.enabled && (props.retrievalNodes.length > 0 ||
  model.value.cases.some(item => item.action === 'knowledge-retrieval'))) || checks.value.some(check =>
  check.type === 'RETRIEVED' || check.type === 'CITATION' || !!check.retrievalNodeId))
const needsJudge = computed(() => checks.value.some(check => check.type === 'SEMANTIC'))
const showDataset = computed(() => needsDataset.value || !!model.value?.datasetId)
const showJudge = computed(() => needsJudge.value || !!model.value?.judgeModelId)
// 同一份判题草稿的所有用例共享工具签名，复制检查项不会重复加载。
const needsTools = computed(() => checks.value.some(check => check.type === 'TRAJECTORY'))
const needsResources = computed(() => showDataset.value || showJudge.value || needsTools.value)
const toolCatalog = shallowRef<WorkflowToolCatalog>(new Map())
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
    const [sources, catalogue, capabilities] = await Promise.all([
      showDataset.value && userId ? knowledgeApi.listStudentDatasets({ userId, taskId: props.taskId }) : Promise.resolve([]),
      showJudge.value ? modelCatalogApi.get('llm') : Promise.resolve(null),
      needsTools.value ? labApi.getWorkflowCapabilities() : Promise.resolve(null)
    ])
    if (request !== resourceRequest) return
    toolCatalog.value = new Map((capabilities?.tools ?? []).map(tool => [tool.name, tool]))
    datasets.value = (sources ?? []).filter(item => item.visibility === 'TEACHER_SHARED' && item.syncStatus === 'READY'
      && !item.rebuilding && (item.readyDocuments ?? 0) > 0 && item.readyDocuments === item.totalDocuments)
    judges.value = (catalogue?.models ?? []).filter((item): item is WorkflowModel & { id: string } => Boolean(item.id))
  } catch {
    if (request === resourceRequest) resourcesFailed.value = true
  } finally {
    if (request === resourceRequest) resourcesLoading.value = false
  }
}

watch([showDataset, showJudge, needsTools, () => props.taskId], (_, previous) => {
  // 切换任务时丢弃上一份草稿的资源以及仍在返回中的旧请求。
  if (previous[3] !== props.taskId) {
    toolCatalog.value = new Map()
    datasets.value = []
    judges.value = []
  }
  if (needsResources.value) void loadResources()
  else {
    resourceRequest++
    resourcesLoading.value = false
    resourcesFailed.value = false
  }
}, { immediate: true })
onBeforeUnmount(() => { resourceRequest += 1 })

function setEnabled(enabled: boolean) {
  if (model.value) model.value.enabled = enabled
}

function addCase() {
  if (!model.value || model.value.cases.length >= MAX_CASES.value) return
  const item: GenericGradingCase = { name: '', inputs: {}, checks: [] }
  addCheck(item)
  const check = item.checks[0]
  caseState(item).placeholder = { id: check.id, signature: stableStringify(check) }
  model.value.cases.push(item)
  expanded.value.add(caseState(item).id)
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
  if (props.disabled || cases.value.length >= MAX_CASES.value) return
  const sourceIndex = cases.value.indexOf(source)
  if (sourceIndex < 0) return
  const copy = { ...deepClone(source), name: uniqueCopyName(source.name),
    checks: source.checks.map(check => source.scenario && check.id === 'scenario-answer' ? deepClone(check) : cloneCheck(check)) }
  cases.value.splice(sourceIndex + 1, 0, copy)
  expanded.value.add(caseState(copy).id)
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

function addQuestion(item:GenericGradingCase) {
  const questions=item.dialogue??[]
  if(questions.length<4) item.dialogue=[...questions,{question:''}]
}

function previewCondition(check: GenericGradingCheck) {
  const output = check.output ? [check.output, check.path].filter(Boolean).join(' → ') : ''
  const reference = check.retrievalNodeId ? props.retrievalNodes.find(node => node.id === check.retrievalNodeId)?.title || check.retrievalNodeId : ''
  const conditions = {
    LIVE_RESULT: String(check.expected ?? ''),
    FIELD_TYPE: check.valueType && fieldTypeLabels[check.valueType],
    EQUALS: JSON.stringify(check.expected),
    IN_SET: check.values?.map(value => JSON.stringify(value)).join('、'),
    CONTAINS: JSON.stringify(check.expected),
    EXCLUDES: JSON.stringify(check.expected),
    JSON_EQUALS: JSON.stringify(check.expected),
    TRAJECTORY: check.type === 'TRAJECTORY'
      ? (check.expected as TrajectoryRule)?.paths?.map(path => path.map(step => step.tool).join(' → ')).join(' 或 ') : '',
    RETRIEVED: reference,
    CITATION: check.citation || '不引用资料',
    SEMANTIC: check.criterion
  }
  const context = check.type === 'RETRIEVED' ? '' : reference
  return [output, conditions[check.type], context, check.referenceText].filter(Boolean).join(' · ') || '尚未填写条件'
}
</script>

<style scoped>
.dialogue {grid-column:1/-1;display:grid;gap:8px}
.dialogue p{margin:0;line-height:1.6;color:var(--student-muted)}
.dialogue b{font-weight:500;margin-right:10px}
.exchange{display:grid;grid-template-columns:1fr 1fr auto;gap:8px}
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

.generic-case__summary {
  display: grid;
  grid-template-columns: minmax(80px, 0.6fr) minmax(0, 1fr) minmax(0, 1.3fr) auto;
  align-items: center;
  gap: 6px 16px;
  border: none;
  background: transparent;
  color: var(--student-text);
  cursor: pointer;
  text-align: left;
  font: inherit;
  font-size: 13px;
  padding: 4px 0;
  min-width: 0;
}
.generic-case__summary > * {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.generic-case__summary span { color: var(--portal-secondary); }
.generic-case__summary b { color: var(--practice-deep); }
@media (max-width: 800px) {
  .generic-case__summary { grid-template-columns: minmax(0, 1fr) auto; }
  .generic-case__summary span { grid-column: 1; }
  .generic-case__summary b { grid-column: 2; grid-row: 1; }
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
