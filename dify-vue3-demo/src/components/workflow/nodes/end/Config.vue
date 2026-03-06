<template>
  <div class="outputs-section">
    <div class="section-header">
      <h4>输出变量</h4>
      <el-button link type="primary" size="small" @click="addOutput" :disabled="!canEdit('data.outputs')">
        <el-icon><Plus /></el-icon> 添加
      </el-button>
    </div>
    <div v-for="(output, index) in formData.outputs" :key="index" class="variable-item">
      <div class="variable-row">
        <el-input
          v-model="output.variable"
          size="small"
          placeholder="输出变量名 (例如 result)"
          @change="updateOutputs"
          :disabled="!canEdit('data.outputs')"
        >
          <template #prepend>Key</template>
        </el-input>
        <el-button link type="danger" size="small" @click="removeOutput(Number(index))" :disabled="!canEdit('data.outputs')">
          <el-icon><Delete /></el-icon>
        </el-button>
      </div>
      <div class="variable-row mt-1">
        <VariableSelector
          :model-value="output.value_selector"
          :source-nodes="sourceNodes"
          @update:model-value="(v: any) => onOutputSourceChange(output, v)"
          @change="(v: any, type?: string) => onOutputSourceChange(output, v, type)"
          style="flex: 1"
        />
      </div>
    </div>
    <div v-if="!formData.outputs || formData.outputs.length === 0" class="empty-tip">暂无输出，请添加</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Plus, Delete } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

const formData = computed(() => props.formData ?? {})

/** 将选择器展示的类型（如 String、Array[Number]）转为 Dify value_type（如 string、array[number]） */
function normalizeValueType(uiType: string | undefined): string {
  if (!uiType || !String(uiType).trim()) return 'string'
  const t = String(uiType).trim().toLowerCase().replace(/\s/g, '')
  if (t === 'number') return 'number'
  if (t === 'boolean') return 'boolean'
  if (t === 'object') return 'object'
  if (t.includes('array') && t.includes('file')) return 'array[file]'
  if (t === 'array[string]') return 'array[string]'
  if (t === 'array[number]') return 'array[number]'
  if (t === 'array[object]') return 'array[object]'
  if (t === 'array[boolean]') return 'array[boolean]'
  if (t.startsWith('array')) return 'array[string]'
  return 'string'
}

function updateOutputs() {
  props.updateField('data.outputs', props.formData?.outputs)
}

function addOutput() {
  const data = props.formData
  if (!data) return
  if (!data.outputs) data.outputs = []
  data.outputs.push({
    variable: '',
    value_type: 'string',
    value_selector: ['', '']
  })
  updateOutputs()
}

function onOutputSourceChange(output: Record<string, any>, val: [string, string], variableType?: string) {
  output.value_selector = val
  if (variableType !== undefined) output.value_type = normalizeValueType(variableType)
  updateOutputs()
}

function removeOutput(index: number) {
  const data = props.formData
  data?.outputs?.splice(index, 1)
  updateOutputs()
}
</script>

<style scoped>
.outputs-section {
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
.mt-1 {
  margin-top: 6px;
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 8px 0;
}
</style>
