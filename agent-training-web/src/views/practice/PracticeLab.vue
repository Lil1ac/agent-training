<template>
  <section class="oj lab-space" v-loading="loading">
    <header class="oj-between">
      <div class="heading">
        <router-link class="oj-link" :to="problemRoute(taskId)">
          <el-icon aria-hidden="true"><ArrowLeft /></el-icon>返回题目
        </router-link>
        <b>{{ solution ? '题解实验' : '节点实验' }}</b>
        <small :title="task?.name">{{ task?.practice?.settings.code }}　{{ task?.name }}</small>
      </div>
      <div class="actions" v-if="ready">
        <button v-if="solution" class="oj-link" :disabled="running" @click="sync.resolve(loadCloud)">
          {{ sync.status.value }}
        </button>
        <button class="oj-button" :disabled="running" @click="reset">还原示例</button>
        <button class="oj-button primary" @click="openTrial">试运行</button>
      </div>
    </header>
    <el-result v-if="!loading && !ready" icon="warning" :title="error || '当前版本没有可用的公开题解图'" />
    <div v-if="ready && task" class="lab-grid">
      <aside>
        <div class="summary">
          <template v-if="solution">
            <b>公开题解副本</b>
            <p>修改只保留在副本中，运行不会提交评测。</p>
            <details v-if="task.practice?.settings.solution">
              <summary>解题思路</summary>
              <p>{{ task.practice.settings.solution }}</p>
            </details>
          </template>
          <template v-else>
            <label for="node-sample">选择节点</label>
            <select id="node-sample" :value="kind" aria-describedby="sample-notice"
              :disabled="running || uploading" @change="changeExample">
              <option value="file">文件输入与文字识别（OCR）</option>
              <option v-for="(guide, key) in nodeGuide" :key="key" :value="key">{{ guide[0] }}</option>
            </select>
            <small id="sample-notice">切换示例会清空当前修改。</small>
            <p v-if="kind === 'file'">试运行时选一份通知或图片，比较原件与识别出的正文。仅提取文字。</p>
            <p v-else>{{ nodeGuide[kind]?.[2] }}</p>
          </template>
        </div>
        <NodeSidebar learn :grading="solution" :selected-node="selected" @insert="canvas?.insertInView($event)" />
      </aside>
      <section class="space">
        <WorkflowCanvas
          :key="revision"
          :initial-focus-node-id="focusId"
          ref="canvas"
          :selected-node="selected"
          :read-only="running"
          :grading="solution"
          workbench-view
          teaching-tools
          @node-select="select"
          @canvas-click="selected = null"
        />
        <div class="fit">
          <button type="button" class="oj-button" @click="canvas?.fitToViewport()">查看全图</button>
          <button v-if="selected" type="button" class="oj-button" @click="canvas?.focusNodeById(selected.id)">
            定位所选
          </button>
        </div>
      </section>
      <aside ref="detail" class="detail">
        <nav class="oj-nav" aria-label="实验面板">
          <button :class="{ selected: panel === 'config' }" :aria-pressed="panel === 'config'" @click="panel = 'config'">配置</button>
          <button :class="{ selected: panel === 'test' }" :aria-pressed="panel === 'test'" @click="panel = 'test'">输入与结果</button>
          <button v-if="solution" :class="{ selected: panel === 'note' }" :aria-pressed="panel === 'note'" @click="panel = 'note'">笔记</button>
        </nav>
        <div v-show="panel === 'config'" class="lab-settings">
          <PropertyPanel
            v-if="selected"
            :key="selected.id"
            :node="selected"
            :readonly="running"
            :task-id="taskId"
            workflow-mode="workflow"
            :step-allow-edit-node-ids="[]"
            :step-editable-fields-by-node-id="{}"
          />
          <p v-else class="oj-note">选择画布上的节点，查看或修改参数。</p>
        </div>
        <div class="oj-gap lab-run" v-if="panel === 'test'">
          <template v-if="solution">
            <div class="chips">
              <button
                v-for="s in task.practice?.samples"
                :key="s.index"
                class="oj-link"
                :disabled="running"
                @click="fill(s.inputs)"
              >
                {{ s.name }}
              </button>
            </div>
          </template>
          <div v-else-if="showLoopCases" class="chips">
            <button
              v-for="item in loopCases"
              :key="item.name"
              class="oj-button"
              type="button"
              :class="{ primary: inputs.question === item.text && inputs.preserve === item.preserve }"
              :aria-pressed="inputs.question === item.text && inputs.preserve === item.preserve"
              :disabled="running"
              @click="Object.assign(inputs, { question: item.text, preserve: item.preserve })"
            >
              {{ item.name }}
            </button>
          </div>
          <div
            v-for="v in fields"
            :key="v.variable"
            class="oj-stack"
            :class="{ 'boolean-input': v.type === 'checkbox' }"
          >
            <div class="oj-between">
              <label :for="'lab-field-' + v.variable">
                {{ v.label || v.variable }}{{ v.required ? ' · 必填' : '' }}
              </label>
              <ImportDocumentText
                v-if="v.type === 'paragraph'"
                :limit="v.max_length"
                :disabled="running"
                @apply="inputs[v.variable] = $event"
              />
            </div>
            <input
              v-if="v.type === 'file'"
              :id="'lab-field-' + v.variable"
              type="file"
              :disabled="running"
              @change="upload(v.variable, $event)"
            />
            <input
              v-else-if="v.type === 'checkbox'"
              v-model="inputs[v.variable]"
              :id="'lab-field-' + v.variable"
              type="checkbox"
              :disabled="running"
            />
            <el-select
              v-else-if="v.type === 'select'"
              v-model="inputs[v.variable]"
              :id="'lab-field-' + v.variable"
              :aria-label="v.label || v.variable"
              :disabled="running"
              :clearable="!v.required"
            >
              <el-option v-for="value in v.options" :key="value" :value="value" :label="value" />
            </el-select>
            <el-input
              v-else
              v-model="inputs[v.variable]"
              :id="'lab-field-' + v.variable"
              :type="v.type === 'paragraph' ? 'textarea' : v.type === 'number' ? 'number' : 'text'"
              :maxlength="v.max_length"
              :rows="3"
              :disabled="running"
            />
          </div>
          <p v-if="notice" class="oj-note">{{ notice }}</p>
          <button class="oj-button primary" :disabled="running || uploading" @click="run">
            {{ running ? '运行中…' : '运行实验' }}
          </button>
          <el-alert v-if="error" type="warning" :title="error" :closable="false" />
          <template v-if="result">
            <small v-if="changed">画布或输入已修改，下面是上次结果。</small>
            <b>{{ result.status === 'PASSED' ? '实验输出' : '本轮没有完整输出' }}</b>
            <PracticePayload v-if="result.output" :text="result.output" />
            <CaseReplay :item="result" :graph="executed" can-focus @focus="canvas?.focusNodeById($event)" />
          </template>
        </div>
        <el-input
          v-if="panel === 'note'"
          v-model="note"
          type="textarea"
          aria-label="题解实验笔记"
          :rows="12"
          maxlength="20000"
          placeholder="记录修改前后的区别"
        />
      </aside>
    </div>
  </section>
</template>
<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { ArrowLeft } from '@element-plus/icons-vue'
import { useRoute, onBeforeRouteLeave } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import ImportDocumentText from '@/components/workflow/ImportDocumentText.vue'
import useAuth from '@/composables/useAuth'
import { loadModelCatalog } from '@/composables/useModelCatalog'
import { getDefaultLlmModel } from '@/config/defaultModel'
import { useTaskStore } from '@/stores/taskStore'
import { generateDiff, processGraphData } from '@/utils/workflowSerializer'
import { deepClone, stableStringify } from '@/utils/workflowGraph'
import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import NodeSidebar from '@/components/workflow/NodeSidebar.vue'
import PropertyPanel from '@/components/workflow/PropertyPanel.vue'
import { provideVariableDrag } from '@/components/workflow/composables/useVariableDrag'
import { providePracticeContext } from '@/components/workflow/composables/usePracticeContext'
import { nodeGuide } from '@/components/workflow/nodeGuide'
import type { Task } from '@/types/Task'
import type { PracticeOutcome } from '@/types/Practice'
import api from '@/api/practiceApi'
import taskApi from '@/api/taskApi'
import labApi from '@/api/labApi'
import { problemRoute } from './practice'
import CaseReplay from './CaseReplay.vue'
import knowledge from '@/api/knowledgeApi'
import { labExample, loopCases, type SampleResources } from './labExamples'
import { useDraftSync } from './useDraftSync'
import PracticePayload from './PracticePayload.vue'
import './practice.css'

type Graph = ReturnType<typeof generateDiff>
const route = useRoute(),
  taskId = String(route.params.taskId),
  solution = route.query.mode === 'solution'
const kind = ref(
  route.query.node === 'file' || Object.prototype.hasOwnProperty.call(nodeGuide, String(route.query.node))
    ? String(route.query.node)
    : 'template-transform'
)
const store = useTaskStore()
const { user } = useAuth()
const actor = () => user.value?.id || ''
const sync = useDraftSync('solution', ref(false), actor)
const task = shallowRef<Task>(),
  selected = ref<any>(),
  canvas = ref<InstanceType<typeof WorkflowCanvas>>()
const loading = ref(true),
  ready = ref(false),
  running = ref(false),
  uploading = ref(false),
  error = ref(''),
  revision = ref(0)
const focusId = ref<string>()
const inputs = ref<Record<string, any>>({}),
  panel = ref('config'),
  note = ref('')
const result = ref<PracticeOutcome>(),
  executed = ref<Graph>(),
  baseline = ref('')
const abort = new AbortController()
const fields = computed(() => generateDiff().nodes.find((n) => n.data.type === 'start')?.data.variables || [])
const changed = computed(() => baseline.value !== stableStringify([generateDiff(), inputs.value]))
let dataset: string | undefined
const resources: SampleResources = {}
async function prepareExamples() {
  // 只预填当前题目授权的共享库或明确标识的练习手册，不能自动选中学生的私人资料。
  const [caps, sets] = await Promise.all([
    labApi.getWorkflowCapabilities().catch(() => undefined),
    knowledge.listStudentDatasets({ userId: actor(), taskId }).catch(() => [])
  ])
  const endpoint = caps?.endpoints?.find(
    (e) => e.name === 'geonames' && e.method === 'GET' && e.parameters.join(',') === 'id'
  )
  if (endpoint) resources.endpoint = 'geonames'
  else if (
    caps?.endpoints?.some((e) => e.name === 'demo' && e.method === 'POST' && e.parameters.join(',') === 'keyword')
  )
    resources.endpoint = 'demo'
  const bound = task.value?.practice?.datasetId
  const shared = sets.find(
    (d) =>
      d.visibility === 'TEACHER_SHARED' &&
      d.syncStatus === 'READY' &&
      !d.rebuilding &&
      (bound ? d.id === bound : d.name === '研习室手册')
  )
  if (!shared) return
  dataset = shared.id
  resources.handbook = shared.name === '研习室手册'
  if (!resources.handbook) return
  const docs = await knowledge.listDocuments(dataset, { userId: actor() }).catch(() => undefined)
  resources.document = docs?.items.find((d) => d.name === '研习室手册.txt' && d.syncStatus === 'READY')?.id
}
const showLoopCases = computed(
  () =>
    !solution &&
    kind.value === 'loop-end' &&
    fields.value.some((v: any) => v.variable === 'question' && v.type === 'paragraph') &&
    fields.value.some((v: any) => v.variable === 'preserve' && v.type === 'checkbox')
)
const notice = computed(() => {
  const nodes = generateDiff().nodes
  const types = nodes.map((n) => n.data.type)
  const notes: string[] = []
  if (showLoopCases.value && types.includes('loop-end')) {
    notes.push('勾选保留原文时直接退出。取消勾选后每轮改一处，试试两处和五处错字，比较退出原因。')
  }
  if (types.some((t) => ['agent', 'llm', 'question-classifier', 'parameter-extractor'].includes(t))) {
    notes.push('运行会调用平台模型并消耗额度。')
  }
  if (types.includes('http-request')) {
    const endpoint = nodes.find((n) => n.data.type === 'http-request')?.data.endpoint
    notes.push(
      endpoint === 'geonames'
        ? '编号 1886760 对应江苏苏州。运行会将编号发给 Open-Meteo，请勿填写个人信息。'
        : endpoint
          ? '运行会把已配置的参数发送到平台登记的端点。'
          : '请在配置中选择平台登记的 HTTP 端点。'
    )
  }
  if (types.includes('document-extractor'))
    notes.push(resources.document ? '对照输出检查文档全文和段落。' : '请在配置中选择自己有权访问的已解析文档。')
  if (types.includes('knowledge-retrieval'))
    notes.push(dataset ? '查看召回的原文片段，尝试改变检索词再比较结果。' : '请在配置中选择已完成索引的知识库。')
  return notes.join(' ')
})
provideVariableDrag(computed(() => ready.value && !running.value))
providePracticeContext(
  computed(() => (solution ? { student: true, datasetId: task.value?.practice?.datasetId } : null))
)

const detail = ref<HTMLElement>()
async function openTrial() {
  panel.value = 'test'
  await nextTick()
  // 窄屏的输入面板位于画布下方。切换后滚到面板，避免用户误以为按钮无响应。
  detail.value?.scrollIntoView({ block: 'nearest' })
}
function select(node: any) {
  selected.value = node
  if (node) panel.value = 'config'
}
function fill(value: Record<string, unknown>) {
  inputs.value = { ...value }
}
function install(graph: Graph, focus?: string) {
  selected.value = null
  result.value = undefined
  error.value = ''
  store.setMode('experiment')
  store.setStepPolicy(null)
  store.setTaskData(deepClone(graph), undefined, [])
  store.setViewport(null)
  ready.value = true
  revision.value++
  panel.value = focus ? 'config' : 'test'
  focusId.value = focus
}
function loadCloud(data: { graph: Graph; note: string }) {
  note.value = data.note
  install(data.graph)
}
function build() {
  const paper = task.value?.practice
  if (solution) {
    const example = processGraphData(paper?.settings.solutionGraph)
    if (!example?.nodes || !example.edges) throw new Error('本题没有公开的题解画布')
    install({ ...example, nodes: example.nodes, edges: example.edges, flowVersion: 'training.flow/1' })
    fill(paper?.samples[0]?.inputs || {})
  } else {
    const sample = labExample(kind.value, getDefaultLlmModel(), paper?.datasetId || dataset, resources)
    install(sample.graph, sample.focus)
    fill(
      kind.value === 'file'
        ? {}
        : kind.value === 'loop-end'
          ? { question: sample.example, preserve: true }
          : { question: sample.example }
    )
  }
}
function changeExample(e: Event) {
  kind.value = (e.target as HTMLSelectElement).value
  build()
}
async function reset() {
  try {
    await ElMessageBox.confirm('还原示例会替换当前实验画布，作答草稿不会变化。', '还原示例')
  } catch {
    return
  }
  build()
}
async function upload(name: string, e: Event) {
  const f = (e.target as HTMLInputElement).files?.[0]
  if (!f) return
  uploading.value = true
  delete inputs.value[name]
  try {
    const version = revision.value
    const file = await labApi.uploadFile(actor(), taskId, f, 'experiment')
    if (version !== revision.value) return
    inputs.value[name] = { attachmentId: file.id }
    error.value = ''
  } catch (e) {
    error.value = e instanceof Error ? e.message : '上传失败'
  } finally {
    uploading.value = false
  }
}
async function run() {
  const version = task.value?.publishedVersionId
  if (!version || running.value || uploading.value) return
  error.value = ''
  result.value = undefined
  running.value = true
  try {
    const graph = deepClone(generateDiff())
    const request = Object.fromEntries(
      fields.value.map((v: any) => [v.variable, inputs.value[v.variable] ?? (v.type === 'checkbox' ? false : '')])
    )
    baseline.value = stableStringify([graph, inputs.value])
    const data = await api.experiment(taskId, version, graph, request, abort.signal)
    if (abort.signal.aborted) return
    executed.value = graph
    result.value = {
      status: data.succeeded ? 'PASSED' : 'ERROR',
      weight: 0,
      index: 0,
      checks: [],
      usage: data.usage,
      sample: { name: '实验', inputs: {}, index: 0, weight: 0, expected: '' },
      output: data.outputs ? JSON.stringify(data.outputs, null, 2) : null
    }
    if (!data.succeeded) error.value = data.usage.stopped || '无法确认完整结果，请回放已记录的节点。'
    else if (
      data.outputs &&
      typeof data.outputs === 'object' &&
      'status_code' in data.outputs &&
      typeof data.outputs.status_code === 'number' &&
      data.outputs.status_code >= 400 &&
      graph.nodes.some((n) => n.data.type === 'http-request')
    ) {
      error.value = 'HTTP ' + data.outputs.status_code + '，服务返回了错误。请对照响应正文检查参数和服务状态。'
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '本次实验无法运行'
  } finally {
    running.value = false
  }
}
function save() {
  if (solution && ready.value) sync.queue(deepClone(generateDiff()), note.value)
}
let unsubscribe: (() => void) | undefined
watch(note, save)
onMounted(async () => {
  try {
    const row = await taskApi.getTaskById(taskId)
    if (!row?.practice || !row.publishedVersionId || !actor()) throw new Error('当前题目不可用')
    task.value = row
    if (solution && !row.practice.settings.solutionGraph) throw new Error('本版没有公开的题解画布')
    const draft = solution ? await sync.open(actor(), taskId, row.publishedVersionId) : undefined
    if (!solution) await Promise.all([loadModelCatalog('llm').catch(() => undefined), prepareExamples()])
    if (abort.signal.aborted) return
    if (draft) {
      loadCloud(draft)
      fill(row.practice.samples[0]?.inputs || {})
    } else build()
    if (solution) {
      save()
      unsubscribe = store.$subscribe(save, { flush: 'post' })
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '实验加载失败'
  } finally {
    loading.value = false
  }
})
onBeforeRouteLeave(async () => {
  if (solution) {
    save()
    await sync.drain()
  }
})
onBeforeUnmount(() => {
  abort.abort()
  unsubscribe?.()
  if (solution) {
    save()
    void sync.drain()
  }
})
</script>
<style scoped>
.lab-space.oj {
  container-type: inline-size;
  display: flex;
  flex-direction: column;
  height: 100%;
  overflow: auto;
  padding: 0;
  max-width: none;
}
.lab-space > header {
  padding: 10px 18px 10px 64px;
  gap: 10px;
  flex-wrap: wrap;
  background: var(--student-surface);
  border-bottom: 1px solid var(--student-border);
  min-height: var(--portal-header-height);
  flex-shrink: 0;
}
.actions,
.heading,
.chips {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.heading { min-width: 0; flex: 1; }
.heading b, .heading .oj-link { white-space: nowrap; }
.heading small {
  min-width: 96px;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.heading b { border-left: 1px solid var(--student-border); padding-left: 12px; font-size: 16px; }
.lab-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: clamp(198px, 19cqw, 245px) minmax(0, 1fr) clamp(320px, 31cqw, 450px);
  overflow: hidden;
  background: var(--student-surface);
}
.lab-grid > aside {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.summary {
  padding: 14px;
  border-bottom: 1px solid var(--student-border);
  font-size: 13px;
  line-height: 1.65;
  max-height: 42%;
  overflow: auto;
  overscroll-behavior: contain;
}
.summary p {
  margin-top: 8px;
}
.summary small {
  display: block;
  margin-top: 4px;
  font-size: 12px;
}
.summary label {
  font-weight: 600;
}
.summary select {
  border: 1px solid var(--portal-control-border);
  width: 100%;
  background: var(--student-surface);
  color: inherit;
  border-radius: var(--el-border-radius-base);
  min-height: 36px;
  padding-inline: 8px;
  margin-top: 6px;
}
.space {
  position: relative;
  min-width: 0;
  overflow: hidden;
}
.space .fit {
  display: flex;
  gap: 6px;
  position: absolute;
  top: 12px;
  left: 12px;
  z-index: 5;
}
.fit .oj-button { font-size: 13px; padding: 5px 10px; min-height: 32px; }
.detail {
  border-left: 1px solid var(--student-border);
}
.detail nav {
  padding: 6px 16px 0;
  flex: none;
  border-bottom: 1px solid var(--student-border);
}
.detail > .el-textarea { width: auto; margin: 14px; }
.lab-run,
.lab-settings {
  overflow: auto;
  min-height: 0;
  flex: 1;
  align-content: start;
  padding: 14px;
  overscroll-behavior: contain;
}
.lab-settings {
  padding: 0;
}
.lab-settings > p {
  padding: 12px;
}
.lab-run.oj-gap {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.lab-run .boolean-input {
  display: flex;
  flex-direction: row-reverse;
  justify-content: flex-end;
  align-items: center;
  gap: 6px;
}
.boolean-input label {
  cursor: pointer;
}
.lab-run > * {
  flex-shrink: 0;
}
.lab-run pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 300px;
  overflow: auto;
}
.lab-grid :deep(.node-sidebar-root) {
  height: auto;
  min-height: 0;
  flex: 1;
}
@media (max-width: 900px) {
  .lab-space > header { padding: 10px 14px; }
}
@container (max-width: 830px) {
  .lab-grid {
    flex: none;
    grid-template-columns: minmax(0, 1fr);
  }
  .lab-grid > aside:first-child {
    height: 360px;
    border-bottom: 1px solid var(--student-border);
  }
  .summary { max-height: 48%; }
  .space {
    height: 420px;
  }
  .lab-grid .detail {
    height: clamp(410px, 70dvh, 630px);
    border-left: 0;
    border-top: 1px solid var(--student-border);
  }
}
@container (max-width: 620px) {
  .heading { flex-basis: 100%; }
  .actions { justify-content: flex-end; width: 100%; }
  .actions .oj-link { margin-right: auto; }
  .actions .oj-button { font-size: 13px; padding-inline: 12px; }
}
</style>
