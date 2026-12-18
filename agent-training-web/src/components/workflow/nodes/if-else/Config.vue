<template>
  <div class="if-else-node-config">
    <p class="form-tip">按顺序匹配 IF 和 ELIF 分支，均未命中时走 ELSE。</p>
    <div v-for="(caseItem, caseIndex) in casesList" :key="caseItem._caseId" class="case-block">
      <div class="case-header">
        <span class="case-label">{{ caseIndex === 0 ? 'IF' : `ELIF ${caseIndex}` }}</span>
        <el-button
          v-if="caseIndex > 0"
          type="danger"
          link
          size="small"
          :disabled="!canEdit('data.cases')"
          @click="removeCase(caseIndex)"
        >
          移除
        </el-button>
      </div>
      <div class="section">
        <span class="field-label">条件逻辑</span>
        <el-select
          v-model="caseItem.logical_operator"
          :disabled="!canEdit('data.cases')"
          placeholder="多条件组合"
          style="width: 100%"
          @change="emitCases"
        >
          <el-option label="全部满足 (AND)" value="and" />
          <el-option label="满足其一 (OR)" value="or" />
        </el-select>
      </div>
      <div class="section">
        <div class="section-header">
          <span class="field-label">条件</span>
          <el-button
            type="primary"
            link
            size="small"
            :disabled="!canEdit('data.cases') || caseItem.conditions.length >= 12"
            @click="addCondition(caseIndex)"
          >
            添加条件
          </el-button>
        </div>
        <div v-if="caseItem.conditions.length === 0" class="empty-variables">
          暂无条件，点击「添加条件」配置变量比较。
        </div>
        <div v-else class="variables-list">
          <div
            v-for="(cond, condIndex) in caseItem.conditions"
            :key="cond._id"
            class="condition-row"
          >
            <div class="field-inline">
              <span class="field-label">变量</span>
              <VariableSelector
                v-model="cond.variable_selector"
                :source-nodes="sourceNodes" :disabled="!canEdit('data.cases')"
                :accept-types="['string','number','boolean','array[string]','array[number]','array[boolean]','array[object]']"
                @change="(val, variableType) => onSelectorChange(caseIndex, condIndex, val, variableType)"
              />
            </div>
            <div class="field-inline">
              <span class="field-label">比较</span>
              <el-select
                v-model="cond.comparison_operator"
                :disabled="!canEdit('data.cases')"
                placeholder="运算符"
                class="field-control"
                @change="emitCases"
              >
                <el-option v-for="op in comparisons(conditionType(cond))" :key="op.value" :label="op.label" :value="op.value" />
              </el-select>
            </div>
            <div v-if="usesValue(cond.comparison_operator)" class="field-inline">
              <span class="field-label">比较值</span>
              <ConditionValue label="比较值" :value="cond.value" :kind="conditionType(cond)"
                :disabled="!canEdit('data.cases')" @change="setValue(cond,$event)" />
            </div>
            <p v-if="constantCondition(cond.comparison_operator, cond.value)" role="alert" class="condition-warning">
              {{ constantCondition(cond.comparison_operator, cond.value) }}
            </p>
            <div class="row-actions">
              <el-button
                type="danger"
                link
                size="small"
                :disabled="!canEdit('data.cases')"
                @click="removeCondition(caseIndex, condIndex)"
              >
                删除
              </el-button>
            </div>
          </div>
        </div>
      </div>
    </div>
    <div class="section">
      <el-button
        type="primary"
        link
        :disabled="!canEdit('data.cases') || casesList.length >= 8"
        @click="addCase"
      >
        <el-icon><Plus /></el-icon>
        添加 ELIF
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import { Plus } from '@element-plus/icons-vue'
import VariableSelector from '../../VariableSelector.vue'
import type { VariableGroup } from '../../composables/usePromptVariableGroups'
import { canonicalOperator, comparisons, constantCondition, initialLiteral, usesValue } from '../shared/conditions'
import ConditionValue from '../shared/ConditionValue.vue'
import { randomUUID } from '@/utils/uuid'

function genId() {
  return randomUUID()
}

type LocalCondition = {
  _id: string
  variable_selector: [string, string]
  varType?: string
  comparison_operator: string
  value: string
}

type LocalCase = {
  _caseId: string
  case_id: string
  logical_operator: string
  conditions: LocalCondition[]
}

const props = defineProps<{
  formData: Record<string, any>
  updateField: (path: string, value: any) => void
  canEdit: (path: string) => boolean
  sourceNodes: any[]
  variableGroups?: VariableGroup[]
}>()

const casesList = ref<LocalCase[]>([])

const formData = computed(() => props.formData ?? {})

watch(
  formData,
  (fd) => {
    const cases = fd.cases
    if (!Array.isArray(cases) || cases.length === 0) {
      casesList.value = [{ _caseId: genId(), case_id: 'true', logical_operator: 'and', conditions: [] }]
      return
    }
    casesList.value = cases.map((c: any, idx: number) => {
      const caseId = c.case_id || (idx === 0 ? 'true' : genId())
      const conds = Array.isArray(c.conditions) ? c.conditions : []
      return {
        _caseId: c._caseId || c.case_id || genId(),
        case_id: caseId,
        logical_operator: c.logical_operator === 'or' ? 'or' : 'and',
        conditions: conds.map((cond: any) => ({
          _id: cond.id || cond._id || genId(),
          variable_selector: Array.isArray(cond.variable_selector) && cond.variable_selector.length >= 2
            ? [String(cond.variable_selector[0]), String(cond.variable_selector[1])]
            : ['', ''],
          varType: cond.varType,
          comparison_operator: canonicalOperator(cond.comparison_operator || 'is'),
          value: cond.value != null ? String(cond.value) : ''
        }))
      }
    })
  },
  { immediate: true, deep: true }
)

const canEdit = (path: string) => props.canEdit(path)

function conditionType(cond: LocalCondition) {
  const [id, field] = cond.variable_selector
  const current = props.variableGroups?.find(g => g.id === id)?.options.find(v => v.value === field)
  return (current?.type || cond.varType || 'string').toLowerCase()
}

function setValue(cond:LocalCondition, value:string){
  cond.value=value
  emitCases()
}

function toCondition(c: LocalCondition) {
  return {
    id: c._id,
    varType: conditionType(c),
    variable_selector: c.variable_selector,
    comparison_operator: c.comparison_operator || 'is',
    value: usesValue(c.comparison_operator) ? c.value : undefined
  }
}

function emitCases() {
  const cases = casesList.value.map((item, idx) => ({
    ...(idx === 0 ? { id: item.case_id } : {}),
    case_id: item.case_id,
    logical_operator: item.logical_operator,
    conditions: item.conditions.map(toCondition)
  }))
  props.updateField('data.cases', cases)
}

function addCondition(caseIndex: number) {
  if (!canEdit('data.cases')) return
  const list = casesList.value[caseIndex].conditions
  list.push({
    _id: genId(),
    variable_selector: ['', ''],
    varType: 'string',
    comparison_operator: '=',
    value: ''
  })
  emitCases()
}

function removeCondition(caseIndex: number, condIndex: number) {
  if (!canEdit('data.cases')) return
  casesList.value[caseIndex].conditions.splice(condIndex, 1)
  emitCases()
}

function addCase() {
  if (!canEdit('data.cases')) return
  const newCaseId = genId()
  casesList.value.push({
    _caseId: newCaseId,
    case_id: newCaseId,
    logical_operator: 'and',
    conditions: []
  })
  emitCases()
}

function removeCase(caseIndex: number) {
  if (!canEdit('data.cases') || caseIndex <= 0) return
  casesList.value.splice(caseIndex, 1)
  emitCases()
}

function onSelectorChange(caseIndex: number, condIndex: number, val: [string, string], variableType?: string) {
  const cond = casesList.value[caseIndex]?.conditions[condIndex]
  if (cond) {
    cond.variable_selector = Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : ['', '']
    const type = (variableType || 'string').toLowerCase()
    const operators = comparisons(type)
    if (!operators.some(op=>op.value === cond.comparison_operator)) {
      cond.comparison_operator = operators[0]?.value ?? '='
    }
    if (cond.varType !== type) cond.value = type === 'boolean' ? 'true' : initialLiteral(type)
    cond.varType = type
  }
  emitCases()
}
</script>

<style scoped>
.if-else-node-config {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-lg);
}
.form-tip {
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  margin: 0 0 var(--config-gap-sm) 0;
  line-height: 1.5;
}
.case-block {
  padding: var(--config-section-padding);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
  background: var(--config-section-bg);
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-md);
}
.case-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.case-label {
  font-size: var(--config-title-size);
  font-weight: var(--config-title-weight);
  color: var(--config-title-color);
}
.section {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.section .field-label {
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}
.variables-list {
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}
.condition-row {
  padding: var(--config-gap-sm);
  border-radius: var(--config-section-radius);
  border: 1px solid var(--config-section-border);
  background: var(--config-panel-bg);
  display: flex;
  flex-direction: column;
  gap: var(--config-gap-sm);
}
.field-inline {
  display: flex;
  align-items: center;
  gap: var(--config-gap-sm);
  min-width: 0;
}
.field-inline > :last-child,
.field-control {
  flex: 1;
  min-width: 0;
}
.field-label {
  flex-shrink: 0;
  width: 54px;
  font-size: var(--config-label-size);
  color: var(--config-label-color);
}
.row-actions {
  display: flex;
  justify-content: flex-end;
}
.empty-variables {
  padding: var(--config-gap-sm);
  font-size: var(--config-tip-size);
  color: var(--config-tip-color);
  border-radius: var(--config-section-radius);
  background: var(--config-empty-bg);
  border: 1px dashed var(--config-empty-border);
}
.if-else-node-config .el-button .el-icon {
  margin-right: 4px;
}
.condition-warning {
  flex-basis: 100%;
  margin: 0;
  font-size: 12px;
  color: var(--status-fail-color);
}
</style>
