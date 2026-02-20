<template>
  <div class="variables-section">
    <div class="section-header">
      <h4>输入变量</h4>
      <el-button link type="primary" size="small" @click="addVariable" :disabled="!canEdit('data.variables')">
        <el-icon><Plus /></el-icon> 添加
      </el-button>
    </div>
    <div v-for="(variable, index) in formData.variables" :key="index" class="variable-item">
      <div class="variable-row">
        <el-input
          v-model="variable.variable"
          size="small"
          placeholder="Key"
          @change="updateVariables"
          :disabled="!canEdit('data.variables')"
        >
          <template #prepend>Key</template>
        </el-input>
        <el-button link type="danger" size="small" @click="removeVariable(index)" :disabled="!canEdit('data.variables')">
          <el-icon><Delete /></el-icon>
        </el-button>
      </div>
      <div class="variable-row mt-1">
        <el-input
          v-model="variable.label"
          size="small"
          placeholder="Label"
          @change="updateVariables"
          :disabled="!canEdit('data.variables')"
        >
          <template #prepend>Label</template>
        </el-input>
      </div>
    </div>
    <div v-if="!formData.variables || formData.variables.length === 0" class="empty-tip">暂无变量，请添加</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Plus, Delete } from '@element-plus/icons-vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
}>()

const formData = computed(() => props.formData ?? {})

function updateVariables() {
  props.updateField('data.variables', props.formData?.variables)
}

function addVariable() {
  const data = props.formData
  if (!data) return
  if (!data.variables) data.variables = []
  data.variables.push({
    variable: '',
    label: '',
    type: 'string',
    required: true
  })
  updateVariables()
}

function removeVariable(index: number | string) {
  const i = typeof index === 'string' ? parseInt(index, 10) : index
  if (Number.isNaN(i) || i < 0) return
  const data = props.formData
  data?.variables?.splice(i, 1)
  updateVariables()
}
</script>

<style scoped>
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
.mt-1 {
  margin-top: 6px;
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: 8px 0;
}
</style>
