<template>
  <div class="if-else-node-config">
    <p class="form-tip">与 Dify 一致：IF 为第一个分支（case_id: true），可添加 ELIF 分支；不满足任何分支时走 ELSE。</p>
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
            :disabled="!canEdit('data.cases')"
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
                :source-nodes="sourceNodes"
                @change="onSelectorChange(caseIndex, condIndex, $event)"
              />
            </div>
            <div class="field-inline">
              <span class="field-label">比较</span>
              <el-select
                v-model="cond.comparison_operator"
                :disabled="!canEdit('data.cases')"
                placeholder="运算符"
                style="flex: 1; min-width: 120px"
                @change="emitCases"
              >
                <el-option label="等于 (is)" value="is" />
                <el-option label="不等于 (is not)" value="is not" />
                <el-option label="包含 (contains)" value="contains" />
                <el-option label="不包含 (not contains)" value="not contains" />
                <el-option label="为空 (empty)" value="empty" />
                <el-option label="不为空 (not empty)" value="not empty" />
                <el-option label="大于 (>)" value=">" />
                <el-option label="小于 (<)" value="<" />
                <el-option label="大于等于 (≥)" value="≥" />
                <el-option label="小于等于 (≤)" value="≤" />
              </el-select>
            </div>
            <div v-if="!isValueEmptyOperator(cond.comparison_operator)" class="field-inline">
              <span class="field-label">比较值</span>
              <el-input
                v-model="cond.value"
                :disabled="!canEdit('data.cases')"
                placeholder="值"
                size="small"
                @change="emitCases"
              />
            </div>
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
        :disabled="!canEdit('data.cases')"
        @click="addCase"
      >
        + ELIF
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch, computed } from 'vue'
import VariableSelector from '../../VariableSelector.vue'

function genId() {
  return crypto.randomUUID()
}

type LocalCondition = {
  _id: string
  variable_selector: [string, string]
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
      const caseId = idx === 0 ? 'true' : (c.case_id || genId())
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
          comparison_operator: cond.comparison_operator || 'is',
          value: cond.value != null ? String(cond.value) : ''
        }))
      }
    })
  },
  { immediate: true, deep: true }
)

const canEdit = (path: string) => props.canEdit(path)

function isValueEmptyOperator(op: string) {
  return op === 'empty' || op === 'not empty' || op === 'null' || op === 'not null' || op === 'exists' || op === 'not exists'
}

function toDifyCondition(c: LocalCondition) {
  return {
    id: c._id,
    varType: 'string',
    variable_selector: c.variable_selector,
    comparison_operator: c.comparison_operator || 'is',
    value: isValueEmptyOperator(c.comparison_operator) ? undefined : c.value
  }
}

function emitCases() {
  const cases = casesList.value.map((item, idx) => ({
    ...(idx === 0 ? { id: 'true' } : {}),
    case_id: idx === 0 ? 'true' : item.case_id,
    logical_operator: item.logical_operator,
    conditions: item.conditions.map(toDifyCondition)
  }))
  props.updateField('data.cases', cases)
}

function addCondition(caseIndex: number) {
  if (!canEdit('data.cases')) return
  const list = casesList.value[caseIndex].conditions
  list.push({
    _id: genId(),
    variable_selector: ['', ''],
    comparison_operator: 'is',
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

function onSelectorChange(caseIndex: number, condIndex: number, val: [string, string]) {
  casesList.value[caseIndex].conditions[condIndex].variable_selector =
    Array.isArray(val) && val.length >= 2 ? [val[0], val[1]] : ['', '']
  emitCases()
}
</script>

<style scoped>
.if-else-node-config {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 8px 0;
}
.case-block {
  padding: 12px;
  border-radius: 8px;
  border: 1px solid #e5e7eb;
  background: #f9fafb;
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.case-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.case-label {
  font-size: 13px;
  font-weight: 600;
  color: #374151;
}
.section {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.section-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.section .field-label {
  font-size: 12px;
  color: #6b7280;
}
.variables-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.condition-row {
  padding: 8px;
  border-radius: 6px;
  border: 1px solid #e2e8f0;
  background: #fff;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.field-inline {
  display: flex;
  align-items: center;
  gap: 8px;
}
.field-label {
  flex-shrink: 0;
  width: 54px;
  font-size: 12px;
  color: #6b7280;
}
.row-actions {
  display: flex;
  justify-content: flex-end;
}
.empty-variables {
  padding: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  border-radius: 6px;
  background: #f8fafc;
  border: 1px dashed #e2e8f0;
}
</style>
