<template>
  <div class="property-panel" v-if="node">
    <div class="panel-header">
      <h3>属性配置</h3>
      <el-tag size="small">{{ node.data.originalType || node.data.type }}</el-tag>
    </div>

    <div class="panel-content">
      <el-form label-position="top">
        <el-form-item label="节点名称">
          <el-input
            v-model="formData.title"
            :disabled="!canEdit('data.title')"
            placeholder="节点名称"
            @change="(val: any) => updateField('data.title', val)"
          />
        </el-form-item>

        <LLMNodeConfig
          v-if="isLLMNode"
          :form-data="formDataForConfig"
          :update-field="updateField"
          :can-edit="canEdit"
          :variable-groups="llmVariableGroups"
        />
        <AgentNodeConfig
          v-if="isAgentNode"
          :form-data="formDataForConfig"
          :update-field="updateField"
          :can-edit="canEdit"
          :variable-groups="promptVariableGroups"
        />
        <StartNodeConfig
          v-if="isStartNode"
          :form-data="formDataForConfig"
          :update-field="updateField"
          :can-edit="canEdit"
        />
        <EndNodeConfig
          v-if="isEndNode"
          :form-data="formDataForConfig"
          :update-field="updateField"
          :can-edit="canEdit"
          :source-nodes="sourceNodes"
        />
        <KnowledgeRetrievalNodeConfig
          v-if="isKnowledgeRetrievalNode"
          :form-data="formDataForConfig"
          :update-field="updateField"
          :can-edit="canEdit"
          :task-id="taskId"
        />
        <TemplateTransformNodeConfig
          v-if="isTemplateTransformNode"
          :form-data="formDataForConfig"
          :update-field="updateField"
          :can-edit="canEdit"
          :source-nodes="sourceNodes"
        />

        <!-- 非结束节点：底部输出变量仅供参考（结束节点在 EndNodeConfig 里可配置） -->
        <div v-if="outputVariablesRefList.length > 0" class="output-vars-ref">
          <h4>输出变量 <span class="ref-tip">（仅供参考）</span></h4>
          <div class="output-vars-list">
            <div v-for="(item, i) in outputVariablesRefList" :key="i" class="output-var-item">
              <span class="var-name">{{ item.name }}</span>
              <span v-if="item.type" class="var-type">{{ item.type }}</span>
            </div>
          </div>
        </div>

        <div v-if="!readonly && Object.keys(changes).length > 0" class="changes-summary">
          <h4>本次修改:</h4>
          <ul>
            <li v-for="(val, key) in changes" :key="key">{{ key }}: {{ val }}</li>
          </ul>
        </div>
      </el-form>
    </div>
  </div>
  <div v-else class="empty-panel">
    请选择一个节点
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, watch, computed } from 'vue'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import { usePromptVariableGroups } from './composables/usePromptVariableGroups'
import LLMNodeConfig from './configs/LLMNodeConfig.vue'
import AgentNodeConfig from './configs/AgentNodeConfig.vue'
import StartNodeConfig from './configs/StartNodeConfig.vue'
import EndNodeConfig from './configs/EndNodeConfig.vue'
import KnowledgeRetrievalNodeConfig from './configs/KnowledgeRetrievalNodeConfig.vue'
import TemplateTransformNodeConfig from './configs/TemplateTransformNodeConfig.vue'
import { getDefaultLlmModel, getDefaultAgentModelValue } from '@/config/defaultModel'

const props = defineProps<{
  node: any | null
  readonly?: boolean
  taskId?: string
  stepAllowEditNodeIds?: string[]
  stepEditableFieldsByNodeId?: Record<string, string[]>
  stepEditableFields?: Record<string, string[]>
}>()

const taskStore = useTaskStore()
const { canEditField } = useWorkflowPermission()

const formData = ref<any>({})
/** 传给子配置组件的为同一 reactive 对象，子组件内对 tools 等数组的 push 才能触发视图更新 */
const formDataForConfig = computed(() => formData.value)

const isLLMNode = computed(() => {
  const type = formData.value.type || formData.value.originalType
  return type === 'llm'
})
const isStartNode = computed(() => {
  const type = formData.value.type || formData.value.originalType
  return type === 'start'
})
const isEndNode = computed(() => {
  const type = formData.value.type || formData.value.originalType
  return type === 'end'
})
const isAgentNode = computed(() => {
  const type = formData.value.type || formData.value.originalType
  return type === 'agent'
})
const isKnowledgeRetrievalNode = computed(() => {
  const type = formData.value.type || formData.value.originalType
  return type === 'knowledge-retrieval'
})
const isTemplateTransformNode = computed(() => {
  const type = formData.value.type || formData.value.originalType
  return type === 'template-transform'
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
  const predecessorIds = getPredecessorNodeIds(currentId, edges)
  return all.filter((n: any) => n.id !== currentId && predecessorIds.has(String(n.id)))
})

/** 非结束节点的输出变量（仅供参考、写死），结束节点在 EndNodeConfig 里可配置 */
const outputVariablesRefList = computed(() => {
  const type = formData.value.type || formData.value.originalType
  if (type === 'end') return []
  if (type === 'start') {
    const vars = formData.value.variables
    if (!Array.isArray(vars) || vars.length === 0) return [{ name: 'query', type: 'String' }]
    return vars.map((v: any) => ({ name: v.variable || v.label || '—', type: v.type || 'String' }))
  }
  const refMap: Record<string, { name: string; type: string }[]> = {
    llm: [{ name: 'text', type: 'String' }],
    agent: [{ name: 'text', type: 'String' }],
    'knowledge-retrieval': [{ name: 'result', type: 'Array' }],
    'template-transform': [{ name: 'output', type: 'String' }],
    'if-else': [{ name: 'branch', type: 'String' }],
    code: [{ name: 'result', type: 'Any' }],
    'http-request': [{ name: 'body', type: 'Any' }, { name: 'status_code', type: 'Number' }]
  }
  return refMap[type] || []
})

const { promptVariableGroups } = usePromptVariableGroups(sourceNodes)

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

watch(
  () => props.node,
  newNode => {
    if (newNode) {
      formData.value = reactive(JSON.parse(JSON.stringify(newNode.data)))

      if (isLLMNode.value) {
        const defaultLlm = getDefaultLlmModel()
        if (!formData.value.model) formData.value.model = { ...defaultLlm }
        if (!formData.value.model.name) formData.value.model.name = defaultLlm.name
        if (!formData.value.model.completion_params) formData.value.model.completion_params = { temperature: 0.7 }
        if (!formData.value.context) formData.value.context = { enabled: false, variable_selector: [] }
        if (!Array.isArray(formData.value.context.variable_selector)) formData.value.context.variable_selector = []
        const pt = formData.value.prompt_template
        if (!Array.isArray(pt)) {
          formData.value.prompt_template =
            pt != null && typeof pt === 'object' && pt.role != null ? [normalizePromptItem(pt)] : [{ role: 'system', text: '', id: crypto.randomUUID() }]
        } else {
          formData.value.prompt_template = pt.map(normalizePromptItem)
        }
      }

      if (isAgentNode.value) {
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

      if (isStartNode.value) {
        if (!formData.value.variables) formData.value.variables = []
      }

      if (isEndNode.value) {
        if (!formData.value.outputs) formData.value.outputs = []
        formData.value.outputs.forEach((o: any) => {
          if (!o.value_selector) o.value_selector = ['', '']
        })
      }

      if (isKnowledgeRetrievalNode.value) {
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

function canEdit(path: string) {
  if (props.readonly || !props.node) return false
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

function updateField(path: string, value: any) {
  if (props.readonly || !props.node) return
  taskStore.recordChange(props.node.id, path, value)
  if (path === 'data.title') {
    props.node.data.label = value
    props.node.data.title = value
  }
}
</script>

<style scoped>
.property-panel {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: white;
}
.panel-header {
  padding: 16px;
  border-bottom: 1px solid #f1f5f9;
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.panel-content {
  flex: 1;
  padding: 16px;
  overflow-y: auto;
}
.output-vars-ref {
  margin-top: 16px;
  padding-top: 12px;
  border-top: 1px solid #e2e8f0;
}
.output-vars-ref h4 {
  margin: 0 0 8px 0;
  font-size: 14px;
  font-weight: 600;
  color: #606266;
}
.output-vars-ref .ref-tip {
  font-weight: 400;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.output-vars-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.output-vars-ref .output-var-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  background: #f8fafc;
  border-radius: 6px;
  font-size: 13px;
}
.output-vars-ref .var-name {
  font-family: ui-monospace, monospace;
  color: #334155;
}
.output-vars-ref .var-type {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.changes-summary {
  margin-top: 12px;
  padding: 10px;
  background: #f8fafc;
  border-radius: 6px;
  font-size: 12px;
}
.changes-summary h4 {
  margin: 0 0 6px 0;
  font-size: 13px;
}
.changes-summary ul {
  margin: 0;
  padding-left: 18px;
}
.empty-panel {
  padding: 24px;
  text-align: center;
  color: var(--el-text-color-placeholder);
  font-size: 14px;
}
</style>
