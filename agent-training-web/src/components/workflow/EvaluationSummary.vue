<template>
  <section class="evaluation-result" :aria-busy="loading">
    <el-skeleton v-if="loading && !result" :rows="3" animated />
    <template v-else-if="result">
      <div class="evaluation-result__hero" :data-status="result.status">
        <span class="evaluation-result__icon" aria-hidden="true">
          <el-icon><component :is="statusIcon" /></el-icon>
        </span>
        <div class="evaluation-result__verdict" role="status">
          <strong>{{ evaluationStatusLabels[result.status] }}</strong>
          <p v-if="message">{{ message }}</p>
        </div>
        <div v-if="hasCount" class="evaluation-result__count">
          <strong>{{ result.passedCases }}<span> / {{ result.totalCases }}</span></strong>
          <span>用例通过</span>
        </div>
      </div>

      <section v-if="!verdictOnly && result.checks?.length" class="evaluation-result__section" aria-label="检查结果">
        <h3>检查结果</h3>
        <ul>
          <li v-for="check in result.checks" :key="check.code">
            <el-tag effect="light" size="small" :type="evaluationTagType(check.status)">
              {{ checkLabels[check.status] }}
            </el-tag>
            <div>
              <strong v-if="check.label">{{ check.label }}</strong>
              <p>{{ check.message }}</p>
            </div>
          </li>
        </ul>
      </section>
      <section v-if="!verdictOnly && result.studentFeedback" class="evaluation-result__section evaluation-result__feedback">
        <h3>历史反馈</h3>
        <p>{{ result.studentFeedback }}</p>
      </section>
    </template>

    <el-alert v-if="failed" title="暂时无法读取评测结果" type="warning" :closable="false" show-icon />
    <div v-if="failed || canRefresh" class="evaluation-result__actions">
      <el-button :icon="Refresh" :loading="loading" @click="$emit('refresh')">
        {{ failed ? '重新加载' : '刷新结果' }}
      </el-button>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { CircleCheck, CircleClose, Clock, DocumentChecked, Refresh, Warning } from '@element-plus/icons-vue'
import type { EvaluationResult } from '@/api/labApi'
import { evaluationStatusLabels, evaluationTagType } from './composables/useEvaluationResult'

const props = defineProps<{ result: EvaluationResult | null; loading: boolean; failed: boolean; verdictOnly?: boolean }>()
defineEmits<{ refresh: [] }>()

const checkLabels = { PASSED: '通过', FAILED: '未通过', ERROR: '核验异常' }
const statusIcon = computed(() => {
  switch (props.result?.status) {
    case 'PASSED': return CircleCheck
    case 'FAILED': return CircleClose
    case 'ERROR': return Warning
    case 'PENDING':
    case 'RUNNING': return Clock
    default: return DocumentChecked
  }
})

const canRefresh = computed(() => {
  const status = props.result?.status
  return status === 'PENDING' || status === 'RUNNING' || status === 'ERROR'
})
const hasCount = computed(() => {
  const result = props.result
  return (result?.status === 'PASSED' || result?.status === 'FAILED') &&
    result.passedCases != null && result.totalCases != null
})

const message = computed(() => {
  switch (props.result?.status) {
    case 'NOT_SUBMITTED': return '提交后，系统会运行正式用例并自动判题。'
    case 'PENDING':
    case 'RUNNING': return '评测会在后台继续，可以关闭此面板。'
    case 'ERROR': return '这次评测未完成，刷新可查看最新结果。'
    case 'DISABLED': return '这份答卷没有配置自动判题。'
    default: return ''
  }
})
</script>

<style scoped>
.evaluation-result {
  display: grid;
  gap: 16px;
  color: var(--text-color);
}

.evaluation-result__hero {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  padding: 16px;
  border: 1px solid var(--card-border);
  border-radius: 12px;
  background: var(--surface-muted);
}

.evaluation-result__hero[data-status='PASSED'] {
  background: var(--exam-tint);
  border-color: var(--exam-tint-border);
}

.evaluation-result__icon {
  display: grid;
  place-items: center;
  flex: none;
  width: 38px;
  height: 38px;
  border: 1px solid var(--card-border);
  border-radius: 9px;
  background: var(--card-bg);
  color: var(--exam-accent);
  font-size: 20px;
}

.evaluation-result__hero[data-status='FAILED'] .evaluation-result__icon {
  color: var(--el-color-danger-dark-2);
}

.evaluation-result__hero[data-status='ERROR'] .evaluation-result__icon {
  color: var(--el-color-warning-dark-2);
}

.evaluation-result__verdict {
  flex: 1;
  min-width: 145px;
}

.evaluation-result__verdict strong {
  font-size: 18px;
  font-weight: 680;
}

.evaluation-result p {
  margin: 4px 0 0;
  color: var(--text-color-secondary);
  line-height: 1.55;
  overflow-wrap: anywhere;
}

.evaluation-result__count {
  display: grid;
  gap: 2px;
  flex: none;
  color: var(--text-color-secondary);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.evaluation-result__count strong {
  color: var(--text-color);
  font-size: 23px;
  line-height: 1;
}

.evaluation-result__count strong span {
  color: var(--text-color-secondary);
  font-size: 14px;
  font-weight: 500;
}

.evaluation-result__section h3 {
  margin: 0 0 8px;
  font-size: 14px;
  font-weight: 650;
}

.evaluation-result__section ul {
  list-style: none;
  padding: 0;
  margin: 0;
  border: 1px solid var(--card-border);
  border-radius: 10px;
}

.evaluation-result__section li {
  display: grid;
  grid-template-columns: 66px minmax(0, 1fr);
  align-items: start;
  gap: 8px;
  padding: 10px 12px;
}

.evaluation-result__section li + li {
  border-top: 1px solid var(--card-border);
}

.evaluation-result__section li .el-tag {
  justify-self: start;
}

.evaluation-result__section li p:first-child {
  margin-top: 0;
}

.evaluation-result__feedback {
  padding: 12px;
  border: 1px solid var(--card-border);
  border-radius: 10px;
  white-space: pre-wrap;
}

.evaluation-result__actions {
  display: flex;
  justify-content: flex-end;
}
</style>
