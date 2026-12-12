<template>
  <div class="property-panel property-panel--floating" v-if="node">
    <header class="panel-identity" :style="identityTypeStyle">
      <el-icon class="panel-node-icon"><component :is="getIcon(currentType)" /></el-icon>
      <div class="panel-node-heading">
        <h3>{{ formData.title || nodeTypeLabel }}</h3>
        <span v-if="formData.title && formData.title !== nodeTypeLabel">{{ nodeTypeLabel }}</span>
      </div>
    </header>

    <div ref="panelContentRef" class="panel-content">
      <el-tabs v-model="activeTab" class="config-tabs" :class="{ 'config-tabs--dataset': showDatasetTab }">
        <el-tab-pane v-if="showDatasetTab" name="dataset" class="config-tab-pane">
          <template #label>
            <span class="tab-label"><el-icon><Document /></el-icon>资料集</span>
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
                :environment-variables="environmentVariables"
                :conversation-variables="conversationVariables"
                config-section="dataset"
              />
            </div>
          </el-form>
        </el-tab-pane>
        <el-tab-pane name="logic" class="config-tab-pane">
          <template #label>
            <span class="tab-label"><el-icon><EditPen /></el-icon> 参数配置</span>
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
                :environment-variables="environmentVariables"
                :conversation-variables="conversationVariables"
                :config-section="showDatasetTab ? 'settings' : 'all'"
              />
            </div>
          </el-form>
          <p v-else class="config-tab-empty">该节点没有可配置参数</p>
        </el-tab-pane>
        <el-tab-pane name="basic" class="config-tab-pane">
          <template #label>
            <span class="tab-label"><el-icon><Setting /></el-icon>基础信息</span>
          </template>
          <el-form label-position="top" class="config-form">
            <el-form-item label="节点名称" class="config-form-item">
              <el-input
                v-model="formData.title"
                :disabled="!canEdit('data.title')"
                placeholder="节点名称"
                size="default"
                clearable
                @input="(val: string) => syncNodeTitle(val)"
                @change="(val: any) => updateField('data.title', val)"
              />
            </el-form-item>
            <div v-if="outputVariablesRefList.length > 0" class="output-vars-section">
              <div class="output-vars-title">
                <el-icon><Document /></el-icon>
                <span>输出变量</span>
              </div>
              <div class="output-vars-list">
                <div v-for="(item, i) in outputVariablesRefList" :key="i" class="output-var-item">
                  <span class="var-name">{{ item.name }}</span>
                  <span v-if="item.type" class="var-type">{{ item.type }}</span>
                </div>
              </div>
            </div>
            <el-collapse v-model="collapseActiveNames" class="panel-bottom-collapse panel-bottom-collapse--basic">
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
          </el-form>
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
import { Document, EditPen, Select, Setting } from '@element-plus/icons-vue'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/components/workflow/composables/useWorkflowPermission'
import { usePromptVariableGroups } from './composables/usePromptVariableGroups'
import { getConfigComponent, getIcon, getNodeColor, getNodeTypeLabel, getOutputVariables, normalizeNodeFormData } from './nodes'
import { isChatWorkflow } from '@/utils/workflowChatUtils'
import { applyChangedData, deepClone, getActiveWorkflowNodes, getPredecessorNodeIds, setByPath } from '@/utils/workflowGraph'

const props = defineProps<{
  node: any | null
  readonly?: boolean
  taskId?: string
  /** 当前任务/视图的 Dify 应用模式（如 advanced-chat），据此判断是否为聊天工作流 */
  difyAppMode?: string
  /** 普通 workflow 与聊天工作流均可引用的 Dify environment_variables */
  environmentVariables?: Array<{ id?: string; name: string; value_type?: string; value?: unknown; description?: string }>
  /** 聊天工作流时的全局变量列表，变量赋值节点只能引用此处变量 */
  conversationVariables?: Array<{ id?: string; name: string; value_type?: string; value?: unknown; description?: string }>
  stepAllowEditNodeIds?: string[]
  stepEditableFieldsByNodeId?: Record<string, string[]>
  stepEditableFields?: Record<string, string[]>
}>()

const taskStore = useTaskStore()
const { canEditField } = useWorkflowPermission()

/** 由 difyAppMode 推导是否为聊天工作流 */
const isChatFromMode = computed(() => isChatWorkflow(props.difyAppMode))

const formData = ref<any>({})
const panelContentRef = ref<HTMLElement | null>(null)
/** 配置标签页：基础 / 逻辑·Prompt */
const activeTab = ref<string>('logic')
/** 底部折叠区默认折叠（本次修改） */
const collapseActiveNames = ref<string[]>([])
/** 传给子配置组件的为同一 reactive 对象，子组件内对 tools 等数组的 push 才能触发视图更新 */
const formDataForConfig = computed(() => formData.value)

const currentType = computed(() => (formData.value.type || formData.value.originalType || '').toLowerCase().replace(/_/g, '-'))
const isLLMNode = computed(() => currentType.value === 'llm')
const showDatasetTab = computed(() => currentType.value === 'knowledge-retrieval')

/** 节点类型展示文案（身份区标签） */
const nodeTypeLabel = computed(() => {
  const raw = props.node?.data?.originalType || props.node?.data?.type || currentType.value || ''
  const t = String(raw).toLowerCase().replace(/_/g, '-')
  return getNodeTypeLabel(t) || raw || '节点'
})

/** 身份区类型色（用于左侧色条/徽章），复用 --node-type-* */
const identityTypeStyle = computed(() => ({
  '--panel-type-color': getNodeColor(currentType.value)
}))

const configComponent = computed(() => getConfigComponent(currentType.value))
const currentVariableGroups = computed(() => {
  if (isLLMNode.value) return llmVariableGroups.value
  return promptVariableGroups.value
})

const sourceNodes = computed(() => {
  const all = getActiveWorkflowNodes(taskStore.originalGraph?.nodes || [], taskStore.addedNodes || [], taskStore.deletedNodes || [])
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
    const data = deepClone(n.data)
    applyChangedData(data, changes)
    return { ...n, data }
  })
})

/** 迭代节点专用：迭代容器内的子节点列表，用于配置 output_selector（收集哪一节点的哪个输出） */
const iterationChildNodes = computed(() => {
  const all = getActiveWorkflowNodes(taskStore.originalGraph?.nodes || [], taskStore.addedNodes || [], taskStore.deletedNodes || [])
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
    const data = deepClone(n.data)
    applyChangedData(data, changes)
    return { ...n, data }
  })
})

/** 非结束节点的输出变量（仅供参考），结束节点在 EndNodeConfig 里可配置；Start 节点按 difyAppMode 决定是否展示 query/files（不写入 DSL）。 */
const outputVariablesRefList = computed(() =>
  getOutputVariables(currentType.value, formData.value, { difyAppMode: props.difyAppMode })
)

const difyAppModeRef = toRef(() => props.difyAppMode)
const editingNodeRef = toRef(() => props.node)
const environmentVariablesRef = toRef(() => props.environmentVariables)
const conversationVariablesRef = toRef(() => props.conversationVariables)
provide('difyAppMode', difyAppModeRef)
provide('getOutputVariables', getOutputVariables)
provide('editingNode', editingNodeRef)
provide('environmentVariables', environmentVariablesRef)
provide('conversationVariables', conversationVariablesRef)
const { promptVariableGroups } = usePromptVariableGroups(
  sourceNodes,
  difyAppModeRef,
  editingNodeRef,
  environmentVariablesRef,
  conversationVariablesRef
)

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

watch(
  () => props.node,
  newNode => {
    if (newNode) {
      const raw = deepClone(newNode.data)
      const changes = taskStore.changedData[newNode.id] || {}
      applyChangedData(raw, changes)
      formData.value = reactive(raw)

      normalizeNodeFormData(currentType.value, formData.value, { isChatWorkflow: isChatFromMode.value })

      nextTick(() => {
        panelContentRef.value?.scrollTo?.(0, 0)
      })
    } else {
      formData.value = {}
    }
  },
  { immediate: true }
)

// 切换到非知识检索节点时，避免属性面板停留在不可见的 Dataset 标签页。
watch(currentType, (type) => {
  if (activeTab.value === 'dataset' && type !== 'knowledge-retrieval') {
    activeTab.value = 'logic'
  }
})

const changes = computed(() => {
  if (!props.node) return {}
  return taskStore.changedData[props.node.id] || {}
})

/** 模型相关字段始终可编辑，便于 debug */
const MODEL_EDIT_PATHS = ['data.model', 'data.agent_parameters.model']
function isModelPath(p: string) {
  return MODEL_EDIT_PATHS.some(prefix => p === prefix || p.startsWith(prefix + '.'))
}

/** 节点名称始终允许学生自由定义，不参与锁定 */
function isNodeTitlePath(p: string) {
  return p === 'data.title' || p.startsWith('data.title.')
}

function canEdit(path: string) {
  if (props.readonly || !props.node) return false
  if (isNodeTitlePath(path)) return true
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

/** 输入时实时同步节点名称到画布（node.data.title / label），名称在节点上一直可见 */
function syncNodeTitle(val: string) {
  if (props.readonly || !props.node) return
  const v = val ?? ''
  props.node.data.title = v
  props.node.data.label = v
  taskStore.recordChange(props.node.id, 'data.title', v)
  if (formData.value && typeof formData.value === 'object') {
    formData.value.title = v
  }
}

function updateField(path: string, value: any) {
  if (props.readonly || !props.node) return
  taskStore.recordChange(props.node.id, path, value)
  if (path.startsWith('data.')) {
    const dataPath = path.slice(5)
    setByPath(props.node.data, dataPath, value)
    // 同步更新 formData，使子组件（如变量聚合器）的 props 立即反映最新值，选择变量后能正确刷新
    if (formData.value && typeof formData.value === 'object') {
      setByPath(formData.value, dataPath, value)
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
  background: var(--student-surface);
  --config-section-bg: var(--student-surface);
  --config-section-border: var(--student-border);
  --config-title-color: var(--student-text);
  --config-tip-color: var(--student-muted);
  --config-label-color: var(--student-text);
  --el-color-primary: var(--student-accent);
  --el-border-radius-base: 7px;
  min-width: 0;
}

.panel-identity {
  display: flex; align-items: center; gap: 12px;
  padding: 16px 18px 10px; background: var(--student-surface);
}
.panel-node-icon {
  width: 40px; height: 40px; flex: none; font-size: 21px; border-radius: 11px;
  color: color-mix(in srgb, var(--panel-type-color) 72%, var(--student-text));
  background: color-mix(in srgb, var(--panel-type-color) 13%, var(--student-surface));
}
.panel-node-heading { min-width: 0; }
.panel-node-heading h3 { margin: 0; color: var(--student-text); font-size: 17px; line-height: 1.4; overflow-wrap: anywhere; }
.panel-node-heading span { font-size: 12px; color: var(--student-muted); }

.panel-content {
  flex: 1;
  padding: var(--config-gap-lg) var(--config-gap-xl);
  overflow-y: auto;
  min-height: 0;
}

.property-panel--floating .panel-content {
  padding: 0 18px 18px;
}

/* 标签页：基础 / 逻辑·Prompt / 调试 */
.config-tabs {
  border: none;
  box-shadow: none;
  --el-tabs-header-height: 42px;
  --el-color-primary: var(--student-accent);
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
.config-tabs--dataset :deep(.el-tabs__nav-wrap) {
  padding: 0;
}
.config-tabs--dataset :deep(.el-tabs__nav-prev),
.config-tabs--dataset :deep(.el-tabs__nav-next) {
  display: none;
}
.config-tabs--dataset :deep(.el-tabs__nav-scroll) {
  overflow: hidden;
}
.config-tabs--dataset :deep(.el-tabs__nav) {
  width: 100%;
  display: flex;
  transform: none !important;
}
.config-tabs--dataset :deep(.el-tabs__item) {
  flex: 1 1 0;
  min-width: 0;
  justify-content: center;
  padding: 0 8px;
}
.config-tabs--dataset :deep(.tab-label) {
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}
.config-tab-empty {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin: 0;
  padding: var(--config-gap-md) 0;
}
.panel-bottom-collapse--basic { margin-top: var(--config-gap-sm); }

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
  min-width: 0;
  max-width: 100%;
  overflow-x: hidden;
}

/* 历史节点表单采用独立模板，这里只统一一级分区、控件和提示的阅读节奏。 */
.panel-section-body :deep(:is(.section, .context-section, .memory-section, .prompt-section, .model-select-and-config)) {
  padding-block: 12px;
  margin-block: 0;
}
.panel-section-body :deep(:is(.section, .context-section, .memory-section, .prompt-section, .model-select-and-config) + :is(.section, .context-section, .memory-section, .prompt-section)) {
  border-top: 1px solid var(--student-border);
}
.panel-section-body :deep(h4) { color: var(--student-text); font-size: 14px; line-height: 1.5; }
.panel-section-body :deep(:is(.form-tip, .section-tip, .config-section__tip)) { color: var(--student-muted); line-height: 1.6; }
.panel-section-body :deep(.el-textarea__inner) { padding: 9px 11px; line-height: 1.6; }
.panel-section-body :deep(.el-form-item__label) { font-weight: 600; }
.panel-section-body :deep(.prompt-message-item) { border-radius: 9px; border-color: var(--student-border); }

/* 节点配置共享尺寸约束，避免第三方表单控件撑破悬浮面板。 */
.panel-section-body :deep(*) {
  box-sizing: border-box;
}

.panel-section-body :deep(> *),
.panel-section-body :deep(.el-form),
.panel-section-body :deep(.el-form-item),
.panel-section-body :deep(.el-form-item__content) {
  min-width: 0;
  max-width: 100%;
}

.panel-section-body :deep(.el-form-item__content) {
  width: 100%;
}

.panel-section-body :deep(.el-input),
.panel-section-body :deep(.el-select),
.panel-section-body :deep(.el-input-number),
.panel-section-body :deep(.el-textarea),
.panel-section-body :deep(.variable-input-wrapper) {
  width: 100%;
  max-width: 100%;
}

.panel-section-body :deep(.el-input__wrapper),
.panel-section-body :deep(.el-select__wrapper),
.panel-section-body :deep(.el-input-number .el-input__wrapper),
.panel-section-body :deep(.variable-input-wrapper) {
  min-height: var(--config-control-height);
}

.panel-section-body :deep(.el-input__inner),
.panel-section-body :deep(.el-select__selected-item),
.panel-section-body :deep(.variable-input-wrapper) {
  font-size: 12px;
}

.panel-section-body :deep(.el-input-group__prepend),
.panel-section-body :deep(.el-input-group__append) {
  padding: 0 var(--config-gap-sm);
  font-size: var(--config-label-size);
}

.panel-section-body :deep(.el-button.is-link) {
  min-height: var(--config-action-height);
  padding: 0 var(--config-gap-sm);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--config-gap-xs);
  white-space: nowrap;
}

.panel-section-body :deep(.el-button.is-link .el-icon) {
  margin-right: 0;
}

.panel-section-body :deep(.el-radio-group),
.panel-section-body :deep(.el-checkbox-group) {
  display: flex;
  flex-wrap: wrap;
  gap: var(--config-gap-xs) var(--config-gap-md);
}

.panel-section-body :deep(.el-radio),
.panel-section-body :deep(.el-checkbox) {
  margin-right: 0;
}

.panel-section-body :deep(.el-slider) {
  min-width: 0;
}

.panel-section-body :deep(pre),
.panel-section-body :deep(code) {
  max-width: 100%;
  overflow-wrap: anywhere;
}

.panel-section-body :deep(.section-header),
.panel-section-body :deep(.section-head),
.panel-section-body :deep(.section-header-row),
.panel-section-body :deep(.parallel-nums-row),
.panel-section-body :deep(.selector-with-type) {
  min-width: 0;
  gap: var(--config-gap-sm);
  flex-wrap: wrap;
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
.config-form :deep(.el-form-item__label) {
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

.output-vars-section {
  margin-bottom: var(--config-gap-md);
}
.output-vars-section .output-vars-title {
  margin-bottom: var(--config-gap-sm);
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
  gap: 0;
  border: 1px solid var(--student-border);
  border-radius: 8px;
  overflow: hidden;
}

.output-var-item {
  display: flex;
  align-items: center;
  gap: var(--config-gap-md);
  padding: var(--config-gap-sm) var(--config-gap-md);
  background: var(--config-section-bg);
  font-size: 13px;
}
.output-var-item + .output-var-item {
  border-top: 1px solid var(--student-border);
}

.var-name {
  font-family: ui-monospace, 'SF Mono', monospace;
  color: var(--config-title-color);
}

.var-type {
  margin-left: auto;
  font-family: ui-monospace, monospace;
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
