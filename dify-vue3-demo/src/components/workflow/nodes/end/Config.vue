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
          @update:model-value="(v: any) => { output.value_selector = v; updateOutputs() }"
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

function updateOutputs() {
  props.updateField('data.outputs', props.formData?.outputs)
}

function addOutput() {
  const data = props.formData
  if (!data) return
  if (!data.outputs) data.outputs = []
  data.outputs.push({
    variable: '',
    value_selector: ['', '']
  })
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
