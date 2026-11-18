<template>
  <div class="loop-config">
    <div class="section">
      <div class="section-header">
        <h4>循环变量</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.loop_variables')"
          @click="addLoopVariable"
        >
          <el-icon><Plus /></el-icon>
          添加变量
        </el-button>
      </div>
      <div v-if="!loopVariables.length" class="empty-hint">暂无循环变量，点击「添加变量」配置。</div>
      <div v-else class="variables-list">
        <div
          v-for="(item, idx) in loopVariables"
          :key="item.id"
          class="variable-row"
        >
          <el-input
            v-model="item.label"
            placeholder="变量名"
            size="small"
            class="var-label"
            :disabled="!canEdit('data.loop_variables')"
            @update:model-value="emitLoopVariables"
          />
          <el-select
            v-model="item.var_type"
            placeholder="类型"
            size="small"
            class="var-type"
            :disabled="!canEdit('data.loop_variables')"
            @change="emitLoopVariables"
          >
            <el-option label="String" value="string" />
            <el-option label="Number" value="number" />
            <el-option label="Object" value="object" />
            <el-option label="Boolean" value="boolean" />
            <el-option label="Array[string]" value="array[string]" />
            <el-option label="Array[number]" value="array[number]" />
            <el-option label="Array[object]" value="array[object]" />
            <el-option label="Array[boolean]" value="array[boolean]" />
          </el-select>
          <el-select
            v-model="item.value_type"
            placeholder="值类型"
            size="small"
            class="value-type"
            :disabled="!canEdit('data.loop_variables')"
            @change="emitLoopVariables"
          >
            <el-option label="常量" value="constant" />
            <el-option label="变量" value="variable" />
          </el-select>
          <el-input
            v-model="item.value"
            placeholder="初始值"
            size="small"
            class="var-value"
            :disabled="!canEdit('data.loop_variables')"
            @update:model-value="emitLoopVariables"
          />
          <el-button
            type="danger"
            link
            size="small"
            :disabled="!canEdit('data.loop_variables')"
            @click="removeLoopVariable(idx)"
          >
            <el-icon><Delete /></el-icon>
            删除
          </el-button>
        </div>
      </div>
    </div>

    <div class="section">
      <div class="section-header">
        <span class="field-label">多条件逻辑</span>
        <el-select
          :model-value="formData.logical_operator"
          placeholder="and/or"
          size="small"
          class="logical-operator"
          :disabled="!canEdit('data.logical_operator')"
          @update:model-value="updateField('data.logical_operator', $event)"
        >
          <el-option label="且 (AND)" value="and" />
          <el-option label="或 (OR)" value="or" />
        </el-select>
      </div>
    </div>

    <div class="section">
      <div class="section-header">
        <h4>终止条件</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canEdit('data.break_conditions')"
          @click="addBreakCondition"
        >
          <el-icon><Plus /></el-icon>
          添加条件
        </el-button>
      </div>
      <div v-if="!breakConditions.length" class="empty-hint">暂无终止条件，满足任一条件或达到最大次数时退出循环。</div>
      <div v-else class="conditions-list">
        <div
          v-for="(cond, idx) in breakConditions"
          :key="cond.id"
          class="condition-row"
        >
          <el-select
            :model-value="cond.variable_selector?.[1] ?? ''"
            placeholder="循环变量"
            size="small"
            class="cond-var"
            :disabled="!canEdit('data.break_conditions')"
            @update:model-value="setCondVariable(idx, $event)"
          >
            <el-option
              v-for="v in loopVariables"
              :key="v.label"
              :label="v.label"
              :value="v.label"
            />
          </el-select>
          <el-select
            v-model="cond.comparison_operator"
            placeholder="比较"
            size="small"
            class="cond-op"
            :disabled="!canEdit('data.break_conditions')"
            @change="emitBreakConditions"
          >
            <el-option label="等于 (=)" value="=" />
            <el-option label="不等于 (≠)" value="!=" />
            <el-option label="大于 (>)" value=">" />
            <el-option label="小于 (<)" value="<" />
            <el-option label="大于等于 (≥)" value=">=" />
            <el-option label="小于等于 (≤)" value="<=" />
          </el-select>
          <el-input
            v-model="cond.value"
            placeholder="值"
            size="small"
            class="cond-value"
            :disabled="!canEdit('data.break_conditions')"
            @update:model-value="emitBreakConditions"
          />
          <el-button
            type="danger"
            link
            size="small"
            :disabled="!canEdit('data.break_conditions')"
            @click="removeBreakCondition(idx)"
          >
            <el-icon><Delete /></el-icon>
            删除
          </el-button>
        </div>
      </div>
    </div>

    <div class="section">
      <h4>最大循环次数</h4>
      <el-input-number
        :model-value="formData.loop_count ?? 10"
        :min="1"
        :max="100"
        size="small"
        :disabled="!canEdit('data.loop_count')"
        @update:model-value="updateField('data.loop_count', $event)"
      />
    </div>

    <div class="section">
      <h4>错误处理</h4>
      <el-select
        :model-value="formData.error_handle_mode ?? 'terminated'"
        size="small"
        style="width: 100%"
        :disabled="!canEdit('data.error_handle_mode')"
        @update:model-value="updateField('data.error_handle_mode', $event)"
      >
        <el-option label="终止循环" value="terminated" />
        <el-option label="继续下一轮" value="continue" />
      </el-select>
      <p class="form-tip">循环内节点执行失败时的行为（与 Dify 一致）</p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Delete, Plus } from '@element-plus/icons-vue'
import {
  createDefaultLoopVariable,
  createDefaultBreakCondition,
  type DifyLoopVariable,
  type DifyLoopBreakCondition
} from './loopTypes'

const props = withDefaults(
  defineProps<{
    formData: Record<string, any>
    updateField: (path: string, value: any) => void
    canEdit: (path: string) => boolean
    sourceNodes?: any[]
    /** 当前节点 id（循环节点），break_conditions 的 variable_selector[0] 与之对齐 Dify */
    nodeId?: string
  }>(),
  { nodeId: '' }
)

const loopVariables = computed(() =>
  Array.isArray(props.formData.loop_variables) ? props.formData.loop_variables : []
)

const breakConditions = computed(() =>
  Array.isArray(props.formData.break_conditions) ? props.formData.break_conditions : []
)

const loopNodeId = computed(() => props.nodeId || '')

function addLoopVariable() {
  const list: DifyLoopVariable[] = [...loopVariables.value]
  list.push(createDefaultLoopVariable())
  props.updateField('data.loop_variables', list)
}

function removeLoopVariable(idx: number) {
  const list = loopVariables.value.filter((_, i) => i !== idx)
  props.updateField('data.loop_variables', list)
}

function emitLoopVariables() {
  props.updateField('data.loop_variables', [...loopVariables.value])
}

function addBreakCondition() {
  const list: DifyLoopBreakCondition[] = [...breakConditions.value]
  const firstVar = loopVariables.value[0]?.label ?? ''
  list.push(createDefaultBreakCondition(loopNodeId.value, firstVar))
  props.updateField('data.break_conditions', list)
}

function setCondVariable(idx: number, label: string) {
  const list = breakConditions.value.map((c, i) =>
    i === idx ? { ...c, variable_selector: [loopNodeId.value, label] as [string, string] } : c
  )
  props.updateField('data.break_conditions', list)
}

function removeBreakCondition(idx: number) {
  const list = breakConditions.value.filter((_, i) => i !== idx)
  props.updateField('data.break_conditions', list)
}

function emitBreakConditions() {
  props.updateField('data.break_conditions', [...breakConditions.value])
}
</script>

<style scoped>
.loop-config {
  margin-top: 8px;
}
.section {
  margin-bottom: 16px;
}
.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: 8px;
}
.section-header h4,
.section h4 {
  margin: 0 0 8px 0;
  font-size: 13px;
  font-weight: 600;
}
.field-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.empty-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-bottom: 8px;
}
.variables-list,
.conditions-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.variable-row,
.condition-row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  align-items: center;
  gap: var(--config-gap-sm);
  padding: var(--config-gap-sm);
  border: 1px solid var(--config-section-border);
  border-radius: var(--config-section-radius);
  background: var(--config-section-bg);
}
.variable-row :deep(.el-button),
.condition-row :deep(.el-button) {
  grid-column: 2;
  justify-self: end;
}
.var-label,
.var-type,
.value-type,
.var-value,
.cond-var,
.cond-op,
.cond-value {
  width: 100%;
  min-width: 0;
}
.logical-operator {
  width: 120px;
  max-width: 100%;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 6px 0 0 0;
}
</style>
