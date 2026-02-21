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
            @click="selectVariable(group.id, item.value)"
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
import { ref, computed, watch } from 'vue'
import { ArrowDown, Search, Operation, Document, User } from '@element-plus/icons-vue'

const props = defineProps<{
  modelValue: [string, string] // [nodeId, variableKey]
  sourceNodes: any[]
}>()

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

// 构建分组数据
const variableGroups = computed(() => {
  const groups: any[] = []

  // 1. 遍历源节点
  props.sourceNodes.forEach(node => {
    const nodeType = node.data.type || node.data.originalType
    let options: any[] = []

    // 策略1：优先读取节点显式定义的输出变量 (outputs)
    // 适用于 Code, HTTP, Tool, Template 等允许用户定义输出的节点
    if (node.data.outputs && Array.isArray(node.data.outputs) && node.data.outputs.length > 0) {
      options = node.data.outputs.map((v: any) => ({
        label: v.variable || v.name || 'unknown',
        value: v.variable || v.name || 'unknown',
        type: v.type || 'String'
      }))
    }
    // 策略2：Start 节点读取输入定义 (variables)
    else if (nodeType === 'start') {
      options = (node.data.variables || []).map((v: any) => ({
        label: v.variable,
        value: v.variable,
        type: v.type || 'String'
      }))
    } 
    // 策略3：对于固定结构的节点，提供标准输出
    else if (nodeType === 'llm') {
      options = [
        { label: 'text', value: 'text', type: 'String' },
        { label: 'usage', value: 'usage', type: 'Object' }
      ]
    }
    else if (nodeType === 'agent') {
      options = [
        { label: 'text', value: 'text', type: 'String' },
        { label: 'usage', value: 'usage', type: 'Object' }
      ]
    }
    else if (nodeType === 'knowledge-retrieval') {
      options = [
        { label: 'result', value: 'result', type: 'Array[Object]' }
      ]
    }
    else if (nodeType === 'code') {
      options = [
        { label: 'result', value: 'result', type: 'Any' }
      ]
    }
    else if (nodeType === 'http-request') {
      options = [
        { label: 'body', value: 'body', type: 'String' },
        { label: 'status_code', value: 'status_code', type: 'Number' },
        { label: 'headers', value: 'headers', type: 'Object' },
        { label: 'files', value: 'files', type: 'Array[File]' }
      ]
    }
    else if (nodeType === 'tool') {
      options = [
        { label: 'text', value: 'text', type: 'String' },
        { label: 'files', value: 'files', type: 'Array[File]' },
        { label: 'json', value: 'json', type: 'Array[Object]' }
      ]
    }
    else if (nodeType === 'template-transform') {
      options = [
        { label: 'output', value: 'output', type: 'String' }
      ]
    }
    else if (nodeType === 'question-classifier') {
      options = [
         { label: 'class_name', value: 'class_name', type: 'String' }
      ]
    }
    else if (nodeType === 'if-else') {
      options = [{ label: 'branch', value: 'branch', type: 'String' }]
    }

    if (options.length > 0) {
      groups.push({
        id: node.id,
        label: node.data.title || node.data.label || 'Unknown Node',
        type: nodeType,
        options
      })
    }
  })

  // 2. 添加系统变量
  groups.push({
    id: 'sys',
    label: 'SYSTEM',
    type: 'system',
    options: SYSTEM_VARIABLES
  })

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
  
  const node = props.sourceNodes.find(n => n.id === nodeId)
  return node ? (node.data.title || node.data.label) : nodeId
})

const selectedVarName = computed(() => {
  const [_, varKey] = props.modelValue || ['', '']
  return varKey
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

// 选择处理
const selectVariable = (nodeId: string, varKey: string) => {
  emit('update:modelValue', [nodeId, varKey])
  emit('change', [nodeId, varKey])
  visible.value = false
}

// 监听弹窗关闭清空搜索
watch(visible, (val) => {
  if (!val) setTimeout(() => searchText.value = '', 200)
})
</script>

<style scoped>
.variable-input-wrapper {
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  padding: 0 11px;
  height: 24px;
  line-height: 24px;
  background-color: #fff;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: space-between;
  transition: all 0.2s;
  font-size: 12px;
}

.variable-input-wrapper:hover {
  border-color: #c0c4cc;
}

.variable-input-wrapper.is-focus {
  border-color: #409eff;
  box-shadow: 0 0 0 1px #409eff inset;
}

.selected-value {
  display: flex;
  align-items: center;
  gap: 6px;
  overflow: hidden;
}

.node-tag {
  color: #909399;
  font-size: 12px;
  max-width: 80px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.var-tag {
  color: #409eff;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.placeholder {
  color: #a8abb2;
}

.arrow-icon {
  font-size: 12px;
  color: #a8abb2;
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
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.15) !important;
}

.variable-selector-content {
  display: flex;
  flex-direction: column;
  max-height: 320px;
}

.search-box {
  padding: 8px;
  border-bottom: 1px solid #f0f2f5;
  position: sticky;
  top: 0;
  background: white;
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
  color: #909399;
  background: #fcfcfc;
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
  background: #f5f7fa;
}

.option-left {
  display: flex;
  align-items: center;
  gap: 8px;
  overflow: hidden;
}

.var-icon {
  font-size: 14px;
  color: #409eff;
}

.var-name {
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.var-type {
  font-size: 11px;
  color: #909399;
  background: #f0f2f5;
  padding: 1px 6px;
  border-radius: 4px;
  flex-shrink: 0;
}

.empty-state {
  padding: 24px;
  text-align: center;
  color: #909399;
  font-size: 12px;
}
</style>
