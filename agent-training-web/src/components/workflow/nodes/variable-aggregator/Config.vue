<template>
  <div class="variable-aggregator-config">
    <p class="form-tip">从不同分支选择同类型的变量，合并为一个输出。</p>
    <div class="section">
      <div class="section-header section-header-inline">
        <h4>变量赋值</h4>
          <el-select
            :model-value="formData.output_type"
            size="small"
            placeholder="类型"
            class="output-type-select"
            :disabled="!canEdit('data.output_type')"
            @update:model-value="(v: string) => updateField('data.output_type', v)"
          >
            <el-option v-for="type in VALUE_TYPES" :key="type" :label="type" :value="type" />
          </el-select>
      </div>
        <div class="section-header">
          <span class="form-tip">从上游节点选择要聚合的变量</span>
          <el-button
            type="primary"
            link
            size="small"
            :disabled="!canEdit('data.variables')"
            @click="addVariable"
          >
            <el-icon><Plus /></el-icon> 添加
          </el-button>
        </div>
        <div v-if="variablesList.length === 0" class="empty-tip">暂无变量，点击「添加」从上游选择</div>
        <div v-else class="variables-list">
          <div v-for="(item, idx) in variablesList" :key="idx" class="variable-item">
            <div class="variable-row">
              <span class="variable-index">#{{ idx + 1 }}</span>
              <VariableSelector
                :model-value="item"
                :source-nodes="sourceNodes"
                :disabled="!canEdit('data.variables')"
                style="flex: 1"
                @update:model-value="changeVariable(idx, $event)"
              />
              <el-button
                type="danger"
                link
                size="small"
                :disabled="!canEdit('data.variables')"
                @click="removeVariable(idx)"
              >
                <el-icon><Delete /></el-icon>
              </el-button>
            </div>
          </div>
        </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Plus, Delete } from '@element-plus/icons-vue'
import { VALUE_TYPES } from '../shared/valueTypes'
import VariableSelector from '../../VariableSelector.vue'

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
}>()

type Selector = [string, string]
const variablesList = computed<Selector[]>(() => props.formData.variables)

function addVariable() {
  props.updateField('data.variables', [...variablesList.value, ['', '']])
}

function changeVariable(index: number, selection: Selector) {
  props.updateField('data.variables', variablesList.value.map((item, i) => i === index ? selection : item))
}

function removeVariable(index: number) {
  props.updateField('data.variables', variablesList.value.filter((_, i) => i !== index))
}
</script>

<style scoped>
.variable-aggregator-config {
  margin-top: 8px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 10px 0;
}
.section {
  margin-bottom: 16px;
}
.section h4 {
  margin: 0 0 8px 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: 8px;
}
.section-header h4 {
  margin: 0;
}
.section-header-inline {
  display: flex;
  align-items: center;
  gap: 8px;
}
.empty-tip {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
  padding: var(--config-gap-md);
  background: var(--config-empty-bg);
  border: 1px dashed var(--config-empty-border);
  border-radius: var(--config-section-radius);
}
.variables-list .variable-item {
  background: var(--config-section-bg);
  padding: var(--config-gap-md);
  border-radius: var(--config-section-radius);
  margin-bottom: 8px;
  border: 1px solid var(--config-section-border);
}
.variable-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.variable-index {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  min-width: 28px;
}
.output-type-select {
  flex: 1 1 140px;
  width: auto;
  min-width: 0;
}
</style>
