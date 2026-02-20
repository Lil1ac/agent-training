<template>
  <div class="property-panel" v-if="node">
    <div class="panel-header">
      <h3>属性配置</h3>
      <el-tag size="small">{{ node.data.originalType || node.data.type }}</el-tag>
    </div>
    
    <div class="panel-content">
      <el-form label-position="top">
        <!-- 标题 (始终可见) -->
        <el-form-item label="节点名称">
          <el-input 
            v-model="formData.title" 
            :disabled="!canEdit('data.title')"
            @change="(val: any) => updateField('data.title', val)"
          />
        </el-form-item>

        <!-- LLM 节点配置 -->
        <template v-if="isLLMNode">
           <el-form-item label="模型 (Model)">
             <el-input 
               v-if="formData.model"
               v-model="formData.model.name"
               :disabled="!canEdit('data.model.name')"
               @change="(val: any) => updateField('data.model.name', val)"
             >
                <template #append v-if="!canEdit('data.model.name')"><el-icon><Lock /></el-icon></template>
             </el-input>
             <div v-else class="text-gray-400 text-xs">模型数据缺失</div>
           </el-form-item>

           <el-form-item label="温度 (Temperature)">
             <div class="slider-container" v-if="formData.model && formData.model.completion_params">
                <el-slider 
                    v-model="formData.model.completion_params.temperature"
                    :min="0" :max="1" :step="0.1"
                    :disabled="!canEdit('data.model.completion_params.temperature')"
                    @change="(val: any) => updateField('data.model.completion_params.temperature', val)"
                />
                <span class="slider-value">{{ formData.model.completion_params.temperature }}</span>
             </div>
           </el-form-item>

           <div class="prompt-section">
             <div class="section-header">
               <h4>上下文 (Prompt)</h4>
               <el-button link type="primary" size="small" @click="addPromptMessage" :disabled="!canAddPromptMessage">
                 <el-icon><Plus /></el-icon> 添加消息
               </el-button>
             </div>
             <div class="form-tip" v-pre>支持变量引用，例如: {{#节点ID.变量名#}}</div>
             <div v-for="(msg, idx) in (formData.prompt_template || [])" :key="msg.id || idx" class="prompt-message-item">
               <div class="prompt-message-header">
                 <el-select
                   v-model="msg.role"
                   size="small"
                   placeholder="角色"
                   style="width: 120px"
                   :disabled="!canAddPromptMessage"
                   @change="updatePromptTemplate"
                 >
                   <el-option label="SYSTEM" value="system" />
                   <el-option label="USER" value="user" />
                   <el-option label="ASSISTANT" value="assistant" />
                 </el-select>
                 <div class="prompt-message-actions">
                   <el-popover
                     v-model:visible="variablePopoverVisibleByIndex[Number(idx)]"
                     placement="bottom-start"
                     :width="300"
                     trigger="click"
                     popper-class="prompt-variable-popover"
                   >
                     <template #reference>
                       <span class="insert-var-trigger">
                         <el-button link type="primary" size="small" class="btn-insert-var" @click="openVariablePopover(Number(idx))" :disabled="!canEditPromptRole(msg.role)">
                           <el-icon><Operation /></el-icon> 插入变量
                         </el-button>
                       </span>
                     </template>
                     <div class="prompt-variable-content">
                       <div class="prompt-var-search">
                         <el-input v-model="promptVarSearchText" placeholder="搜索变量" size="small" clearable>
                           <template #prefix><el-icon><Search /></el-icon></template>
                         </el-input>
                       </div>
                       <div class="prompt-var-list">
                         <template v-for="group in filteredPromptVariableGroups" :key="group.id">
                           <div class="prompt-var-group-title">{{ group.label }}</div>
                           <div
                             v-for="opt in group.options"
                             :key="opt.value"
                             class="prompt-var-option"
                             @click="insertPromptVariable(group.id, opt.value)"
                           >
                             <span class="prompt-var-name">{{ opt.label }}</span>
                             <span class="prompt-var-type">{{ opt.type }}</span>
                           </div>
                         </template>
                         <div v-if="filteredPromptVariableGroups.length === 0" class="prompt-var-empty">无匹配变量</div>
                       </div>
                     </div>
                   </el-popover>
                   <el-button link type="primary" size="small" @click="copyPromptMessage(Number(idx))" :disabled="!canEditPromptRole(msg.role)">
                     <el-icon><CopyDocument /></el-icon>
                   </el-button>
                   <el-button link type="danger" size="small" @click="removePromptMessage(Number(idx))" :disabled="!canAddPromptMessage">
                     <el-icon><Delete /></el-icon>
                   </el-button>
                 </div>
               </div>
               <el-input
                 v-model="msg.text"
                 type="textarea"
                 :rows="4"
                 :placeholder="`${msg.role === 'system' ? '系统' : msg.role === 'user' ? '用户' : '助手'}消息内容... 支持 {{#节点ID.变量#}}`"
                 :disabled="!canEditPromptRole(msg.role)"
                 @input="updatePromptTemplate"
               />
             </div>
             <div v-if="!(formData.prompt_template?.length)" class="empty-tip">暂无消息，点击「添加消息」添加 SYSTEM / USER / ASSISTANT</div>
           </div>
        </template>
        
        <!-- Start 节点配置 -->
        <template v-if="isStartNode">
            <div class="variables-section">
                <div class="section-header">
                    <h4>输入变量</h4>
                    <el-button link type="primary" size="small" @click="addVariable" :disabled="!canEdit('data.variables')">
                        <el-icon><Plus /></el-icon> 添加
                    </el-button>
                </div>
                <div v-for="(variable, index) in formData.variables" :key="index" class="variable-item">
                    <div class="variable-row">
                        <el-input v-model="variable.variable" size="small" placeholder="Key" @change="updateVariables" :disabled="!canEdit('data.variables')">
                            <template #prepend>Key</template>
                        </el-input>
                        <el-button link type="danger" size="small" @click="removeVariable(index as number)" :disabled="!canEdit('data.variables')">
                            <el-icon><Delete /></el-icon>
                        </el-button>
                    </div>
                    <div class="variable-row mt-1">
                        <el-input v-model="variable.label" size="small" placeholder="Label" @change="updateVariables" :disabled="!canEdit('data.variables')">
                            <template #prepend>Label</template>
                        </el-input>
                    </div>
                </div>
                <div v-if="!formData.variables || formData.variables.length === 0" class="empty-tip">
                    暂无变量，请添加
                </div>
            </div>
        </template>

        <!-- End 节点配置 -->
        <template v-if="isEndNode">
            <div class="outputs-section">
                <div class="section-header">
                    <h4>输出变量</h4>
                    <el-button link type="primary" size="small" @click="addOutput" :disabled="!canEdit('data.outputs')">
                        <el-icon><Plus /></el-icon> 添加
                    </el-button>
                </div>
                <div v-for="(output, index) in formData.outputs" :key="index" class="variable-item">
                    <div class="variable-row">
                        <el-input v-model="output.variable" size="small" placeholder="输出变量名 (例如 result)" @change="updateOutputs" :disabled="!canEdit('data.outputs')">
                            <template #prepend>Key</template>
                        </el-input>
                        <el-button link type="danger" size="small" @click="removeOutput(index as number)" :disabled="!canEdit('data.outputs')">
                            <el-icon><Delete /></el-icon>
                        </el-button>
                    </div>
                    <div class="variable-row mt-1">
                        <VariableSelector
                            v-model="output.value_selector"
                            :source-nodes="sourceNodes"
                            @change="updateOutputs"
                            style="flex: 1"
                        />
                    </div>
                </div>
                <div v-if="!formData.outputs || formData.outputs.length === 0" class="empty-tip">
                    暂无输出，请添加
                </div>
            </div>
        </template>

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
import { Lock, Plus, Delete, CopyDocument, Operation, Search } from '@element-plus/icons-vue'
import { useTaskStore } from '@/stores/taskStore'
import { useWorkflowPermission } from '@/composables/useWorkflowPermission'
import VariableSelector from './VariableSelector.vue'

const props = defineProps<{
  node: any | null
  /** 只读展示（如答案图/实时进度图点选节点），不编辑、不写 Store */
  readonly?: boolean
  /** 本步可编辑的节点 ID 列表（STANDARD 按 ID） */
  stepAllowEditNodeIds?: string[]
  /** 按 nodeId 的可编辑字段路径（STANDARD 按 ID） */
  stepEditableFieldsByNodeId?: Record<string, string[]>
  /** 兼容：按类型的可编辑字段（非 STANDARD 或旧协议） */
  stepEditableFields?: Record<string, string[]>
}>()

const taskStore = useTaskStore()
const { canEditField } = useWorkflowPermission()

const formData = ref<any>({})

// 节点类型判断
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

// 插入变量弹层：当前打开的是第几条消息（用于插入时写入对应 msg.text）
const activeVariablePopoverIdx = ref<number | null>(null)
const variablePopoverVisibleByIndex = reactive<Record<number, boolean>>({})
const promptVarSearchText = ref('')

const PROMPT_SYSTEM_VARS = [
  { label: 'sys.user_id', value: 'user_id', type: 'String' },
  { label: 'sys.app_id', value: 'app_id', type: 'String' },
  { label: 'sys.workflow_id', value: 'workflow_id', type: 'String' },
  { label: 'sys.timestamp', value: 'timestamp', type: 'Number' },
]

// 供「上下文」插入变量用的分组（与 VariableSelector 一致：按节点 + 系统变量）
const promptVariableGroups = computed(() => {
  const groups: { id: string; label: string; options: { label: string; value: string; type: string }[] }[] = []
  sourceNodes.value.forEach((node: any) => {
    const nodeType = node.data?.type || node.data?.originalType
    let options: { label: string; value: string; type: string }[] = []
    if (node.data?.outputs && Array.isArray(node.data.outputs) && node.data.outputs.length > 0) {
      options = node.data.outputs.map((v: any) => ({
        label: v.variable || v.name || 'unknown',
        value: v.variable || v.name || 'unknown',
        type: (v.type as string) || 'String'
      }))
    } else if (nodeType === 'start') {
      options = (node.data?.variables || []).map((v: any) => ({
        label: v.label || v.variable,
        value: v.variable,
        type: (v.type as string) || 'String'
      }))
    } else if (nodeType === 'llm') {
      options = [
        { label: 'text', value: 'text', type: 'String' },
        { label: 'usage', value: 'usage', type: 'Object' }
      ]
    } else if (nodeType === 'knowledge-retrieval') {
      options = [{ label: 'result', value: 'result', type: 'Array[Object]' }]
    } else if (nodeType === 'code') {
      options = [{ label: 'result', value: 'result', type: 'Any' }]
    } else if (nodeType === 'http-request') {
      options = [
        { label: 'body', value: 'body', type: 'String' },
        { label: 'status_code', value: 'status_code', type: 'Number' },
        { label: 'headers', value: 'headers', type: 'Object' },
        { label: 'files', value: 'files', type: 'Array[File]' }
      ]
    }
    if (options.length > 0) {
      groups.push({
        id: node.id,
        label: node.data?.title || node.data?.label || node.id || '节点',
        options
      })
    }
  })
  groups.push({ id: 'sys', label: 'SYSTEM', options: PROMPT_SYSTEM_VARS.map(v => ({ ...v, value: v.value })) })
  return groups
})

const filteredPromptVariableGroups = computed(() => {
  if (!promptVarSearchText.value) return promptVariableGroups.value
  const lower = promptVarSearchText.value.toLowerCase()
  return promptVariableGroups.value.map(g => ({
    ...g,
    options: g.options.filter(o => o.label.toLowerCase().includes(lower))
  })).filter(g => g.options.length > 0)
})

// 仅记录当前是第几条消息的弹层，并清空搜索；弹层由 Element Plus 根据点击 reference 自动开关，不在这里手动设 true，否则同一次点击会被当成“再次点击”而立刻关闭
function openVariablePopover(idx: number) {
  activeVariablePopoverIdx.value = idx
  promptVarSearchText.value = ''
}

function insertPromptVariable(nodeId: string, varKey: string) {
  const idx = activeVariablePopoverIdx.value
  if (idx == null || !formData.value.prompt_template?.[idx]) return
  const refStr = `{{#${nodeId}.${varKey}#}}`
  const msg = formData.value.prompt_template[idx]
  msg.text = (msg.text || '') + refStr
  updateField('data.prompt_template', formData.value.prompt_template)
  variablePopoverVisibleByIndex[idx] = false
}

// Compute available source nodes for End node selection
const sourceNodes = computed(() => {
    const original = taskStore.originalGraph?.nodes || []
    const added = taskStore.addedNodes || []
    const deleted = taskStore.deletedNodes || []
    
    // Combine and filter
    const all = [...original, ...added].filter((n: any) => !deleted.includes(n.id))
    
    // Filter out current node
    if (props.node) {
        return all.filter((n: any) => n.id !== props.node.id)
    }
    return all
})

// 规范化单条为 Dify 结构 { role, text, id }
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

/** 当前步骤允许添加时，新消息的默认 role：优先选本步允许编辑的 role，避免添加后无法切换 */
function getDefaultNewPromptRole(): 'system' | 'user' | 'assistant' {
  if (canEditPromptRole('system')) return 'system'
  if (canEditPromptRole('user')) return 'user'
  if (canEditPromptRole('assistant')) return 'assistant'
  return 'user'
}

function addPromptMessage() {
  if (!formData.value.prompt_template) formData.value.prompt_template = []
  formData.value.prompt_template.push({
    role: getDefaultNewPromptRole(),
    text: '',
    id: crypto.randomUUID()
  })
  updateField('data.prompt_template', formData.value.prompt_template)
}

function removePromptMessage(index: number) {
  formData.value.prompt_template?.splice(index, 1)
  updateField('data.prompt_template', formData.value.prompt_template || [])
}

function copyPromptMessage(index: number) {
  const list = formData.value.prompt_template
  if (!Array.isArray(list) || !list[index]) return
  const copy = { ...list[index], id: crypto.randomUUID() }
  list.splice(index + 1, 0, copy)
  updateField('data.prompt_template', list)
}

function updatePromptTemplate() {
  updateField('data.prompt_template', formData.value.prompt_template || [])
}

watch(() => props.node, (newNode) => {
  if (newNode) {
    // 深拷贝数据，防止直接修改 Store
    formData.value = JSON.parse(JSON.stringify(newNode.data))
    
    // 补全默认结构 (防止旧数据报错)
    if (isLLMNode.value) {
        if (!formData.value.model) formData.value.model = { completion_params: {} }
        if (!formData.value.model.completion_params) formData.value.model.completion_params = { temperature: 0.7 }
        const pt = formData.value.prompt_template
        if (!Array.isArray(pt)) {
          formData.value.prompt_template = pt != null && typeof pt === 'object' && pt.role != null
            ? [normalizePromptItem(pt)]
            : [{ role: 'system', text: '', id: crypto.randomUUID() }]
        } else {
          formData.value.prompt_template = pt.map(normalizePromptItem)
        }
    }

    if (isStartNode.value) {
        if (!formData.value.variables) formData.value.variables = []
    }

    if (isEndNode.value) {
        if (!formData.value.outputs) formData.value.outputs = []
        // Ensure structure for existing items
        formData.value.outputs.forEach((o: any) => {
            if (!o.value_selector) o.value_selector = ['', '']
        })
    }
  } else {
    formData.value = {}
  }
}, { immediate: true })

const changes = computed(() => {
  if (!props.node) return {}
  return taskStore.changedData[props.node.id] || {}
})

const canEdit = (path: string) => {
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

/** 当前步骤是否允许编辑该 role 的 prompt 消息（对应协议中的 data.prompt_template.system / .user / .assistant） */
const canEditPromptRole = (role: string) => {
  if (!role) return canEdit('data.prompt_template')
  return canEdit('data.prompt_template.' + role) || canEdit('data.prompt_template')
}

/** 是否允许添加 prompt 消息：整段可编辑或任一 role 可编辑时可添加 */
const canAddPromptMessage = computed(() => {
  return canEdit('data.prompt_template') ||
    canEditPromptRole('system') ||
    canEditPromptRole('user') ||
    canEditPromptRole('assistant')
})

const updateField = (path: string, value: any) => {
  if (props.readonly || !props.node) return
  
  // 1. 更新 Store
  taskStore.recordChange(props.node.id, path, value)
  
  // 2. 更新本地图形节点（视觉反馈）
  if (path === 'data.title') {
    props.node.data.label = value
    props.node.data.title = value
  }
}

const updateVariables = () => {
    updateField('data.variables', formData.value.variables)
}

const addVariable = () => {
    if (!formData.value.variables) {
        formData.value.variables = []
    }
    formData.value.variables.push({
        variable: '',
        label: '',
        type: 'string', // default type
        required: true
    })
    updateVariables()
}

const removeVariable = (index: number) => {
    formData.value.variables.splice(index, 1)
    updateVariables()
}

const updateOutputs = () => {
    updateField('data.outputs', formData.value.outputs)
}

const addOutput = () => {
    if (!formData.value.outputs) {
        formData.value.outputs = []
    }
    formData.value.outputs.push({
        variable: '',
        value_selector: ['', ''] // [NodeID, VariableKey]
    })
    updateOutputs()
}

const removeOutput = (index: number) => {
    formData.value.outputs.splice(index, 1)
    updateOutputs()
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

.variables-section {
    margin-top: 10px;
}

.section-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 10px;
}

.section-header h4 {
    margin: 0;
    font-size: 14px;
    font-weight: 600;
    color: #606266;
}

.variable-item {
    background: #f8fafc;
    padding: 10px;
    border-radius: 6px;
    border: 1px solid #e2e8f0;
    margin-bottom: 8px;
}

.variable-row {
    display: flex;
    align-items: center;
    gap: 8px;
}

.prompt-section {
  margin-top: 10px;
}

.prompt-message-item {
  background: #f8fafc;
  padding: 10px;
  border-radius: 6px;
  border: 1px solid #e2e8f0;
  margin-bottom: 8px;
}

.prompt-message-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.prompt-message-actions {
  display: flex;
  align-items: center;
  gap: 4px;
}

.insert-var-trigger {
  display: inline-block;
}

.insert-var-trigger .btn-insert-var {
  margin-right: 4px;
}

.prompt-variable-content {
  padding: 4px 0;
}

.prompt-var-search {
  margin-bottom: 8px;
}

.prompt-var-list {
  max-height: 260px;
  overflow-y: auto;
}

.prompt-var-group-title {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  padding: 6px 0 4px;
  font-weight: 600;
}

.prompt-var-group-title:first-child {
  padding-top: 0;
}

.prompt-var-option {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 10px;
  cursor: pointer;
  border-radius: 4px;
  font-size: 13px;
}

.prompt-var-option:hover {
  background: var(--el-fill-color-light);
}

.prompt-var-name {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.prompt-var-type {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  margin-left: 8px;
}

.prompt-var-empty {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 16px;
  text-align: center;
}

.empty-tip {
    text-align: center;
    color: #94a3b8;
    font-size: 12px;
    padding: 20px 0;
    background: #f8fafc;
    border-radius: 6px;
    border: 1px dashed #e2e8f0;
}

.slider-container {
    display: flex;
    align-items: center;
    gap: 12px;
}

.slider-value {
    font-size: 12px;
    color: #64748b;
    width: 30px;
}

.form-tip {
    font-size: 12px;
    color: #94a3b8;
    margin-top: 4px;
    line-height: 1.4;
}

.changes-summary {
    margin-top: 20px;
    padding: 12px;
    background: #f0f9ff;
    border-radius: 6px;
    font-size: 12px;
    color: #0369a1;
}

.empty-panel {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #94a3b8;
  font-size: 14px;
}
</style>
