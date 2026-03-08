<template>
  <div class="property-panel property-panel--floating" v-if="node">
    <!-- 顶部身份区：节点类型 + 模式 tag，实训提示 -->
    <div class="panel-identity" :style="identityTypeStyle">
      <div class="panel-identity-row">
        <span class="panel-identity__type-badge">{{ nodeTypeLabel }}</span>
        <el-tag v-if="difyAppMode" size="small" :type="isChatFromMode ? 'primary' : 'success'" effect="plain">
          {{ isChatFromMode ? '聊天' : '工作流' }}
        </el-tag>
      </div>
      <p v-if="showIdentityHint" class="panel-identity__hint">配置该节点在流程中的行为与参数</p>
    </div>

    <div ref="panelContentRef" class="panel-content">
      <el-tabs v-model="activeTab" class="config-tabs" type="border-card">
        <el-tab-pane name="basic" class="config-tab-pane">
          <template #label>
            <span class="tab-label"><el-icon><Setting /></el-icon> 基础</span>
          </template>
          <el-form label-position="top" class="config-form">
            <el-form-item label="节点名称" class="config-form-item">
              <el-input
                v-model="formData.title"
                :disabled="!canEdit('data.title')"
                placeholder="节点名称"
                size="default"
                clearable
                @change="(val: any) => updateField('data.title', val)"
              />
            </el-form-item>
          </el-form>
        </el-tab-pane>
        <el-tab-pane name="logic" class="config-tab-pane">
          <template #label>
            <span class="tab-label"><el-icon><EditPen /></el-icon> 逻辑 / Prompt</span>
          </template>
          <el-form v-if="configComponent" label-position="top" class="config-form">
            <div class="panel-section-body">
              <component
                :is="configComponent"
                :form-data="formDataForConfig"
                :update-field="updateField"
                :can-edit="canEdit"
                :source-nodes="sourceNodes"
                :iteration-child-nodes="iterationChildNodes"
                :task-id="taskId"
                :node-id="node?.id"
                :variable-groups="currentVariableGroups"
                :is-chat-workflow="isChatFromMode"
                :conversation-variables="conversationVariables"
              />
            </div>
          </el-form>
          <p v-else class="config-tab-empty">该节点无额外逻辑配置</p>
        </el-tab-pane>
        <el-tab-pane name="debug" class="config-tab-pane">
          <template #label>
            <span class="tab-label"><el-icon><VideoPlay /></el-icon> 调试</span>
          </template>
          <div class="panel-debug-content">
            <slot name="run-test" :node="node">
              <div class="run-test-inline">
                <el-button type="primary" size="default" :loading="inlineRunLoading" @click="$emit('run-test', node)">
                  <el-icon><VideoPlay /></el-icon>
                  试一试 (Run Test)
                </el-button>
                <div v-if="inlineRunResult" class="run-test-result">
                  <div v-if="inlineRunResult.error" class="run-test-error">{{ inlineRunResult.error }}</div>
                  <div v-else-if="inlineRunResult.output" class="run-test-output">{{ inlineRunResult.output }}</div>
                </div>
              </div>
            </slot>
            <el-collapse v-model="collapseActiveNames" class="panel-bottom-collapse">
              <el-collapse-item v-if="outputVariablesRefList.length > 0" name="output-vars" class="panel-collapse-item">
                <template #title>
                  <span class="output-vars-title">
                    <el-icon><Document /></el-icon>
                    <span>输出变量</span>
                  </span>
                </template>
                <div class="output-vars-list">
                  <div v-for="(item, i) in outputVariablesRefList" :key="i" class="output-var-item">
                    <span class="var-name">{{ item.name }}</span>
                    <span v-if="item.type" class="var-type">{{ item.type }}</span>
                  </div>
                </div>
              </el-collapse-item>
              <el-collapse-item v-if="!readonly && Object.keys(changes).length > 0" name="changes" class="panel-collapse-item">
                <template #title>
                  <span class="changes-summary-title">
                    <el-icon><EditPen /></el-icon>
                    <span>本次修改</span>
                  </span>
                </template>
                <ul class="changes-list">
                  <li v-for="(val, key) in changes" :key="key">{{ key }}: {{ val }}</li>
                </ul>
              </el-collapse-item>
            </el-collapse>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
  <div v-else class="empty-panel">
    <el-icon class="empty-panel-icon"><Select /></el-icon>
    <p class="empty-panel-text">请选择一个节点</p>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, watch, computed, toRef, provide, nextTick } from 'vue'
import { Document, EditPen, Select, Setting, VideoPlay } from '@element-plus/icons-vue'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import { usePromptVariableGroups } from './composables/usePromptVariableGroups'
import { getConfigComponent, getOutputVariables } from './nodes'
import { getDefaultLlmModel, getDefaultAgentModelValue } from '@/config/defaultModel'
import { isChatWorkflow } from '@/utils/workflowChatUtils'

const props = defineProps<{
  node: any | null
  readonly?: boolean
  taskId?: string
  /** 当前任务/视图的 Dify 应用模式（如 advanced-chat），据此判断是否为聊天工作流 */
  difyAppMode?: string
  /** 聊天工作流时的全局变量列表，变量赋值节点只能引用此处变量 */
  conversationVariables?: Array<{ id?: string; name: string; value_type?: string; value?: string; description?: string }>
  stepAllowEditNodeIds?: string[]
  stepEditableFieldsByNodeId?: Record<string, string[]>
  stepEditableFields?: Record<string, string[]>
  /** 调试 Tab 内「试一试」按钮点击后，由父组件传入的运行结果（弹窗内原地展示） */
  inlineRunResult?: { output?: string; error?: string } | null
  /** 试一试请求中的 loading 状态 */
  inlineRunLoading?: boolean
}>()

const emit = defineEmits<{ (e: 'run-test', node: any): void }>()

const taskStore = useTaskStore()
const { canEditField } = useWorkflowPermission()

/** 由 difyAppMode 推导是否为聊天工作流 */
const isChatFromMode = computed(() => isChatWorkflow(props.difyAppMode))

const formData = ref<any>({})
const panelContentRef = ref<HTMLElement | null>(null)
/** 配置标签页：基础 / 逻辑·Prompt / 调试 */
const activeTab = ref<string>('basic')
/** 底部折叠区默认折叠（输出变量、本次修改） */
const collapseActiveNames = ref<string[]>([])
/** 传给子配置组件的为同一 reactive 对象，子组件内对 tools 等数组的 push 才能触发视图更新 */
const formDataForConfig = computed(() => formData.value)

const currentType = computed(() => (formData.value.type || formData.value.originalType || '').toLowerCase().replace(/_/g, '-'))
const isLLMNode = computed(() => currentType.value === 'llm')

/** 节点类型展示文案（身份区标签） */
const nodeTypeLabel = computed(() => {
  const raw = props.node?.data?.originalType || props.node?.data?.type || currentType.value || ''
  const t = String(raw).toLowerCase().replace(/_/g, '-')
  const labels: Record<string, string> = {
    start: '开始',
    end: '结束',
    llm: 'LLM',
    agent: 'Agent',
    'knowledge-retrieval': '知识检索',
    'template-transform': '模板转换',
    tool: '工具',
    code: '代码',
    'http-request': 'HTTP 请求',
    'if-else': '条件分支',
    'question-classifier': '问题分类',
    'variable-aggregator': '变量聚合',
    assigner: '变量赋值',
    loop: '循环',
    iteration: '迭代',
    'parameter-extractor': '参数提取',
    'document-extractor': '文档提取',
    'list-operator': '列表操作',
    answer: '回答'
  }
  return labels[t] || raw || '节点'
})

/** 身份区类型色（用于左侧色条/徽章），复用 --node-type-* */
const identityTypeStyle = computed(() => ({
  '--panel-type-color': `var(--node-type-${currentType.value}, var(--node-type-generic))`
}))

/** 悬浮气泡内是否显示实训提示文案 */
const showIdentityHint = computed(() => !!props.node)
const configComponent = computed(() => getConfigComponent(currentType.value))
const currentVariableGroups = computed(() => {
  if (isLLMNode.value) return llmVariableGroups.value
  return promptVariableGroups.value
})

/** 根据边计算能到达 currentId 的所有前置节点 ID（反向 BFS） */
function getPredecessorNodeIds(currentId: string, edges: any[]): Set<string> {
  const pred = new Set<string>()
  let frontier = new Set<string>([currentId])
  const done = new Set<string>()
  const edgeList = edges || []
  while (frontier.size > 0) {
    const next = new Set<string>()
    frontier.forEach(id => {
      done.add(id)
      edgeList.forEach((e: any) => {
        const t = String(e.target ?? '')
        const s = String(e.source ?? '')
        if (t === id && s && !done.has(s)) {
          pred.add(s)
          next.add(s)
        }
      })
    })
    frontier = next
  }
  return pred
}

const sourceNodes = computed(() => {
  const original = taskStore.originalGraph?.nodes || []
  const added = taskStore.addedNodes || []
  const deleted = taskStore.deletedNodes || []
  const all = [...original, ...added].filter((n: any) => !deleted.includes(n.id))
  if (!props.node) return all
  const currentId = props.node.id
  const edges = taskStore.currentEdges || taskStore.originalGraph?.edges || []
  let predecessorIds = getPredecessorNodeIds(currentId, edges)

  // 当前节点在循环内时：还需包含「循环外」的前置节点 + 循环节点本身（其 loop_variables 作为可选变量）
  const loopId = props.node?.parentNode || props.node?.parentId || props.node?.data?.loop_id
  if (loopId) {
    const loopPredecessorIds = getPredecessorNodeIds(loopId, edges)
    const combined = new Set([...predecessorIds, ...loopPredecessorIds, loopId])
    predecessorIds = combined
  }
  // 当前节点在迭代内时：还需包含迭代容器的前置节点，以便配置 iterator_selector / output_selector
  const iterationId = props.node?.data?.iteration_id
  if (iterationId) {
    const iterPredecessorIds = getPredecessorNodeIds(iterationId, edges)
    const combined = new Set([...predecessorIds, ...iterPredecessorIds, iterationId])
    predecessorIds = combined
  }

  const filtered = all.filter((n: any) => n.id !== currentId && predecessorIds.has(String(n.id)))
  // 合并 changedData，使插入变量列表能展示前置节点已新增/修改的变量
  return filtered.map((n: any) => {
    const changes = taskStore.changedData[n.id] || {}
    if (Object.keys(changes).length === 0) return n
    const data = JSON.parse(JSON.stringify(n.data))
    applyChangedDataToData(data, changes)
    return { ...n, data }
  })
})

/** 迭代节点专用：迭代容器内的子节点列表，用于配置 output_selector（收集哪一节点的哪个输出） */
const iterationChildNodes = computed(() => {
  const original = taskStore.originalGraph?.nodes || []
  const added = taskStore.addedNodes || []
  const deleted = taskStore.deletedNodes || []
  const all = [...original, ...added].filter((n: any) => !deleted.includes(n.id))
  if (!props.node) return []
  const type = (props.node?.data?.type || props.node?.data?.originalType || '').toLowerCase().replace(/_/g, '-')
  if (type !== 'iteration') return []
  const iterationId = props.node.id
  const childNodes = all.filter(
    (n: any) => n.parentNode === iterationId || n.parentId === iterationId || n.data?.iteration_id === iterationId
  )
  return childNodes.map((n: any) => {
    const changes = taskStore.changedData[n.id] || {}
    if (Object.keys(changes).length === 0) return n
    const data = JSON.parse(JSON.stringify(n.data))
    applyChangedDataToData(data, changes)
    return { ...n, data }
  })
})

/** 非结束节点的输出变量（仅供参考），结束节点在 EndNodeConfig 里可配置；Start 节点按 difyAppMode 决定是否展示 query/files（不写入 DSL）。 */
const outputVariablesRefList = computed(() =>
  getOutputVariables(currentType.value, formData.value, { difyAppMode: props.difyAppMode })
)

const difyAppModeRef = toRef(() => props.difyAppMode)
const editingNodeRef = toRef(() => props.node)
const conversationVariablesRef = toRef(() => props.conversationVariables)
provide('difyAppMode', difyAppModeRef)
provide('getOutputVariables', getOutputVariables)
provide('editingNode', editingNodeRef)
provide('conversationVariables', conversationVariablesRef)
const { promptVariableGroups } = usePromptVariableGroups(sourceNodes, difyAppModeRef, editingNodeRef)

/** LLM 时若已启用上下文并选择了来源，在变量列表顶部加入「上下文」便于在 Prompt 中引用 */
const llmVariableGroups = computed(() => {
  const base = promptVariableGroups.value
  if (!isLLMNode.value) return base
  const ctx = formData.value?.context
  if (!ctx?.enabled || !Array.isArray(ctx.variable_selector) || ctx.variable_selector.length < 2) return base
  // Dify DSL：prompt 中用 {{#context#}}，由 context.variable_selector 指定实际来源
  return [
    { id: 'context', label: 'context / 上下文', options: [{ label: 'context / 上下文', value: 'context', type: 'String' }] },
    ...base
  ]
})

function normalizePromptItem(item: any): { role: string; text: string; id: string } {
  if (item && typeof item === 'object' && item.role != null) {
    return {
      role: String(item.role),
      text: item.text != null ? String(item.text) : '',
      id: item.id && typeof item.id === 'string' ? item.id : crypto.randomUUID()
    }
  }
  return { role: 'system', text: '', id: crypto.randomUUID() }
}

/** 将 changedData 中记录的路径值合并到 data 对象（path 形如 data.title、data.model.name） */
function applyChangedDataToData(data: Record<string, any>, changedData: Record<string, any>) {
  for (const [path, value] of Object.entries(changedData)) {
    if (!path.startsWith('data.')) continue
    const keys = path.slice(5).split('.') // 'data.model.name' -> ['model','name']
    let current: any = data
    for (let i = 0; i < keys.length - 1; i++) {
      const k = keys[i]
      if (current[k] == null || typeof current[k] !== 'object') current[k] = {}
      current = current[k]
    }
    current[keys[keys.length - 1]] = value
  }
}

watch(
  () => props.node,
  newNode => {
    if (newNode) {
      const raw = JSON.parse(JSON.stringify(newNode.data))
      const changes = taskStore.changedData[newNode.id] || {}
      applyChangedDataToData(raw, changes)
      formData.value = reactive(raw)

      if (isLLMNode.value) {
        const defaultLlm = getDefaultLlmModel()
        if (!formData.value.model) formData.value.model = { ...defaultLlm }
        if (!formData.value.model.name) formData.value.model.name = defaultLlm.name
        if (!formData.value.model.completion_params) formData.value.model.completion_params = { temperature: 0.7 }
        if (isChatFromMode.value && !formData.value.model.mode) formData.value.model.mode = 'chat'
        if (!formData.value.context) formData.value.context = { enabled: false, variable_selector: [] }
        if (!Array.isArray(formData.value.context.variable_selector)) formData.value.context.variable_selector = []
        if (isChatFromMode.value) {
          if (!formData.value.memory) {
            formData.value.memory = {
              window: { size: 50, enabled: false },
              role_prefix: { user: '', assistant: '' },
              query_prompt_template: '{{#sys.query#}}\n\n{{#sys.files#}}'
            }
          }
          if (!formData.value.memory.window) formData.value.memory.window = { size: 50, enabled: false }
          if (!formData.value.memory.role_prefix) formData.value.memory.role_prefix = { user: '', assistant: '' }
          if (formData.value.memory.query_prompt_template === undefined) formData.value.memory.query_prompt_template = '{{#sys.query#}}\n\n{{#sys.files#}}'
        }
        const pt = formData.value.prompt_template
        if (!Array.isArray(pt)) {
          formData.value.prompt_template =
            pt != null && typeof pt === 'object' && pt.role != null ? [normalizePromptItem(pt)] : [{ role: 'system', text: '', id: crypto.randomUUID() }]
        } else {
          formData.value.prompt_template = pt.map(normalizePromptItem)
        }
      }

      if (currentType.value === 'agent') {
        if (!formData.value.agent_parameters) formData.value.agent_parameters = {}
        if (!formData.value.agent_parameters.instruction) formData.value.agent_parameters.instruction = { type: 'constant', value: '' }
        if (!formData.value.agent_parameters.query) formData.value.agent_parameters.query = { type: 'constant', value: '' }
        if (!formData.value.agent_parameters.tools) formData.value.agent_parameters.tools = { type: 'constant', value: [] }
        if (formData.value.agent_parameters.max_iterations?.value == null)
          formData.value.agent_parameters.max_iterations = { type: 'constant', value: 3 }
        let m = formData.value.agent_parameters.model
        if (!m || typeof m.value !== 'object') {
          m = {
            type: 'constant',
            value: getDefaultAgentModelValue()
          }
          formData.value.agent_parameters.model = m
        }
        const v = m.value as any
        if (!v.completion_params) v.completion_params = { temperature: 0.7 }
      }

      if (currentType.value === 'start') {
        if (!formData.value.variables) formData.value.variables = []
      }

      if (currentType.value === 'end') {
        if (!formData.value.outputs) formData.value.outputs = []
        formData.value.outputs.forEach((o: any) => {
          if (!o.value_selector) o.value_selector = ['', '']
        })
      }

      if (currentType.value === 'knowledge-retrieval') {
        if (!Array.isArray(formData.value.query_variable_selector)) formData.value.query_variable_selector = []
        if (!Array.isArray(formData.value.query_attachment_selector)) formData.value.query_attachment_selector = []
        if (!Array.isArray(formData.value.dataset_ids)) formData.value.dataset_ids = []
        if (!formData.value.retrieval_mode) formData.value.retrieval_mode = 'multiple'
        if (!formData.value.multiple_retrieval_config) {
          formData.value.multiple_retrieval_config = {
            top_k: 4,
            reranking_mode: 'reranking_model',
            reranking_model: { provider: 'langgenius/tongyi/tongyi', model: 'gte-rerank' },
            reranking_enable: true
          }
        }
        if (!formData.value.single_retrieval_config) {
          formData.value.single_retrieval_config = {
            top_k: 3,
            score_threshold_enabled: false,
            score_threshold: 0.5
          }
        }
      }

      if (currentType.value === 'assigner') {
        if (!Array.isArray(formData.value.items)) {
          if (Array.isArray(formData.value.variables) && formData.value.variables.length > 0) {
            formData.value.items = formData.value.variables.map((v: any) => ({
              variable_selector: Array.isArray(v?.variable_selector) && v.variable_selector.length >= 2
                ? [String(v.variable_selector[0]), String(v.variable_selector[1])]
                : ['conversation', ''],
              write_mode: v?.write_mode ?? 'over-write',
              input_type: v?.input_type ?? 'constant',
              value: v?.value ?? '',
              operation: v?.operation ?? 'set'
            }))
          } else {
            formData.value.items = [{
              variable_selector: ['conversation', ''],
              write_mode: 'over-write',
              input_type: 'constant',
              value: '',
              operation: 'set'
            }]
          }
        }
        if (formData.value.version !== '2') formData.value.version = '2'
      }

      if (currentType.value === 'parameter-extractor') {
        if (!formData.value.model) formData.value.model = getDefaultLlmModel()
        if (!formData.value.model.name) formData.value.model.name = formData.value.model.name || getDefaultLlmModel().name
        if (!formData.value.model.completion_params) formData.value.model.completion_params = { temperature: 0.7 }
        if (!Array.isArray(formData.value.query)) formData.value.query = []
        if (!Array.isArray(formData.value.parameters)) formData.value.parameters = []
        if (formData.value.instruction == null) formData.value.instruction = ''
        if (!formData.value.reasoning_mode) formData.value.reasoning_mode = 'function_call'
      }

      if (currentType.value === 'document-extractor') {
        if (!Array.isArray(formData.value.variable_selector) || formData.value.variable_selector.length < 2) {
          formData.value.variable_selector = ['', '']
        }
        if (formData.value.is_array_file == null) formData.value.is_array_file = false
        if (!formData.value.extract_mode) formData.value.extract_mode = 'text'
        if (!formData.value.preview_mode) formData.value.preview_mode = 'auto'
      }

      if (currentType.value === 'list-operator') {
        if (!Array.isArray(formData.value.list)) formData.value.list = []
        if (!formData.value.operation) formData.value.operation = 'get'
        if (formData.value.index == null) formData.value.index = 0
      }

      if (currentType.value === 'loop') {
        if (!Array.isArray(formData.value.loop_variables)) formData.value.loop_variables = []
        if (formData.value.loop_count == null) formData.value.loop_count = 10
        if (!Array.isArray(formData.value.break_conditions)) formData.value.break_conditions = []
        if (!formData.value.logical_operator) formData.value.logical_operator = 'and'
        if (!formData.value.error_handle_mode) formData.value.error_handle_mode = 'terminated'
        if (formData.value.start_node_id == null) formData.value.start_node_id = ''
      }

      if (currentType.value === 'iteration') {
        if (!Array.isArray(formData.value.iterator_selector)) formData.value.iterator_selector = ['', '']
        if (!Array.isArray(formData.value.output_selector)) formData.value.output_selector = ['', '']
      }

      if (currentType.value === 'answer') {
        if (formData.value.answer == null) formData.value.answer = ''
      }

      nextTick(() => {
        panelContentRef.value?.scrollTo?.(0, 0)
      })
    } else {
      formData.value = {}
    }
  },
  { immediate: true }
)

const changes = computed(() => {
  if (!props.node) return {}
  return taskStore.changedData[props.node.id] || {}
})

/** 模型相关字段始终可编辑，便于 debug */
const MODEL_EDIT_PATHS = ['data.model', 'data.agent_parameters.model']
function isModelPath(p: string) {
  return MODEL_EDIT_PATHS.some(prefix => p === prefix || p.startsWith(prefix + '.'))
}

function canEdit(path: string) {
  if (props.readonly || !props.node) return false
  if (isModelPath(path)) return true
  const nodeId = props.node.id
  const type = props.node.data.type || props.node.data.originalType
  if (props.stepAllowEditNodeIds?.length) {
    if (!props.stepAllowEditNodeIds.includes(nodeId)) return false
    const byNode = props.stepEditableFieldsByNodeId?.[nodeId]
    if (Array.isArray(byNode) && byNode.length) {
      const normalized = path.startsWith('data.') ? path.slice(5) : path
      return byNode.some(p => {
        const normP = (p && String(p).startsWith('data.')) ? String(p).slice(5) : (p || '')
        return normalized === normP || normalized.startsWith(normP + '.')
      })
    }
    return true
  }
  const baseAllowed = canEditField(nodeId, path, type)
  if (!baseAllowed) return false
  if (!props.stepEditableFields) return true
  const allowed = props.stepEditableFields[type] || []
  return Array.isArray(allowed) && allowed.includes(path)
}

function setNested(obj: Record<string, any>, path: string, value: any) {
  const keys = path.split('.')
  let current: any = obj
  for (let i = 0; i < keys.length - 1; i++) {
    const k = keys[i]
    if (current[k] == null || typeof current[k] !== 'object') current[k] = {}
    current = current[k]
  }
  current[keys[keys.length - 1]] = value
}

function updateField(path: string, value: any) {
  if (props.readonly || !props.node) return
  taskStore.recordChange(props.node.id, path, value)
  if (path.startsWith('data.')) {
    const dataPath = path.slice(5)
    setNested(props.node.data, dataPath, value)
    // 同步更新 formData，使子组件（如变量聚合器）的 props 立即反映最新值，选择变量后能正确刷新
    if (formData.value && typeof formData.value === 'object') {
      setNested(formData.value, dataPath, value)
    }
    if (path === 'data.title') {
      props.node.data.label = value
    }
  }
}
</script>

<style scoped>
.property-panel {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--config-panel-bg);
  min-width: 0;
}

.property-panel--floating .panel-content {
  padding: var(--config-gap-md) var(--config-gap-lg);
}

/* 顶部身份区：节点类型 + 模式 tag + 实训提示 */
.panel-identity {
  flex-shrink: 0;
  padding: var(--config-gap-md) var(--config-gap-lg);
  border-bottom: 1px solid var(--config-panel-border);
  background: var(--config-panel-bg);
}

.panel-identity-row {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
  flex-wrap: wrap;
}

.panel-identity__type-badge {
  font-size: 12px;
  font-weight: 600;
  color: var(--panel-type-color, var(--config-title-color));
  padding: 4px 10px;
  border-radius: 6px;
  background: color-mix(in srgb, var(--panel-type-color, var(--node-type-generic)) 12%, transparent);
  border-left: 3px solid var(--panel-type-color, var(--node-type-generic));
}

.panel-identity__hint {
  margin: var(--config-gap-sm) 0 0;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.4;
}

.panel-content {
  flex: 1;
  padding: var(--config-gap-lg) var(--config-gap-xl);
  overflow-y: auto;
  min-height: 0;
}

.property-panel--floating .panel-content {
  padding: var(--config-gap-md) var(--config-gap-lg);
}

/* 标签页：基础 / 逻辑·Prompt / 调试 */
.config-tabs {
  border: none;
  box-shadow: none;
  --el-tabs-header-height: 40px;
}
.config-tabs :deep(.el-tabs__header) {
  margin: 0 0 var(--config-gap-md);
  border-bottom: 1px solid var(--config-section-border);
  background: transparent;
}
.config-tabs :deep(.el-tabs__nav-wrap) { margin: 0; }
.config-tabs :deep(.el-tabs__item) { font-size: 12px; padding: 0 12px; }
.config-tabs :deep(.el-tabs__item.is-active) { color: var(--el-color-primary); font-weight: 600; }
.config-tabs :deep(.el-tabs__item .el-icon) { margin-right: 4px; vertical-align: middle; }
.config-tabs :deep(.el-tabs__content) { overflow: visible; padding: 0; }
.config-tabs :deep(.el-tabs__panel) { padding: 0; }
.tab-label { display: inline-flex; align-items: center; }
.config-tab-empty {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin: 0;
  padding: var(--config-gap-md) 0;
}
.panel-debug-content { padding-top: 0; }
.panel-debug-content .panel-bottom-collapse { margin-top: var(--config-gap-sm); }

.run-test-inline { margin-bottom: var(--config-gap-md); }
.run-test-inline .el-button { width: 100%; }
.run-test-result {
  margin-top: var(--config-gap-md);
  padding: var(--config-gap-md);
  background: var(--config-section-bg);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
  font-size: 12px;
  max-height: 160px;
  overflow-y: auto;
  white-space: pre-wrap;
  word-break: break-word;
}
.run-test-error { color: var(--el-color-danger); }
.run-test-output { color: var(--config-title-color); line-height: 1.5; }

/* 区块通用 */
.panel-section {
  margin-bottom: var(--config-gap-xl);
  position: relative;
}

.panel-section:last-of-type {
  margin-bottom: 0;
}

.panel-section-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--config-title-color);
  text-transform: uppercase;
  letter-spacing: 0.04em;
  margin-bottom: var(--config-gap-sm);
}

.panel-section--basic {
  padding-top: 0;
}

.panel-section--main {
  padding-top: var(--config-gap-sm);
  border-top: 1px solid var(--config-section-border);
}

.panel-section--main .panel-section-title {
  margin-left: 0;
}

.panel-section-body {
  margin-left: 0;
}

.panel-section--footer {
  margin-top: var(--config-gap-lg);
  padding-top: var(--config-gap-md);
  border-top: 1px solid var(--config-section-border);
}

.config-form :deep(.el-form-item) {
  margin-bottom: var(--config-gap-lg);
}
.config-form :deep(.el-form-item:last-child) {
  margin-bottom: 0;
}
.config-form-item :deep(.el-form-item__label) {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
  padding-bottom: var(--config-gap-xs);
}

.panel-bottom-collapse {
  border-top: none;
  margin-top: 0;
}

.panel-section--footer .panel-bottom-collapse {
  border-top: none;
}
.panel-bottom-collapse :deep(.el-collapse-item__header) {
  font-size: 12px;
  font-weight: 500;
  color: var(--config-tip-color);
  padding-left: 0;
}

.panel-section--footer .panel-bottom-collapse :deep(.el-collapse-item__header) {
  font-size: 12px;
  color: var(--config-tip-color);
}
.panel-bottom-collapse :deep(.el-collapse-item__wrap) {
  border-bottom: none;
}
.panel-bottom-collapse :deep(.el-collapse-item__content) {
  padding: var(--config-gap-sm) 0 var(--config-gap-md) 0;
}

.output-vars-title {
  margin: 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
  display: inline-flex;
  align-items: center;
  gap: var(--config-gap-sm);
}
.output-vars-title .el-icon {
  font-size: 14px;
  color: var(--config-label-color);
}
.output-vars-title .ref-tip {
  font-weight: 400;
  font-style: normal;
  color: var(--config-tip-color);
  font-size: var(--config-tip-size);
}

.output-vars-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}

.output-var-item {
  display: flex;
  align-items: center;
  gap: var(--config-gap-md);
  padding: var(--config-gap-sm) var(--config-gap-md);
  background: var(--config-section-bg);
  border-radius: var(--config-section-radius);
  font-size: 13px;
  border: 1px solid var(--config-section-border);
}

.var-name {
  font-family: ui-monospace, 'SF Mono', monospace;
  color: var(--config-title-color);
}

.var-type {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
}

.changes-summary {
  margin-top: var(--config-gap-lg);
  padding: var(--config-gap-md) var(--config-gap-lg);
  background: var(--config-section-bg);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
}

.changes-summary-title {
  margin: 0 0 var(--config-gap-sm) 0;
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
  display: inline-flex;
  align-items: center;
  gap: var(--config-gap-sm);
}
.changes-summary-title .el-icon {
  font-size: 14px;
  color: var(--config-label-color);
}

.changes-list {
  margin: 0;
  padding-left: 18px;
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  line-height: 1.6;
}

.empty-panel {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: var(--config-gap-xl);
  text-align: center;
  background: var(--config-panel-bg);
}

.empty-panel-icon {
  font-size: 40px;
  color: var(--config-section-border);
  margin-bottom: var(--config-gap-md);
}

.empty-panel-text {
  margin: 0;
  font-size: 14px;
  color: var(--config-tip-color);
}

@media (max-width: 768px) {
  .panel-identity,
  .panel-content {
    padding-left: var(--config-gap-md);
    padding-right: var(--config-gap-md);
  }
}
</style>
