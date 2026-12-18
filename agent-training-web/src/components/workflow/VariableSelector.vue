<template>
  <el-popover
    v-model:visible="visible"
    placement="bottom-start"
    :width="280"
    trigger="click"
    :disabled="disabled"
    popper-class="variable-selector-popper"
  >
    <template #reference>
      <div class="variable-input-wrapper" :class="{ 'is-focus': visible, 'variable-drop-target': canDrop }"
        @dragover="drag.over($event,canDrop)" @drop="dropField">
        <div v-if="displayValue" class="selected-value">
          <span class="node-tag" v-if="selectedNodeName">{{ selectedNodeName }}</span>
          <span class="var-tag">{{ selectedVarName }}</span>
        </div>
        <div v-else class="placeholder">选择变量</div>
        <el-icon v-if="displayValue && !disabled" class="clear-icon" @click.stop="clearSelection" title="清空"><Close /></el-icon>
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
          {{ acceptTypes?.length ? '没有类型匹配的变量，请检查上游输出和连线。' : '无匹配变量' }}
        </div>
      </div>
    </div>
  </el-popover>
</template>

<script setup lang="ts">
import { ref, computed, watch, inject, type Ref } from 'vue'
import { ArrowDown, Search, Operation, Document, Close } from '@element-plus/icons-vue'
import { usePromptVariableGroups } from './composables/usePromptVariableGroups'
import { useVariableDrag } from './composables/useVariableDrag'


const props = defineProps<{
  modelValue: [string, string] // [nodeId, variableKey]
  sourceNodes: any[]
  disabled?: boolean
  acceptTypes?: string[]
}>()

const workflowModeRef = inject<Ref<string | undefined>>('workflowMode')
/** 当前正在编辑的节点，用于迭代内时让迭代节点暴露「当前迭代」item / index */
const editingNodeRef = inject<Ref<any> | null>('editingNode', null)

const emit = defineEmits(['update:modelValue', 'change'])

const visible = ref(false)
const searchText = ref('')

const { promptVariableGroups: variableGroups } = usePromptVariableGroups(
  computed(() => props.sourceNodes), workflowModeRef, editingNodeRef
)
const filteredGroups = computed(() => {
  const keyword = searchText.value.toLowerCase()
  const allowed = props.acceptTypes?.map(t=>t.toLowerCase())
  if (!keyword && !allowed?.length) return variableGroups.value
  return variableGroups.value
    .map(group => ({ ...group, options: group.options.filter(option => option.label.toLowerCase().includes(keyword)
      && (!allowed?.length || allowed.includes((option.type || '').toLowerCase()))) }))
    .filter(group => group.options.length > 0)
})

const drag = useVariableDrag()
const canDrop = computed(() => !props.disabled && !!drag.match(filteredGroups.value))
function dropField(e:DragEvent) {
  const item = drag.take(e, props.disabled ? [] : filteredGroups.value)
  if (item) selectVariable(item.node, item.key, item.type)
}

// 显示值处理
const displayValue = computed(() => {
  const [nodeId, varKey] = props.modelValue || ['', '']
  return nodeId && varKey
})

const selectedNodeName = computed(() => {
  const [nodeId] = props.modelValue || ['', '']
  if (!nodeId) return ''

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

const selectVariable = (nodeId: string, key: string, variableType?: string) => {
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
