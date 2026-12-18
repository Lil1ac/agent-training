<template>
  <div class="loop-config">
    <div class="explanation" aria-live="polite">
      <b>退出规则</b>
      <p>{{ summary }}</p>
      <p>达到上限时，运行轨迹会标记为“达到轮数上限”。要求按条件退出的题目需要满足条件或走到退出循环节点。</p>
    </div>
    <section>
      <div class="section-header">
        <h4>退出条件</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canConditions || !validVariables.length || breakConditions.length >= 12"
          @click="addBreakCondition"
        >
          <el-icon><Plus /></el-icon>
          添加条件
        </el-button>
      </div>
      <p v-if="!breakConditions.length" class="form-tip">
        例如布尔变量 done 等于真，或数字变量 score 大于等于 80。请先声明对应的循环变量。
      </p>
      <div v-else class="conditions-list">
        <el-select
          v-if="breakConditions.length > 1"
          :model-value="formData.logical_operator || 'and'"
          aria-label="多条件逻辑"
          size="small"
          :disabled="!canEdit('data.logical_operator')"
          @change="updateField('data.logical_operator', $event)"
        >
          <el-option label="全部满足才退出 (AND)" value="and" />
          <el-option label="任一满足就退出 (OR)" value="or" />
        </el-select>
        <div v-for="(cond, idx) in breakConditions" :key="cond.id || idx" class="condition-row">
          <el-select
            :model-value="cond.variable_selector?.[1] ?? ''"
            placeholder="循环变量"
            aria-label="比较变量"
            size="small"
            :disabled="!canConditions"
            @change="setCondVariable(idx, $event)"
          >
            <el-option v-for="v in validVariables" :key="v.label" :label="v.label" :value="v.label" />
          </el-select>
          <el-select
            :model-value="canonicalOperator(cond.comparison_operator)"
            placeholder="比较"
            aria-label="比较方式"
            size="small"
            :disabled="!canConditions || !kind(cond)"
            @change="changeOperator(idx, $event)"
          >
            <el-option v-for="op in comparisons(kind(cond))" :key="op.value" :label="op.label" :value="op.value" />
          </el-select>
          <ConditionValue
            v-if="usesValue(cond.comparison_operator)"
            :kind="kind(cond)"
            :value="cond.value"
            :disabled="!canConditions || !kind(cond)"
            label="比较值"
            @change="editCondition(idx, { value: $event })"
          />
          <el-button
            type="danger"
            link
            size="small"
            :disabled="!canConditions"
            @click="
              updateField(
                'data.break_conditions',
                breakConditions.filter((_, i) => i !== idx)
              )
            "
          >
            <el-icon><Delete /></el-icon>
            删除
          </el-button>
          <p v-if="!kind(cond)" class="invalid wide form-tip">选择当前循环中已声明的变量。</p>
        </div>
      </div>
    </section>
    <div class="section-header">
      <h4>最大循环次数</h4>
      <el-input-number
        :model-value="formData.loop_count ?? 10"
        :min="1"
        :max="32"
        :precision="0"
        size="small"
        aria-label="最大循环次数"
        :disabled="!canEdit('data.loop_count')"
        @update:model-value="updateField('data.loop_count', $event)"
      />
    </div>
    <section>
      <div class="section-header">
        <h4>循环变量</h4>
        <el-button
          type="primary"
          link
          size="small"
          :disabled="!canVariables || loopVariables.length >= 12"
          @click="addLoopVariable"
        >
          <el-icon><Plus /></el-icon>
          添加变量
        </el-button>
      </div>
      <p v-if="!loopVariables.length" class="form-tip">用变量保存跨轮次的值，例如审校中的稿件和完成标记。</p>
      <div v-else class="variables-list">
        <div v-for="(item, idx) in loopVariables" :key="item.id || idx" class="variable-row">
          <el-input
            :model-value="item.label"
            placeholder="变量名"
            aria-label="变量名"
            size="small"
            :disabled="!canVariables"
            @update:model-value="rename(idx, $event)"
          />
          <el-select
            :model-value="item.var_type"
            placeholder="类型"
            size="small"
            aria-label="变量类型"
            :disabled="!canVariables"
            @change="changeType(idx, $event)"
          >
            <el-option label="文本 String" value="string" />
            <el-option label="数字 Number" value="number" />
            <el-option label="布尔 Boolean" value="boolean" />
          </el-select>
          <p v-if="labelError(item.label)" class="form-tip invalid wide">{{ labelError(item.label) }}</p>
          <el-select
            :model-value="item.value_type"
            size="small"
            aria-label="初值来源"
            :disabled="!canVariables"
            @change="
              editVariable(idx, {
                value_type: $event,
                value: $event === 'variable' ? ['', ''] : initialLiteral(item.var_type)
              })
            "
          >
            <el-option label="常量" value="constant" />
            <el-option label="上游变量" value="variable" />
          </el-select>
          <VariableSelector
            v-if="item.value_type === 'variable'"
            :source-nodes="sourceNodes ?? []"
            :model-value="pair(item.value)"
            :disabled="!canVariables"
            :accept-types="[item.var_type]"
            @update:model-value="editVariable(idx, { value: $event })"
          />
          <ConditionValue
            v-else
            :kind="item.var_type"
            :value="item.value"
            :disabled="!canVariables"
            label="初始值"
            @change="editVariable(idx, { value: $event })"
          />
          <el-button type="danger" link size="small" :disabled="!canVariables" @click="removeLoopVariable(idx)">
            <el-icon><Delete /></el-icon>
            删除
          </el-button>
        </div>
      </div>
      <p class="form-tip">每轮中用“变量赋值”写回新值。修改变量名或类型后，核对引用它的节点。</p>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { ElMessage } from 'element-plus'
import { Delete, Plus } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import ConditionValue from '../shared/ConditionValue.vue'
import { canonicalOperator, comparisons, exitSummary, initialLiteral, usesValue } from '../shared/conditions'
import {
  createDefaultLoopVariable,
  createDefaultBreakCondition,
  type LoopVariable,
  type LoopBreakCondition
} from './loopTypes'

const props = withDefaults(
  defineProps<{
    formData: Record<string, any>
    updateField: (path: string, value: any) => void
    canEdit: (path: string) => boolean
    sourceNodes?: any[]
    nodeId?: string
  }>(),
  { nodeId: '' }
)

const loopVariables = computed<LoopVariable[]>(() => props.formData.loop_variables ?? [])
const breakConditions = computed<LoopBreakCondition[]>(() => props.formData.break_conditions ?? [])
const canVariables = computed(() => props.canEdit('data.loop_variables'))
const canConditions = computed(() => props.canEdit('data.break_conditions'))
const summary = computed(() =>
  exitSummary(
    breakConditions.value,
    props.formData.logical_operator,
    props.formData.loop_count ?? 10,
    Object.fromEntries(loopVariables.value.map((v) => [v.label, v.var_type]))
  )
)
const validVariables = computed(() => loopVariables.value.filter((v) => !labelError(v.label)))
const kind = (c: LoopBreakCondition) =>
  loopVariables.value.find((v) => v.label === c.variable_selector?.[1])?.var_type
const pair = (value: unknown): [string, string] => (Array.isArray(value) ? [value[0], value[1]] : ['', ''])

function labelError(label: string) {
  if (!/^[A-Za-z_][A-Za-z0-9_-]{0,63}$/.test(label)) return '请用字母或下划线开头，可包含数字与短横线。'
  if (['index', 'loop_round', 'exit', '__proto__', 'prototype', 'constructor'].includes(label))
    return '此名称已用于记录循环状态，请换一个。'
  return loopVariables.value.filter((v) => v.label === label).length > 1 ? '变量名不能重复。' : ''
}
function addLoopVariable() {
  let count = loopVariables.value.length + 1
  while (loopVariables.value.some((v) => v.label === 'var' + count)) count++
  props.updateField('data.loop_variables', [
    ...loopVariables.value,
    createDefaultLoopVariable({ label: 'var' + count })
  ])
}
function editVariable(index: number, patch: Partial<LoopVariable>) {
  if (!canVariables.value) return
  props.updateField(
    'data.loop_variables',
    loopVariables.value.map((v, i) => (i === index ? { ...v, ...patch } : v))
  )
}
function rename(index: number, label: string) {
  const previous = loopVariables.value[index].label
  // 未获准修改终止条件时不联动改写。避免重复变量名导致另一项的引用被挪走。
  if (
    canConditions.value &&
    loopVariables.value.filter((v) => v.label === previous).length === 1 &&
    breakConditions.value.some((c) => c.variable_selector?.[1] === previous)
  ) {
    props.updateField(
      'data.break_conditions',
      breakConditions.value.map((c) =>
        c.variable_selector?.[1] === previous ? { ...c, variable_selector: [props.nodeId, label] } : c
      )
    )
  }
  editVariable(index, { label })
}
function removeLoopVariable(index: number) {
  if (breakConditions.value.some((c) => c.variable_selector?.[1] === loopVariables.value[index].label)) {
    ElMessage.info('退出条件正在引用这个变量，请先更换条件中的变量。')
    return
  }
  props.updateField(
    'data.loop_variables',
    loopVariables.value.filter((_, i) => i !== index)
  )
}
function changeType(index: number, type: LoopVariable['var_type']) {
  const row = loopVariables.value[index]
  editVariable(index, { var_type: type, value: row.value_type === 'variable' ? ['', ''] : initialLiteral(type) })
  if (canConditions.value && breakConditions.value.some((c) => c.variable_selector?.[1] === row.label)) {
    props.updateField(
      'data.break_conditions',
      breakConditions.value.map((c) =>
        c.variable_selector?.[1] === row.label
          ? {
              ...c,
              varType: type,
              comparison_operator: '=',
              value: type === 'boolean' ? 'true' : initialLiteral(type)
            }
          : c
      )
    )
  }
}
function addBreakCondition() {
  const first = validVariables.value[0]
  if (!first) return
  const next = createDefaultBreakCondition(props.nodeId, first.label, first.var_type)
  props.updateField('data.break_conditions', [...breakConditions.value, next])
}
function editCondition(index: number, patch: Partial<LoopBreakCondition>) {
  if (!canConditions.value) return
  props.updateField(
    'data.break_conditions',
    breakConditions.value.map((c, i) => (i === index ? { ...c, ...patch } : c))
  )
}
function setCondVariable(index: number, label: string) {
  const type = loopVariables.value.find((v) => v.label === label)?.var_type
  editCondition(index, {
    variable_selector: [props.nodeId, label],
    varType: type,
    comparison_operator: '=',
    value: type === 'boolean' ? 'true' : initialLiteral(type)
  })
}
function changeOperator(index: number, op: string) {
  const current = breakConditions.value[index]
  editCondition(index, {
    comparison_operator: op,
    value: usesValue(op) ? (current.value ?? initialLiteral(kind(current))) : ''
  })
}
</script>

<style scoped>
.loop-config {
  margin-top: 8px;
  display: grid;
  gap: 18px;
}
.explanation {
  background: var(--practice-paper);
  border: 1px solid var(--practice-rule);
  border-radius: 9px;
  padding: 11px 12px;
  line-height: 1.6;
  overflow-wrap: anywhere;
  color: var(--practice-deep);
  font-size: 13px;
}
.explanation p {
  margin: 4px 0 0;
}
.explanation p:last-child,
.form-tip {
  font-size: 12px;
  color: var(--student-muted);
  line-height: 1.6;
}
.section-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--config-gap-sm);
  margin-bottom: 8px;
}
.section-header h4 {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
}
.variables-list,
.conditions-list {
  display: grid;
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
.variable-row > :deep(.el-button),
.condition-row > :deep(.el-button) {
  grid-column: 2;
  justify-self: end;
}
.loop-config :deep(.el-select),
.loop-config :deep(.el-input) {
  min-width: 0;
  width: 100%;
}
.wide {
  grid-column: 1/-1;
}
.invalid {
  color: var(--status-fail-color);
  margin: 0;
}
</style>
