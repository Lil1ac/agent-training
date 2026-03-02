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
          + 添加变量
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
          style="width: 100px"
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
          + 添加条件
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
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { LoopVariableItem, LoopBreakCondition } from './meta'

const props = withDefaults(
  defineProps<{
    formData: Record<string, any>
    updateField: (path: string, value: any) => void
    canEdit: (path: string) => boolean
    sourceNodes?: any[]
    /** 当前节点 id（循环节点），用于 break_conditions 的 variable_selector[0] */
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

function addLoopVariable() {
  const list = [...loopVariables.value]
  list.push({
    id: `var-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
    label: 'var',
    value: '',
    value_type: 'constant',
    var_type: 'string'
  })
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
  const list = [...breakConditions.value]
  const firstVar = loopVariables.value[0]?.label ?? ''
  list.push({
    id: `cond-${Date.now()}-${Math.random().toString(36).slice(2, 9)}`,
    comparison_operator: '=',
    value: '',
    varType: 'number',
    variable_selector: [props.nodeId || '', firstVar]
  })
  props.updateField('data.break_conditions', list)
}

function setCondVariable(idx: number, label: string) {
  const list = breakConditions.value.map((c, i) =>
    i === idx ? { ...c, variable_selector: [props.nodeId || '', label] as [string, string] } : c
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
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}
.var-label { width: 90px; }
.var-type { width: 110px; }
.value-type { width: 80px; }
.var-value { flex: 1; min-width: 80px; }
.cond-var { width: 100px; }
.cond-op { width: 120px; }
.cond-value { flex: 1; min-width: 60px; }
</style>
