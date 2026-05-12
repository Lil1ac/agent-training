<template>
  <StepCardFrame
    :step="step"
    type-label="条件分支"
    :title="step.title || '条件分支'"
    card-class="edp-card--ifelse"
  >
    <div class="edp-ifelse-section">
      <!-- 教学用：先展示「所有分支选项」，再展示推理过程 -->
      <div v-if="conditionResults.length" class="edp-ifelse-block edp-ifelse-options-wrap">
        <span class="edp-ifelse-label">所有分支选项</span>
        <p class="edp-ifelse-hint">下方为本次分支的全部可选路径，执行时按顺序判定，命中则走向该分支。「是」「否」为内置分支；其余为工作流中新增的条件分支（系统内部用 ID 标识，此处以条件内容显示）。</p>
        <div class="edp-ifelse-options">
          <span
            v-for="(cr, idx) in conditionResults"
            :key="idx"
            class="edp-ifelse-option"
            :class="{ 'edp-ifelse-option--selected': isBranchSelected(cr) }"
          >
            {{ branchDisplayLabel(cr) }}
            <em v-if="isBranchSelected(cr)" class="edp-ifelse-option-tag">已走向</em>
          </span>
        </div>
      </div>

      <!-- 推理过程：条件取值 → 每个分支的内容与判定 → 最终走向与原因 -->
      <div v-if="conditionResults.length" class="edp-ifelse-block edp-ifelse-reasoning">
        <span class="edp-ifelse-label">推理过程</span>
        <ol class="edp-ifelse-steps">
          <li v-if="conditionsFromInput.length">
            <span class="edp-ifelse-step-num">1</span>
            <span class="edp-ifelse-step-title">条件取值</span>
            <div class="edp-ifelse-conditions">
              <div
                v-for="(c, i) in conditionsFromInput"
                :key="i"
                class="edp-ifelse-condition-row"
              >
                <span class="edp-ifelse-condition-text">{{ formatCondition(c) }}</span>
              </div>
            </div>
          </li>
          <li>
            <span class="edp-ifelse-step-num">{{ conditionsFromInput.length ? 2 : 1 }}</span>
            <span class="edp-ifelse-step-title">每个分支的内容与判定</span>
            <p class="edp-ifelse-step-desc">按顺序检查各分支条件，满足则走向该分支；均不满足则走向默认分支。</p>
            <div class="edp-ifelse-branches">
              <div
                v-for="(cr, idx) in conditionResults"
                :key="idx"
                class="edp-ifelse-branch"
                :class="{ 'edp-ifelse-branch--selected': isBranchSelected(cr) }"
              >
                <div class="edp-ifelse-branch-head">
                  <span class="edp-ifelse-branch-label">分支「{{ branchDisplayLabel(cr) }}」</span>
                  <span
                    class="edp-ifelse-branch-result"
                    :class="cr.final_result ? 'edp-ifelse-branch-result--yes' : 'edp-ifelse-branch-result--no'"
                  >
                    {{ cr.final_result ? '通过' : '未通过' }}
                  </span>
                  <em v-if="isBranchSelected(cr)" class="edp-ifelse-branch-tag">已走向</em>
                </div>
                <div class="edp-ifelse-branch-content">
                  <div class="edp-ifelse-branch-content-title">分支条件</div>
                  <div v-if="branchConditions(cr).length" class="edp-ifelse-branch-cond-list">
                    <template v-for="(cond, j) in branchConditions(cr)" :key="j">
                      <span class="edp-ifelse-branch-cond-desc">{{ formatBranchConditionDesc(cond) }}</span>
                      <span
                        v-if="cr.results && cr.results[j] !== undefined"
                        class="edp-ifelse-branch-cond-result"
                        :class="cr.results[j] ? 'edp-ifelse-branch-cond-result--yes' : 'edp-ifelse-branch-cond-result--no'"
                        :title="cr.results[j] ? '条件成立' : '条件不成立'"
                      >
                        {{ cr.results[j] ? '✓ 成立' : '✗ 不成立' }}
                      </span>
                    </template>
                  </div>
                </div>
                <div v-if="actualValueForExplain != null && branchConditions(cr).length" class="edp-ifelse-branch-why">
                  <span class="edp-ifelse-branch-why-label">判定原因：</span>
                  <span class="edp-ifelse-branch-why-text">{{ branchWhyText(cr) }}</span>
                </div>
              </div>
            </div>
          </li>
          <li v-if="selectedCaseId != null">
            <span class="edp-ifelse-step-num">{{ conditionsFromInput.length ? 3 : 2 }}</span>
            <span class="edp-ifelse-step-title">最终走向</span>
            <div class="edp-ifelse-outcome">
              <span class="edp-ifelse-outcome-value">{{ outcomeLabel }}</span>
            </div>
            <div v-if="reasonSummary" class="edp-ifelse-reason-summary">
              <span class="edp-ifelse-reason-summary-label">原因说明：</span>
              <span class="edp-ifelse-reason-summary-text">{{ reasonSummary }}</span>
            </div>
          </li>
        </ol>
      </div>

      <!-- 无 condition_results 时仍展示：条件、最终走向（不按步骤） -->
      <template v-else>
        <div v-if="conditionsFromInput.length" class="edp-ifelse-block">
          <span class="edp-ifelse-label">条件</span>
          <div class="edp-ifelse-conditions">
            <div v-for="(c, i) in conditionsFromInput" :key="i" class="edp-ifelse-condition-row">
              <span class="edp-ifelse-condition-text">{{ formatCondition(c) }}</span>
            </div>
          </div>
        </div>
        <div v-if="selectedCaseId != null" class="edp-ifelse-block">
          <span class="edp-ifelse-label">最终走向</span>
          <div class="edp-ifelse-outcome">
            <span class="edp-ifelse-outcome-value">{{ outcomeLabel }}</span>
          </div>
        </div>
      </template>

      <!-- 无结构化数据时回退 -->
      <template v-if="!conditionsFromInput.length && !conditionResults.length && selectedCaseId == null">
        <div v-if="conditionValue" class="edp-ifelse-block">
          <span class="edp-ifelse-label">条件结果</span>
          <pre class="edp-ifelse-value">{{ conditionValue }}</pre>
        </div>
        <div v-if="resultValue" class="edp-ifelse-block">
          <span class="edp-ifelse-label">分支</span>
          <pre class="edp-ifelse-value">{{ resultValue }}</pre>
        </div>
      </template>
      <div v-if="!conditionsFromInput.length && !conditionResults.length && selectedCaseId == null && !conditionValue && !resultValue" class="edp-ifelse-empty">(无输入输出)</div>
    </div>
  </StepCardFrame>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import StepCardFrame from './StepCardFrame.vue'
import { formatValueFull } from './shared'
import type { ParsedStep } from './shared'

const props = defineProps<{
  step: ParsedStep
}>()

const inp = computed(() => (props.step.inputs || {}) as Record<string, unknown>)
const out = computed(() => (props.step.outputs || {}) as Record<string, unknown>)
const processData = computed(() => (props.step.process_data || {}) as Record<string, unknown>)

/** inputs.conditions: [{ actual_value, comparison_operator, expected_value }] */
interface InputCondition {
  actual_value?: unknown
  comparison_operator?: string
  expected_value?: unknown
}
const conditionsFromInput = computed((): InputCondition[] => {
  const conds = inp.value.conditions
  if (!Array.isArray(conds)) return []
  return conds.map((c) => ({
    actual_value: (c as InputCondition).actual_value,
    comparison_operator: (c as InputCondition).comparison_operator,
    expected_value: (c as InputCondition).expected_value,
  }))
})

/** process_data.condition_results */
interface ConditionResultItem {
  final_result?: boolean
  group?: { case_id?: string; conditions?: unknown[]; logical_operator?: string }
  results?: boolean[]
}
const conditionResults = computed((): ConditionResultItem[] => {
  const arr = processData.value.condition_results
  if (!Array.isArray(arr)) return []
  return arr as ConditionResultItem[]
})

/** outputs.selected_case_id */
const selectedCaseId = computed(() => {
  const v = out.value.selected_case_id
  if (v === undefined || v === null) return null
  return String(v)
})

/** 最终走向的展示文案（内置是/否 或 自定义分支的条件描述，便于教学） */
const outcomeLabel = computed(() => {
  const id = selectedCaseId.value
  if (id == null) return '—'
  if (id === 'true') return '是'
  if (id === 'false') return '否'
  const cr = conditionResults.value.find((r) => r.group?.case_id === id)
  if (cr) return branchDisplayLabel(cr)
  return id
})

function formatCondition(c: InputCondition): string {
  const actual = c.actual_value != null ? formatValueFull(c.actual_value) : '—'
  const op = (c.comparison_operator as string) || '?'
  const expected = c.expected_value != null ? formatValueFull(c.expected_value) : '—'
  return `实际值 ${actual} ${op} 期望值 ${expected}`
}

/** 是否为由系统生成的 UUID（自定义分支） */
function isUuidCaseId(id: string | undefined): boolean {
  if (!id || id === 'true' || id === 'false') return false
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)
}

/** 面向展示的分支名称：内置「是/否」直接显示，UUID 分支用条件内容代替，便于教学 */
function branchDisplayLabel(cr: ConditionResultItem): string {
  const id = cr.group?.case_id
  if (id === 'true') return '是'
  if (id === 'false') return '否'
  if (isUuidCaseId(id)) {
    const conds = branchConditions(cr)
    if (conds.length > 0) return formatBranchConditionDesc(conds[0])
    return '自定义分支'
  }
  return id ?? '分支'
}

function branchConditions(cr: ConditionResultItem): unknown[] {
  const list = cr.group?.conditions
  return Array.isArray(list) ? list : []
}

/** 运算符中文说明，便于教学 */
const operatorDesc: Record<string, string> = {
  is: '等于',
  'is not': '不等于',
  contains: '包含',
  'not contains': '不包含',
  'starts with': '以…开头',
  'ends with': '以…结尾',
  empty: '为空',
  'not empty': '不为空',
  'greater than': '大于',
  'less than': '小于',
  'greater than or equal to': '大于等于',
  'less than or equal to': '小于等于',
}

/** 分支条件的可读描述：如「变量 等于 666」 */
function formatBranchConditionDesc(cond: unknown): string {
  if (cond == null) return '—'
  const c = cond as Record<string, unknown>
  const opKey = c.comparison_operator != null ? String(c.comparison_operator) : ''
  const opDesc = operatorDesc[opKey] || opKey || '?'
  const val = c.value != null ? formatValueFull(c.value) : '—'
  return `变量 ${opDesc} ${val}`
}

/** 当前参与比较的实际取值（用于每个分支的「判定原因」） */
const actualValueForExplain = computed(() => {
  if (conditionsFromInput.value.length > 0 && conditionsFromInput.value[0].actual_value !== undefined) {
    return formatValueFull(conditionsFromInput.value[0].actual_value)
  }
  return null
})

/** 单个分支的判定原因说明，便于学生理解「为什么未通过/通过」 */
function branchWhyText(cr: ConditionResultItem): string {
  const actual = actualValueForExplain.value
  const conds = branchConditions(cr)
  if (conds.length === 0) return cr.final_result ? '条件满足' : '条件不满足'
  const parts: string[] = []
  conds.forEach((cond, j) => {
    const c = cond as Record<string, unknown>
    const expected = c.value != null ? formatValueFull(c.value) : '—'
    const passed = cr.results?.[j]
    if (actual != null) {
      parts.push(`实际取值 ${actual}，与期望值 ${expected} 比较：${passed ? '相等，成立' : '不相等，不成立'}`)
    } else {
      parts.push(`期望 ${expected}：${passed ? '成立' : '不成立'}`)
    }
  })
  return parts.join('；') + (cr.final_result ? ' → 该分支通过' : ' → 该分支未通过')
}

/** 最终走向的原因说明：为什么走到了当前分支 */
const reasonSummary = computed(() => {
  const outcome = outcomeLabel.value
  if (!conditionResults.value.length) return ''
  const passedLabels: string[] = []
  const failedLabels: string[] = []
  conditionResults.value.forEach((cr) => {
    const label = branchDisplayLabel(cr)
    const conds = branchConditions(cr)
    const condDesc = conds.length > 0
      ? formatBranchConditionDesc(conds[0])
      : '条件'
    const text = label === condDesc ? `「${label}」` : `「${label}」(${condDesc})`
    if (cr.final_result) passedLabels.push(text)
    else failedLabels.push(text)
  })
  if (passedLabels.length > 0) {
    return `${passedLabels.join('、')} 分支条件成立，因此走向该分支。`
  }
  return `上述分支条件均未成立（${failedLabels.join('、')}），因此走向默认分支「${outcome}」。`
})

function isBranchSelected(cr: ConditionResultItem): boolean {
  const id = selectedCaseId.value
  if (id == null) return false
  const caseId = cr.group?.case_id
  return caseId != null && String(caseId) === id
}

/** 兼容旧版：无 process_data 时显示原始 condition_result / result */
const conditionValue = computed(() =>
  inp.value.condition_result !== undefined ? formatValueFull(inp.value.condition_result) : ''
)
const resultValue = computed(() =>
  out.value.result !== undefined ? formatValueFull(out.value.result) : ''
)
</script>

<style scoped>
.edp-ifelse-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-ifelse-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-ifelse-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--panel-muted);
  text-transform: uppercase;
  letter-spacing: 0.05em;
}

.edp-ifelse-value {
  margin: 0;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  line-height: 1.5;
  color: var(--text-color);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 400px;
  overflow-y: auto;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--panel-border);
  padding: 10px 12px;
}

.edp-ifelse-empty {
  color: var(--panel-muted);
  font-size: 13px;
}

.edp-ifelse-conditions {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.edp-ifelse-condition-row {
  font-size: 13px;
  color: var(--text-color);
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--card-border);
}

.edp-ifelse-condition-text {
  font-family: ui-monospace, monospace;
}

.edp-ifelse-branches {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.edp-ifelse-branch {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--panel-bg);
  border: 1px solid var(--card-border);
}

.edp-ifelse-branch--selected {
  background: #f0fdf4;
  border-color: #22c55e;
  box-shadow: 0 0 0 1px var(--status-success-border);
}

.edp-ifelse-branch-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 6px;
}

.edp-ifelse-branch-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-color);
}

.edp-ifelse-branch-result {
  font-size: 12px;
  padding: 2px 6px;
  border-radius: 4px;
}

.edp-ifelse-branch-result--yes {
  color: #15803d;
  background: #dcfce7;
}

.edp-ifelse-branch-result--no {
  color: #b91c1c;
  background: #fee2e2;
}

.edp-ifelse-branch-tag {
  font-size: 10px;
  font-style: normal;
  color: #15803d;
  margin-left: 4px;
}

.edp-ifelse-branch-conditions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  font-size: 12px;
  color: var(--text-color-secondary);
}

.edp-ifelse-branch-cond {
  font-family: ui-monospace, monospace;
}

.edp-ifelse-branch-cond-result {
  font-size: 11px;
}

.edp-ifelse-branch-cond-result--yes {
  color: #15803d;
}

.edp-ifelse-branch-cond-result--no {
  color: #b91c1c;
}

.edp-ifelse-outcome {
  padding: 10px 12px;
  border-radius: 8px;
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
}

.edp-ifelse-outcome-value {
  font-size: 13px;
  font-weight: 600;
  color: #15803d;
}

/* 所有分支选项（教学用） */
.edp-ifelse-options-wrap {
  background: linear-gradient(180deg, var(--panel-bg) 0%, var(--panel-bg) 100%);
  border: 1px solid var(--card-border);
  border-radius: 12px;
  padding: 14px 16px;
  box-shadow: var(--card-shadow);
}

.edp-ifelse-hint {
  margin: 0 0 10px 0;
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.5;
}

.edp-ifelse-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.edp-ifelse-option {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 8px 14px;
  font-size: 13px;
  color: var(--text-color-secondary);
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-fill-color);
  border-radius: 8px;
}

.edp-ifelse-option--selected {
  color: #15803d;
  background: linear-gradient(135deg, #dcfce7 0%, #bbf7d0 100%);
  border-color: #22c55e;
  font-weight: 600;
  box-shadow: 0 1px 2px var(--status-success-border);
}

.edp-ifelse-option-tag {
  font-size: 10px;
  font-style: normal;
  color: #15803d;
  margin-left: 4px;
}

/* 推理过程步骤 */
.edp-ifelse-reasoning {
  background: linear-gradient(180deg, #fafaf9 0%, #f5f5f4 100%);
  border: 1px solid #e7e5e4;
  border-radius: 12px;
  padding: 16px 18px;
  box-shadow: var(--card-shadow);
}

.edp-ifelse-steps {
  margin: 0;
  padding-left: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.edp-ifelse-steps > li {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  gap: 8px 12px;
}

.edp-ifelse-step-num {
  flex-shrink: 0;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  color: #15803d;
  background: #dcfce7;
  border-radius: 50%;
}

.edp-ifelse-step-title {
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-color-secondary);
}

.edp-ifelse-step-desc {
  margin: 4px 0 8px 0;
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.5;
  width: 100%;
  margin-left: 30px;
}

.edp-ifelse-branch-content {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px solid var(--el-fill-color-light);
}

.edp-ifelse-branch-content-title {
  font-size: 11px;
  font-weight: 600;
  color: var(--text-color-secondary);
  margin-bottom: 4px;
}

.edp-ifelse-branch-cond-list {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 12px;
  font-size: 12px;
  color: var(--text-color);
}

.edp-ifelse-branch-cond-desc {
  font-family: ui-monospace, monospace;
}

.edp-ifelse-branch-why {
  margin-top: 8px;
  padding: 6px 10px;
  border-radius: 6px;
  background: var(--panel-bg);
  border: 1px solid var(--card-border);
  font-size: 12px;
  color: var(--text-color-secondary);
  line-height: 1.5;
}

.edp-ifelse-branch-why-label {
  font-weight: 600;
  color: var(--text-color-secondary);
  margin-right: 4px;
}

.edp-ifelse-branch-why-text {
  color: var(--text-color);
}

.edp-ifelse-reason-summary {
  margin-top: 10px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #f0fdf4;
  border: 1px solid #bbf7d0;
  font-size: 12px;
  color: #166534;
  line-height: 1.6;
  width: 100%;
  margin-left: 30px;
}

.edp-ifelse-reason-summary-label {
  font-weight: 600;
  margin-right: 4px;
}

.edp-ifelse-reason-summary-text {
  color: #15803d;
}

.edp-ifelse-reasoning .edp-ifelse-conditions,
.edp-ifelse-reasoning .edp-ifelse-branches {
  margin-top: 4px;
}

.edp-ifelse-reasoning .edp-ifelse-steps > li {
  align-items: flex-start;
}

.edp-ifelse-reasoning .edp-ifelse-steps > li > .edp-ifelse-conditions,
.edp-ifelse-reasoning .edp-ifelse-steps > li > .edp-ifelse-branches,
.edp-ifelse-reasoning .edp-ifelse-steps > li > .edp-ifelse-outcome {
  width: 100%;
  margin-left: 30px;
}
</style>
