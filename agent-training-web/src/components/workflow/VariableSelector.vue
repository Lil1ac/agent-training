<template>
  <el-popover
    v-model:visible="visible"
    placement="bottom-start"
    :width="280"
    trigger="click"
    popper-class="variable-selector-popper"
  >
    <template #reference>
      <div class="variable-input-wrapper" :class="{ 'is-focus': visible }">
        <div v-if="displayValue" class="selected-value">
          <span class="node-tag" v-if="selectedNodeName">{{ selectedNodeName }}</span>
          <span class="var-tag">{{ selectedVarName }}</span>
        </div>
        <div v-else class="placeholder">选择变量</div>
        <el-icon v-if="displayValue" class="clear-icon" @click.stop="clearSelection" title="清空"><Close /></el-icon>
        <el-icon class="arrow-icon"><ArrowDown /></el-icon>
      </div>
    </template>

    <div class="variable-selector-content">
      <!-- 搜索框 -->
      <div class="search-box">
        <el-input
          v-model="searchText"
          placeholder="搜索变量"
          :prefix-icon="Search"
          size="small"
          clearable
        />
      </div>

      <!-- 变量列表 -->
      <div class="variable-list">
        <template v-for="group in filteredGroups" :key="group.id">
          <div class="group-title">{{ group.label }}</div>
          <div
            v-for="item in group.options"
            :key="item.value"
            class="variable-option"
            @click="selectVariable(group.id, item.value, item.type)"
          >
            <div class="option-left">
              <el-icon class="var-icon" :class="getIconClass(item.type)"><component :is="getIcon(item.type)" /></el-icon>
              <span class="var-name">{{ item.label }}</span>
            </div>
            <span class="var-type">{{ item.type }}</span>
          </div>
        </template>
        
        <div v-if="filteredGroups.length === 0" class="empty-state">
          无匹配变量
        </div>
      </div>
    </div>
  </el-popover>
</template>

<script setup lang="ts">
import { ref, computed, watch, inject, type Ref } from 'vue'
import { ArrowDown, Search, Operation, Document, User, Close } from '@element-plus/icons-vue'
import { getOutputVariables } from './nodes'

const props = defineProps<{
  modelValue: [string, string] // [nodeId, variableKey]
  sourceNodes: any[]
}>()

/** 由 PropertyPanel provide，用于 Start 节点仅在聊天工作流时在变量选择中展示 query、files */
const difyAppModeRef = inject<Ref<string | undefined>>('difyAppMode')
/** 由 PropertyPanel provide，聊天工作流时的全局变量列表，在变量选择中展示为「全局变量」分组 */
const conversationVariablesRef = inject<Ref<Array<{ id?: string; name: string; value_type?: string; value?: unknown; description?: string }>> | undefined>('conversationVariables', undefined)
/** 由 PropertyPanel provide，Dify 顶层环境变量，在变量选择中展示为「环境变量」分组 */
const environmentVariablesRef = inject<Ref<Array<{ id?: string; name: string; value_type?: string; value?: unknown; description?: string }>> | undefined>('environmentVariables', undefined)
/** 当前正在编辑的节点，用于迭代内时让迭代节点暴露「当前迭代」item / index */
const editingNodeRef = inject<Ref<any> | null>('editingNode', null)

const emit = defineEmits(['update:modelValue', 'change'])

const visible = ref(false)
const searchText = ref('')

// 系统变量定义
const SYSTEM_VARIABLES = [
  { label: 'sys.query', value: 'sys.query', type: 'String' },
  { label: 'sys.files', value: 'sys.files', type: 'Array[File]' },
  { label: 'sys.conversation_id', value: 'sys.conversation_id', type: 'String' },
  { label: 'sys.user_id', value: 'sys.user_id', type: 'String' },
]

function normalizedType(t: string) {
  return (t || '').toLowerCase().replace(/_/g, '-')
}

// 构建分组数据：优先用节点显式 outputs，否则用注册表 getOutputVariables
const variableGroups = computed(() => {
  const groups: any[] = []

  props.sourceNodes.forEach(node => {
    const nodeType = node.data?.type || node.data?.originalType
    const typeNorm = normalizedType(nodeType)
    let options: any[] = []

    if (node.data?.outputs && Array.isArray(node.data.outputs) && node.data.outputs.length > 0) {
      options = node.data.outputs.map((v: any) => {
        const val = v.variable ?? v.name ?? 'unknown'
        const displayLabel = (v.label ?? v.variable ?? v.name ?? 'unknown').trim() || val
        return {
          label: displayLabel,
          value: val,
          type: v.type || 'String'
        }
      })
    } else if (typeNorm === 'code' && node.data?.outputs && typeof node.data.outputs === 'object' && !Array.isArray(node.data.outputs)) {
      options = Object.entries(node.data.outputs).map(([key, val]: [string, any]) => ({
        label: key,
        value: key,
        type: val?.type || 'Any'
      }))
      if (options.length === 0) options = [{ label: 'result', value: 'result', type: 'Any' }]
    } else {
      const outOpts = {
        difyAppMode: difyAppModeRef?.value,
        iterationContextNodeId: editingNodeRef?.value?.data?.iteration_id,
        currentSourceNodeId: node.id
      }
      const outVars = getOutputVariables(typeNorm, node.data || {}, outOpts)
      options = outVars.map(v => ({ label: v.name, value: v.name, type: v.type }))
    }

    if (options.length > 0) {
      const isIterationContext = typeNorm === 'iteration' && options.some((o: any) => o.value === 'item')
      groups.push({
        id: node.id,
        label: isIterationContext ? '当前迭代' : (node.data?.title || node.data?.label || 'Unknown Node'),
        type: nodeType,
        options
      })
    }
  })

  // 2. 普通 workflow 与聊天工作流均可引用「环境变量」
  const envVars = environmentVariablesRef?.value
  if (Array.isArray(envVars) && envVars.length > 0) {
    groups.push({
      id: 'env',
      label: '环境变量',
      type: 'environment',
      options: envVars
        .filter((v) => (v.name || '').trim())
        .map((v) => ({
          label: v.name,
          value: v.name,
          type: v.value_type || 'String'
        }))
    })
  }

  // 3. 聊天工作流时添加「会话变量」分组
  const convVars = conversationVariablesRef?.value
  const isChatFlow = (difyAppModeRef?.value ?? '').toString() === 'advanced-chat'
  if (isChatFlow && Array.isArray(convVars) && convVars.length > 0) {
    groups.push({
      id: 'conversation',
      label: '会话变量',
      type: 'conversation',
      options: convVars
        .filter((v) => (v.name || '').trim())
        .map((v) => ({
          label: v.name,
          value: v.name,
          type: v.value_type || 'String'
        }))
    })
  }

  // 4. 聊天工作流展示系统变量；普通 workflow 不暴露 sys.query/sys.files
  if (isChatFlow) {
    groups.push({
      id: 'sys',
      label: 'SYSTEM',
      type: 'system',
      options: SYSTEM_VARIABLES
    })
  }

  return groups
})

// 过滤逻辑
const filteredGroups = computed(() => {
  if (!searchText.value) return variableGroups.value

  const lowerSearch = searchText.value.toLowerCase()
  return variableGroups.value.map(group => {
    const filteredOptions = group.options.filter((opt: any) => 
      opt.label.toLowerCase().includes(lowerSearch)
    )
    if (filteredOptions.length > 0) {
      return { ...group, options: filteredOptions }
    }
    return null
  }).filter(Boolean)
})

// 显示值处理
const displayValue = computed(() => {
  const [nodeId, varKey] = props.modelValue || ['', '']
  return nodeId && varKey
})

const selectedNodeName = computed(() => {
  const [nodeId] = props.modelValue || ['', '']
  if (!nodeId) return ''
  if (nodeId === 'sys') return 'SYSTEM'
  if (nodeId === 'env') return '环境变量'
  if (nodeId === 'conversation') return '会话变量'

  const node = props.sourceNodes.find(n => n.id === nodeId)
  return node ? (node.data.title || node.data.label) : nodeId
})

const selectedVarName = computed(() => {
  const [nodeId, varKey] = props.modelValue || ['', '']
  if (!nodeId || !varKey) return ''
  const group = variableGroups.value.find(g => g.id === nodeId)
  if (!group) return varKey
  const opt = group.options.find((o: any) => o.value === varKey || o.label === varKey)
  return opt ? opt.label : varKey
})

// 图标处理
const getIcon = (type: string) => {
  const t = String(type || '').toLowerCase()
  if (t.includes('sys.')) return User
  if (t.includes('array')) return Operation
  if (t.includes('object')) return Document
  return Document
}

const getIconClass = (type: string) => {
  const t = String(type || '').toLowerCase()
  if (t.includes('array')) return 'icon-array'
  if (t.includes('object')) return 'icon-object'
  return 'icon-default'
}

// 选择处理：modelValue 格式为 [nodeId, variableKey]；sys 的 variableKey 存为 query/files 等（不带 sys. 前缀）。
const selectVariable = (nodeId: string, varKey: string, variableType?: string) => {
  const key = nodeId === 'sys' && varKey.startsWith('sys.') ? varKey.slice(4) : varKey
  emit('update:modelValue', [nodeId, key])
  emit('change', [nodeId, key], variableType)
  visible.value = false
}

function clearSelection() {
  emit('update:modelValue', ['', ''])
  emit('change', ['', ''])
  visible.value = false
}

// 监听弹窗关闭清空搜索
watch(visible, (val) => {
  if (!val) setTimeout(() => searchText.value = '', 200)
})
</script>

<style scoped>
.variable-input-wrapper {
  width: 100%;
  min-width: 0;
  max-width: 100%;
  box-sizing: border-box;
  border: 1px solid var(--el-border-color);
  border-radius: 4px;
  padding: 0 11px;
  height: var(--config-control-height, 32px);
  line-height: var(--config-control-height, 32px);
  background-color: var(--el-bg-color);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: space-between;
  transition: all 0.2s;
  font-size: 12px;
}

.variable-input-wrapper:hover {
  border-color: var(--el-border-color-dark);
}

.variable-input-wrapper.is-focus {
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 1px var(--el-color-primary) inset;
}

.selected-value {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 6px;
  overflow: hidden;
}

.node-tag {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  max-width: 80px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.var-tag {
  color: var(--el-color-primary);
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.placeholder {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--el-text-color-placeholder);
}

.clear-icon {
  font-size: 12px;
  color: var(--el-border-color-dark);
  margin-left: 4px;
  flex-shrink: 0;
  cursor: pointer;
}
.clear-icon:hover {
  color: var(--el-text-color-secondary);
}

.arrow-icon {
  flex-shrink: 0;
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  margin-left: 6px;
  transition: transform 0.3s;
}

.is-focus .arrow-icon {
  transform: rotate(180deg);
}
</style>

<style>
/* Global styles for popper content */
.variable-selector-popper {
  padding: 0 !important;
  border-radius: 8px !important;
  box-shadow: var(--el-box-shadow-light) !important;
}

.variable-selector-content {
  display: flex;
  flex-direction: column;
  max-height: 320px;
}

.search-box {
  padding: 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  position: sticky;
  top: 0;
  background: var(--el-bg-color);
  z-index: 1;
}

.variable-list {
  overflow-y: auto;
  padding: 4px 0;
  flex: 1;
}

.group-title {
  padding: 6px 12px;
  font-size: 11px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-lighter);
  font-weight: 600;
  letter-spacing: 0.5px;
}

.variable-option {
  padding: 8px 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  cursor: pointer;
  transition: background 0.2s;
}

.variable-option:hover {
  background: var(--el-fill-color-light);
}

.option-left {
  display: flex;
  align-items: center;
  gap: 8px;
  overflow: hidden;
}

.var-icon {
  font-size: 14px;
  color: var(--el-color-primary);
}

.var-name {
  font-size: 13px;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.var-type {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  padding: 1px 6px;
  border-radius: 4px;
  flex-shrink: 0;
}

.empty-state {
  padding: 24px;
  text-align: center;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
</style>
