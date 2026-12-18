<template>
  <el-dialog
    v-model="visible"
    title="创建任务"
    width="min(660px, 94vw)"
    top="min(10vh, 56px)"
    class="task-config-create-dialog"
    append-to-body
    destroy-on-close
    :close-on-click-modal="false"
    :close-on-press-escape="!saving"
    :show-close="!saving"
    @open="previewExample"
    @close="resetDialog"
  >
    <el-tabs v-model="mode">
      <el-tab-pane name="manual" label="示例与导入" :disabled="saving && mode !== 'manual'">
        <div class="config-sources">
          <el-button :disabled="busy" :loading="loadingSource === 'example'" @click="previewExample">
            使用会议纪要示例
          </el-button>
          <el-button :disabled="busy" :loading="loadingSource === 'file'" @click="fileInput?.click()">
            导入任务配置 JSON
          </el-button>
          <input ref="fileInput" type="file" accept=".json,application/json" hidden @change="previewFile" />
        </div>
      </el-tab-pane>
      <el-tab-pane name="ai" label="AI 生成" :disabled="saving && mode !== 'ai'">
        <div class="config-ai-form">
          <label for="task-config-model">生成模型</label>
          <el-select
            id="task-config-model"
            v-model="selectedModelId"
            :placeholder="modelPlaceholder"
            :loading="modelCatalog.loading"
            :disabled="busy"
            :value-on-clear="''"
            filterable
            clearable
            no-data-text="暂无可用的平台模型"
            @change="states.ai.errorMessage = ''"
          >
            <el-option
              v-for="model in chatModels"
              :key="model.id"
              :label="`${model.model} · ${model.providerLabel}`"
              :value="model.id"
            />
          </el-select>
          <label for="task-config-requirement">实训需求</label>
          <el-input
            id="task-config-requirement"
            v-model="requirement"
            type="textarea"
            :rows="4"
            :maxlength="MAX_REQUIREMENT_LENGTH"
            :disabled="busy"
            placeholder="例如：给初学者设计一个文本摘要实训，练习变量映射和输出配置，提供两组测试。"
            show-word-limit
            @input="states.ai.errorMessage = ''"
          />
          <div class="config-ai-actions">
            <el-button :loading="loadingSource === 'ai'" :disabled="!canGenerate" @click="generatePreview">
              {{ preview ? '重新生成' : '生成预览' }}
            </el-button>
            <span v-if="loadingSource === 'ai'" class="config-ai-status" role="status">正在生成并校验任务配置…</span>
            <span v-else-if="states.ai.selection && !preview" class="config-ai-status">需求或模型已修改，请重新生成。</span>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-alert v-if="errorMessage" class="config-feedback" type="error" :title="errorMessage" :closable="false" show-icon />

    <div v-if="preview" class="config-preview" aria-label="任务配置预览">
      <h3>{{ preview.draft.name }}</h3>
      <div class="config-metadata">
        <span>{{ preview.draft.mode === 'chat' ? '聊天工作流' : '普通工作流' }}</span>
        <span v-if="preview.draft.difficulty">{{ preview.draft.difficulty }}</span>
        <span v-if="preview.draft.taskType">{{ preview.draft.taskType }}</span>
        <el-tag v-for="tag in preview.draft.tags" :key="tag" size="small" effect="plain">{{ tag }}</el-tag>
      </div>
      <section v-for="(section, index) in descriptionSections" :key="index" class="config-description">
        <h4>{{ section.title }}</h4>
        <p>{{ section.content }}</p>
      </section>

      <el-alert v-if="preview.warnings.length" type="warning" title="配置提示" :closable="false" show-icon>
        <ul class="config-warnings">
          <li v-for="(warning, index) in preview.warnings" :key="index">{{ warning }}</li>
        </ul>
      </el-alert>

      <div class="config-graphs">
        <section v-for="graph in graphSummaries" :key="graph.label" class="config-graph">
          <h4>{{ graph.label }}</h4>
          <p>{{ graph.nodeNames.length }} 个节点，{{ graph.edgeCount }} 条连线</p>
          <p v-if="graph.nodeNames.length" class="config-node-names">{{ graph.nodeNames.join('、') }}</p>
        </section>
      </div>

      <section v-if="preview.draft.standardStepProtocol?.steps.length" class="config-section">
        <h4>标准演练步骤</h4>
        <ol>
          <li v-for="step in preview.draft.standardStepProtocol.steps" :key="step.stepId">
            <strong>{{ step.title }}</strong>
            <p v-if="step.guide">{{ step.guide }}</p>
          </li>
        </ol>
      </section>

      <section v-if="preview.draft.testCases?.length" class="config-section">
        <h4>建议测试</h4>
        <details v-for="(testCase, index) in preview.draft.testCases" :key="index">
          <summary>测试 {{ index + 1 }}</summary>
          <dl class="config-test">
            <template v-if="typeof testCase.question === 'string'">
              <dt>输入</dt>
              <dd>{{ testCase.question }}</dd>
            </template>
            <template v-else>
              <template v-for="(input, key) in testCase.question" :key="key">
                <dt>{{ key }}</dt>
                <dd>{{ input }}</dd>
              </template>
            </template>
            <template v-if="testCase.hint">
              <dt>预期输出</dt>
              <dd>{{ testCase.hint }}</dd>
            </template>
          </dl>
        </details>
      </section>
    </div>

    <template #footer>
      <el-button :disabled="saving" @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!preview || busy" @click="createDraft">
        创建草稿
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { isAxiosError } from 'axios'
import { computed, onBeforeUnmount, ref, shallowReactive, watch } from 'vue'
import type { WorkflowModel } from '@/api/modelCatalogApi'
import taskManageApi, { type TaskConfigPreview } from '@/api/taskManageApi'
import type { Task } from '@/api/types'
import { getGraphPayload, toGraphNodeOptions } from '@/components/task-manage/graph/taskTemplateGraph'
import { loadModelCatalog, useModelCatalog } from '@/composables/useModelCatalog'
import { splitMarkdownByHeadings } from '@/utils/markdown'
import type { ApiResponse } from '@/utils/request'

const visible = defineModel<boolean>({ required: true })
const props = defineProps<{ beforeCreate: () => Promise<boolean> }>()
const emit = defineEmits<{ created: [task: Task] }>()

const MAX_REQUIREMENT_LENGTH = 2000

type ConfigMode = 'manual' | 'ai'
type PreviewSource = 'example' | 'file' | 'ai'

interface PreviewSelection {
  result: TaskConfigPreview
  payload: Record<string, unknown>
  requirement?: string
  modelId?: string
}

interface SourceState {
  selection: PreviewSelection | null
  loadingSource: PreviewSource | null
  errorMessage: string
  request: AbortController | null
}

function createSourceState() {
  return shallowReactive<SourceState>({ selection: null, loadingSource: null, errorMessage: '', request: null })
}

const fileInput = ref<HTMLInputElement | null>(null)
const mode = ref<ConfigMode>('manual')
const requirement = ref('')
const selectedModelId = ref('')
const modelCatalog = useModelCatalog('llm')
const chatModels = computed(() => (modelCatalog.catalog?.models ?? [])
  .filter((model): model is WorkflowModel & { id: string } => Boolean(model.id)))
const modelPlaceholder = computed(() => {
  if (modelCatalog.error) return '暂时无法读取平台模型'
  const catalog = modelCatalog.catalog
  const automatic = catalog?.defaultModel ?? (!catalog?.configuredDefault && chatModels.value.length === 1
    ? chatModels.value[0] : undefined)
  return automatic ? `${automatic.model}（自动使用）` : '选择可用的平台模型'
})
watch(mode, current => {
  if (current === 'ai') void loadModelCatalog('llm')
})
const trimmedRequirement = computed(() => requirement.value.trim())
const states = { manual: createSourceState(), ai: createSourceState() }
const activeState = computed(() => states[mode.value])
const loadingSource = computed(() => activeState.value.loadingSource)
const errorMessage = computed(() => activeState.value.errorMessage)
const saving = ref(false)
const busy = computed(() => Boolean(loadingSource.value) || saving.value)
const canGenerate = computed(() => !busy.value && trimmedRequirement.value.length > 0 &&
  trimmedRequirement.value.length <= MAX_REQUIREMENT_LENGTH)
const activeSelection = computed(() => {
  const selection = activeState.value.selection
  // 预览只对应生成时提交的需求和模型选择。
  if (mode.value === 'ai' && (selection?.requirement !== trimmedRequirement.value
    || selection?.modelId !== selectedModelId.value)) return null
  return selection
})
const preview = computed(() => activeSelection.value?.result ?? null)

// 按任务书标题分节，导入预览中的正文保留为纯文本。
const descriptionSections = computed(() => splitMarkdownByHeadings(preview.value?.draft.description ?? ''))

const graphSummaries = computed(() => {
  const draft = preview.value?.draft
  if (!draft) return []
  const sources = [{ label: '学生模板', data: draft.templateGraph }]
  if (draft.answerGraph) sources.push({ label: '参考工作流', data: draft.answerGraph })
  return sources.map(({ label, data }) => {
    const graph = getGraphPayload(data)
    return {
      label,
      nodeNames: toGraphNodeOptions(graph).map((node) => node.title || node.type || node.id),
      edgeCount: graph?.edges?.length ?? 0
    }
  })
})

function resetDialog() {
  for (const state of Object.values(states)) {
    // 取消等待并丢弃晚到的结果，避免重新打开时显示上一次的预览。
    state.request?.abort()
    state.request = null
    state.selection = null
    state.loadingSource = null
    state.errorMessage = ''
  }
  mode.value = 'manual'
  requirement.value = ''
  selectedModelId.value = ''
}

onBeforeUnmount(resetDialog)

async function loadPreview(source: PreviewSource, fetchSelection: (signal: AbortSignal) => Promise<PreviewSelection>) {
  const state = states[source === 'ai' ? 'ai' : 'manual']
  if (state.loadingSource || saving.value) return
  const request = new AbortController()
  state.request = request
  state.selection = null
  state.errorMessage = ''
  state.loadingSource = source
  try {
    const selection = await fetchSelection(request.signal)
    if (state.request === request) state.selection = selection
  } catch (error) {
    if (state.request === request) {
      state.errorMessage = source === 'ai' && isAxiosError(error) && error.code === 'ECONNABORTED'
        ? '等待生成超时，请重试'
        : getErrorMessage(error, source === 'ai' ? '生成任务配置失败，请重试' : '无法预览任务配置')
    }
  } finally {
    if (state.request === request) {
      state.request = null
      state.loadingSource = null
    }
  }
}

function previewManual(source: 'example' | 'file', readPayload: (signal: AbortSignal) => Promise<unknown>) {
  return loadPreview(source, async (signal) => {
    const payload = await readPayload(signal)
    if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
      throw new Error('任务配置应为一个 JSON 对象')
    }
    const input = payload as Record<string, unknown>
    return { result: await taskManageApi.previewConfig(input, signal), payload: input }
  })
}

function previewExample() {
  void previewManual('example', taskManageApi.getMeetingNotesExample)
}

function previewFile(event: Event) {
  const input = event.currentTarget as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  void previewManual('file', async () => {
    const contents = await file.text()
    try {
      return JSON.parse(contents)
    } catch {
      throw new Error('文件不是有效的 JSON，请检查后重新导入')
    }
  })
}

function generatePreview() {
  if (!canGenerate.value) return
  const input = trimmedRequirement.value
  const modelId = selectedModelId.value
  void loadPreview('ai', async (signal) => {
    const result = await taskManageApi.generateConfig(input, modelId || undefined, signal)
    return { result, payload: result.draft, requirement: input, modelId }
  })
}

async function createDraft() {
  const selection = activeSelection.value
  const state = activeState.value
  if (!selection || busy.value) return
  saving.value = true
  state.errorMessage = ''
  try {
    if (!(await props.beforeCreate())) return
    // 创建接口会再次校验已预览的配置，包括 AI 生成结果。
    const task = await taskManageApi.createFromConfig(selection.payload)
    emit('created', task)
    visible.value = false
  } catch (error) {
    state.errorMessage = getErrorMessage(error, '创建草稿失败，请重试')
  } finally {
    saving.value = false
  }
}

function getErrorMessage(error: unknown, fallback: string) {
  if (isAxiosError<ApiResponse<unknown>>(error)) {
    return error.response?.data?.error?.message || error.response?.data?.message || fallback
  }
  return error instanceof Error && error.message ? error.message : fallback
}
</script>

<style scoped>
:global(.task-config-create-dialog) {
  display: flex;
  flex-direction: column;
  max-height: calc(100dvh - min(20vh, 112px));
}

:global(.task-config-create-dialog > .el-dialog__body) {
  min-height: 0;
  overflow: auto;
}

:global(.task-config-create-dialog > .el-dialog__header),
:global(.task-config-create-dialog > .el-dialog__footer) {
  flex-shrink: 0;
}

.config-sources,
.config-ai-actions,
.config-metadata {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}

.config-sources :deep(.el-button + .el-button) {
  margin-left: 0;
}

.config-ai-form {
  display: grid;
  gap: 8px;
}

.config-ai-status {
  color: var(--text-color-secondary);
}

.config-feedback,
.config-preview {
  margin-top: 16px;
}

.config-preview {
  display: grid;
  gap: 16px;
  padding-top: 18px;
  border-top: 1px solid var(--card-border);
  overflow-wrap: anywhere;
}

.config-preview h3,
.config-preview h4,
.config-preview p {
  margin: 0;
}

.config-preview h3 {
  font-size: 18px;
  color: var(--text-color);
}

.config-metadata,
.config-node-names,
.config-test dt {
  color: var(--text-color-secondary);
}

.config-description h4 { color: var(--student-text); font-size: 14px; }
.config-description p { margin-top: 4px; line-height: 1.7; color: var(--portal-secondary); }
.config-description p,
.config-section li p,
.config-test dd {
  white-space: pre-wrap;
}

.config-graphs {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(210px, 100%), 1fr));
  gap: 8px;
}

.config-graph {
  display: grid;
  gap: 4px;
  padding: 10px 12px;
  background: var(--panel-bg);
  border-radius: var(--el-border-radius-base);
}

.config-section {
  display: grid;
  gap: 6px;
}

.config-section ol,
.config-warnings {
  margin: 0;
  padding-inline-start: 20px;
}

.config-section li + li {
  margin-top: 6px;
}

.config-section summary {
  cursor: pointer;
}

.config-test {
  display: grid;
  grid-template-columns: minmax(64px, 1fr) minmax(0, 3fr);
  gap: 4px 12px;
  margin: 6px 0;
}

.config-test dd {
  margin: 0;
}
:global(.task-config-create-dialog) { display: flex; flex-direction: column; max-height: calc(100dvh - min(10vh, 56px) - 18px); }
:global(.task-config-create-dialog .el-dialog__body) { overflow-y: auto; min-height: 0; }
:global(.task-config-create-dialog .el-dialog__footer) { flex-shrink: 0; border-top: 1px solid var(--student-border); }
.config-sources { flex-wrap: wrap; }
</style>
