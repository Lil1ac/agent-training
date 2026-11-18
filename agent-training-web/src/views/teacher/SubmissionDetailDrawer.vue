<template>
  <el-drawer
    v-model="visible"
    title="提交详情"
    size="min(960px, 100vw)"
    append-to-body
    destroy-on-close
    @closed="emit('closed')"
  >
    <div v-loading="loading" class="submission-detail">
      <el-empty v-if="loadFailed" description="提交详情加载失败" :image-size="84">
        <el-button @click="loadDetail()">重试</el-button>
      </el-empty>
      <template v-else-if="detail">
        <header class="submission-summary">
          <div>
            <h2>{{ taskName }}</h2>
            <div class="submission-summary__meta">
              <span>{{ studentName }}</span>
              <span>{{ detail.mode === 'standard' ? '标准演练' : '自由实验' }}</span>
              <span v-if="detail.submittedAt">交卷于 {{ formatDateTime(detail.submittedAt) }}</span>
              <el-button v-if="detail.previousSubmittedRunId" link type="primary" :disabled="reviewLoading || retryingCaseIndex !== null"
                @click="submittedRunId = detail.previousSubmittedRunId">上一份交卷</el-button>
            </div>
            <div class="submission-summary__run-id">交卷运行 ID <code>{{ detail.submittedRunId }}</code></div>
          </div>
          <el-tag :type="getStatusTagType(detail.status)" effect="plain">运行{{ traceStatusLabel(detail.status) }}</el-tag>
        </header>

        <el-tabs v-model="activeTab" class="submission-tabs">
          <el-tab-pane label="工作流快照" name="graph">
            <div v-if="graph" class="submission-graph">
              <div class="submission-graph__canvas">
                <WorkflowCanvas :graph="graph" read-only @node-click="selectNode" @canvas-click="selectedNodeId = null" />
              </div>
              <aside v-if="selectedNode" class="submission-graph__node">
                <div class="submission-graph__node-head">
                  <h3>{{ selectedNode.data?.title || selectedNode.id }}</h3>
                  <el-button link type="primary" @click="selectedNodeId = null">关闭节点配置</el-button>
                </div>
                <pre>{{ formatJsonSafe(selectedNode.data) }}</pre>
              </aside>
            </div>
            <el-empty v-else description="未保存工作流快照" :image-size="84" />
          </el-tab-pane>

          <el-tab-pane label="输入 / 输出" name="data">
            <div class="submission-data">
              <section v-for="section in dataSections" :key="section.title" class="submission-data__section">
                <h3>{{ section.title }}</h3>
                <dl v-if="section.fields.length" class="submission-data__fields">
                  <div v-for="([name, value], index) in section.fields" :key="index">
                    <dt v-if="name">{{ name }}</dt>
                    <dd><pre>{{ formatFieldValue(value) }}</pre></dd>
                  </div>
                </dl>
                <p v-else class="submission-data__empty">{{ section.empty }}</p>
              </section>
            </div>
          </el-tab-pane>

          <el-tab-pane label="节点轨迹" name="trace" lazy>
            <ExecutionDetailPanel
              v-if="detail.auditDelivered && detail.trace"
              :key="detail.submittedRunId"
              :trace="detail.trace"
              :task-name="taskName"
              :dify-app-mode="detail.difyAppMode ?? undefined"
              :fetch-missing-snapshots="detail.auditDelivered"
            />
            <el-empty v-else :description="detail.auditDelivered ? '节点轨迹暂不可用' : '轨迹正在同步，落库后可回看'" :image-size="84">
              <el-button @click="loadDetail()">重新加载</el-button>
            </el-empty>
          </el-tab-pane>

          <el-tab-pane v-if="detail.mode === 'standard' && (evaluation?.status !== 'DISABLED' || activeTab === 'evaluation')"
            label="判题" name="evaluation" lazy>
            <div v-loading="evaluationLoading" class="submission-evaluation">
              <el-alert v-if="reviewConflict" :closable="false" type="warning" show-icon
                :title="hasFinalVerdict ? '这份答卷已完成复核。你的修改未保存，当前显示已保存的结论和反馈。' : '判题状态已更新，本次复核未保存。'" />
              <header v-if="evaluation" class="submission-evaluation__header">
                <el-tag :type="evaluationTagType(evaluation.status)">{{ evaluationStatusLabels[evaluation.status] }}</el-tag>
                <span v-if="evaluation.status === 'REVIEW_REQUIRED' && evaluation.totalCases != null">
                  共 {{ evaluation.totalCases }} 个用例
                </span>
                <span v-else-if="evaluation.passedCases != null && evaluation.totalCases != null">
                  {{ evaluation.passedCases }} / {{ evaluation.totalCases }} 个用例通过
                </span>
                <el-button v-if="evaluation.status === 'PENDING' || evaluation.status === 'RUNNING'" size="small"
                  @click="refreshEvaluation">刷新结果</el-button>
              </header>
              <p v-if="evaluation?.reason">{{ evaluation.reason }}</p>
              <p v-if="evaluation?.reviewReason" class="submission-evaluation__note"><strong>复核意见（仅教师可见）</strong>{{ evaluation.reviewReason }}</p>
              <p v-if="evaluation?.studentFeedback" class="submission-evaluation__note"><strong>已给学生的反馈</strong>{{ evaluation.studentFeedback }}</p>
              <el-empty v-if="evaluationLoadFailed" description="判题详情加载失败" :image-size="84">
                <el-button @click="refreshEvaluation">重试</el-button>
              </el-empty>

              <section v-for="(item, index) in evaluation?.cases" :key="index" class="submission-evaluation__case">
                <header class="submission-evaluation__header">
                  <h3>{{ item.name }}</h3>
                  <el-tag size="small" :type="evaluationTagType(item.status)" effect="plain">{{ evaluationStatusLabels[item.status] }}</el-tag>
                  <el-button v-if="canRetryCase(index)" size="small" data-testid="retry-evaluation-case"
                    :data-case-index="index" :loading="retryingCaseIndex === index"
                    :disabled="reviewLoading || retryingCaseIndex !== null" @click="retryCase(index)">
                    重跑该用例
                  </el-button>
                </header>
                <dl class="submission-data__fields">
                  <div v-for="(value, label) in item.inputs" :key="label">
                    <dt>{{ isGenericEvaluation ? label : inputLabels[label] ?? label }}</dt>
                    <dd><pre>{{ formatFieldValue(value) }}</pre></dd>
                  </div>
                  <div v-if="item.output != null">
                    <dt>{{ isGenericEvaluation ? '实际输出' : isKnowledgeEvaluation ? '实际回答' : '实际纪要' }}</dt>
                    <dd><pre>{{ formatFieldValue(item.output) }}</pre></dd>
                  </div>
                  <div v-if="item.expectedFacts">
                    <dt>预期事实或回应</dt>
                    <dd><pre>{{ item.expectedFacts }}</pre></dd>
                  </div>
                  <div v-if="item.referenceText">
                    <dt>参考资料 <span v-if="item.referenceCitation">[{{ item.referenceCitation }}]</span></dt>
                    <dd><pre>{{ item.referenceText }}</pre></dd>
                  </div>
                </dl>
                <p v-if="item.reason">{{ item.reason }}</p>
                <h4 v-if="hasSemanticReview && item.checks?.length">规则检查</h4>
                <ul v-if="item.checks?.length" class="submission-evaluation__checks">
                  <li v-for="check in item.checks" :key="check.code">
                    <el-tag size="small" :type="evaluationTagType(check.status)" effect="plain">
                      {{ check.status === 'PASSED' ? '通过' : check.status === 'REVIEW_REQUIRED' ? '待核验' : '未通过' }}
                    </el-tag>
                    <span><strong v-if="check.label">{{ check.label }}　</strong>{{ check.message }}</span>
                  </li>
                </ul>
                <template v-if="item.evidence?.length">
                  <h4>{{ isGenericEvaluation ? '执行证据' : '检索证据' }}</h4>
                  <ul class="submission-evaluation__evidence">
                    <li v-for="(entry, evidenceIndex) in item.evidence" :key="evidenceIndex">
                      <strong v-if="entry.citation">[{{ entry.citation }}]</strong>
                      <pre>{{ entry.text }}</pre>
                    </li>
                  </ul>
                </template>
                <template v-if="item.judgments?.length">
                  <h4>模型建议与教师确认</h4>
                  <ul class="submission-evaluation__judgments">
                    <li v-for="(judgment, judgmentIndex) in item.judgments" :key="judgment.code">
                      <div class="submission-evaluation__header">
                        <strong>{{ judgmentLabel(judgment) }}</strong>
                        <el-tag size="small" :type="evaluationTagType(judgment.status)" effect="plain">
                          {{ modelAdviceLabel[judgment.status] }}
                        </el-tag>
                        <el-tag v-if="judgment.confirmedStatus" size="small" :type="evaluationTagType(judgment.confirmedStatus)">
                          {{ isOverride(judgment, judgment.confirmedStatus) ? '教师改判' : '教师确认' }}{{ judgment.confirmedStatus === 'PASSED' ? '通过' : '未通过' }}
                        </el-tag>
                      </div>
                      <p v-if="judgment.criterion">评审要求　{{ judgment.criterion }}</p>
                      <pre v-if="judgment.referenceText">{{ judgment.referenceText }}</pre>
                      <div v-if="judgment.message">
                        <strong>{{ judgment.status === 'REVIEW_REQUIRED' ? '待核验说明' : '模型理由' }}</strong>
                        <p>{{ judgment.message }}</p>
                      </div>
                      <div v-if="judgment.evidence">
                        <strong>依据原文</strong>
                        <pre>{{ judgment.evidence }}</pre>
                      </div>
                      <div v-if="isOverride(judgment, judgment.confirmedStatus)" class="submission-evaluation__note">
                        <strong>改判理由（仅教师可见）</strong>
                        <p>{{ judgment.overrideReason || '这份历史答卷未记录分项理由，可查看整卷复核意见。' }}</p>
                      </div>
                      <el-radio-group v-if="item.requiresReview && evaluation?.status === 'REVIEW_REQUIRED'"
                        :model-value="reviewedJudgments[index]?.[judgment.code]?.verdict"
                        :disabled="reviewLoading || retryingCaseIndex !== null"
                        :aria-label="`${item.name}·${judgmentLabel(judgment)}`"
                        @update:model-value="chooseJudgment(index, judgment.code, $event === 'PASSED' ? 'PASSED' : 'FAILED')">
                        <el-radio value="PASSED">通过</el-radio>
                        <el-radio value="FAILED">未通过</el-radio>
                      </el-radio-group>
                      <template v-if="item.requiresReview && evaluation?.status === 'REVIEW_REQUIRED' && isOverride(judgment, reviewedJudgments[index]?.[judgment.code]?.verdict)">
                        <label :for="`override-reason-${index}-${judgmentIndex}`">改判理由（仅教师可见）</label>
                        <el-input :id="`override-reason-${index}-${judgmentIndex}`" v-model="reviewedJudgments[index][judgment.code].overrideReason"
                          type="textarea" :rows="2" maxlength="1000" required
                          :disabled="reviewLoading || retryingCaseIndex !== null" />
                      </template>
                    </li>
                  </ul>
                </template>
              </section>

              <el-form v-if="evaluation?.status === 'REVIEW_REQUIRED'" label-position="top">
                <p v-if="hasSemanticReview && !semanticReviewsReady">请逐项确认语义判断后再提交复核。</p>
                <p v-else-if="!overrideReasonsReady">请填写每个改判项的理由。</p>
                <p v-else-if="hasSemanticReview && !canPassEvaluation && !canFailEvaluation">
                  {{ evaluation?.cases?.some((_, index) => canRetryCase(index))
                    ? '尚有用例缺少可核验的证据，请重跑待复核的用例。'
                    : '尚有用例缺少可核验的证据，暂不能确认评测结论。' }}
                </p>
                <el-form-item label="复核意见（仅教师可见）" for="grading-review-reason">
                  <el-input id="grading-review-reason" v-model="reviewReason" type="textarea" :rows="3" maxlength="1000" />
                </el-form-item>
                <el-form-item label="给学生的反馈（选填，学生可见）" for="grading-student-feedback">
                  <el-input id="grading-student-feedback" v-model="studentFeedback" type="textarea" :rows="2" maxlength="1000" />
                </el-form-item>
                <el-button v-if="!hasSemanticReview || canPassEvaluation"
                  type="primary" :loading="reviewLoading"
                  :disabled="!reviewReason.trim() || !overrideReasonsReady || !semanticReviewsReady || retryingCaseIndex !== null"
                  @click="reviewEvaluation(true)">
                  确认为通过
                </el-button>
                <el-button v-if="!hasSemanticReview || canFailEvaluation"
                  :disabled="!reviewReason.trim() || reviewLoading || !overrideReasonsReady || !semanticReviewsReady || retryingCaseIndex !== null"
                  @click="reviewEvaluation(false)">确认为未通过</el-button>
              </el-form>
            </div>
          </el-tab-pane>
        </el-tabs>
      </template>
    </div>
  </el-drawer>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { isAxiosError } from 'axios'
import type { ApiResponse } from '@/utils/request'
import labApi, { type EvaluationCaseReview, type EvaluationJudgment, type EvaluationStatus, type TeacherSubmissionDetail } from '@/api/labApi'
import ExecutionDetailPanel from '@/components/experiment-analysis/ExecutionDetailPanel.vue'
import { getGraphPayload } from '@/components/task-manage/graph/taskTemplateGraph'
import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import { evaluationStatusLabels, evaluationTagType, useEvaluationResult } from '@/components/workflow/composables/useEvaluationResult'
import { formatDateTime, formatJsonSafe, getStatusTagType, traceStatusLabel } from '@/utils/executionTraceFormat'

const visible = defineModel<boolean>({ required: true })
const submittedRunId = defineModel<string>('submittedRunId', { required: true })
defineProps<{
  taskName: string
  studentName: string
}>()
const emit = defineEmits<{ closed: []; evaluationChange: [id: string, status: EvaluationStatus] }>()

const detail = ref<TeacherSubmissionDetail | null>(null)
const activeTab = ref('graph')
const selectedNodeId = ref<string | null>(null)
const loading = ref(false)
const loadFailed = ref(false)
let activeRequest: AbortController | undefined
let reviewRequest: AbortController | undefined
let retryRequest: AbortController | undefined
const reviewReason = ref('')
const studentFeedback = ref('')
const reviewLoading = ref(false)
const reviewConflict = ref(false)
const retryingCaseIndex = ref<number | null>(null)
const inputLabels: Record<string, string> = { topic: '会议主题', decisions: '会议决定', actions: '后续待办', question: '测试问题' }
const judgmentLabels: Record<string, string> = { CORRECTNESS: '答案正确', COMPLETENESS: '要点完整', GROUNDEDNESS: '依据充分' }
const modelAdviceLabel = { PASSED: '建议通过', FAILED: '建议不通过', REVIEW_REQUIRED: '暂无可靠建议' }
type Verdict = NonNullable<EvaluationJudgment['confirmedStatus']>
const reviewedJudgments = ref<Record<number, Record<string, { verdict: Verdict; overrideReason: string }>>>({})
const evaluationRunId = computed(() => visible.value && detail.value?.mode === 'standard' ? detail.value.submittedRunId : '')
const {
  result: evaluation,
  loading: evaluationLoading,
  loadFailed: evaluationLoadFailed,
  refresh: refreshEvaluation
} = useEvaluationResult(evaluationRunId, labApi.getTeacherEvaluation)
const hasFinalVerdict = computed(() => evaluation.value?.status === 'PASSED' || evaluation.value?.status === 'FAILED')

const isKnowledgeEvaluation = computed(() => evaluation.value?.kind === 'KNOWLEDGE_QA')
const isGenericEvaluation = computed(() => evaluation.value?.kind === 'GENERIC')
const hasSemanticReview = computed(() => isKnowledgeEvaluation.value || isGenericEvaluation.value)
function judgmentLabel(judgment: EvaluationJudgment) {
  return judgment.label || (isKnowledgeEvaluation.value ? judgmentLabels[judgment.code] : undefined) || judgment.code
}
function isOverride(judgment: EvaluationJudgment, verdict?: Verdict) {
  return !!verdict && (judgment.status === 'PASSED' || judgment.status === 'FAILED') && verdict !== judgment.status
}
const semanticReviews = computed(() => (evaluation.value?.cases ?? []).flatMap((item, index) =>
  item.requiresReview ? [{ caseIndex: index, judgments: item.judgments ?? [] }] : []))
const semanticReviewsReady = computed(() => !hasSemanticReview.value || semanticReviews.value.every(item =>
  item.judgments.length > 0 && item.judgments.every(judgment => reviewedJudgments.value[item.caseIndex]?.[judgment.code])))
const overrideReasonsReady = computed(() => semanticReviews.value.every(item => item.judgments.every(judgment => {
  const decision = reviewedJudgments.value[item.caseIndex]?.[judgment.code]
  return !isOverride(judgment, decision?.verdict) || !!decision?.overrideReason.trim()
})))
const canPassEvaluation = computed(() => {
  const cases = evaluation.value?.cases ?? []
  return semanticReviewsReady.value && semanticReviews.value.length > 0 &&
    cases.length === evaluation.value?.totalCases &&
    cases.every(item => item.status === 'PASSED' || item.requiresReview) &&
    semanticReviews.value.every(item => item.judgments.every(judgment =>
      reviewedJudgments.value[item.caseIndex]?.[judgment.code]?.verdict === 'PASSED'))
})
const canFailEvaluation = computed(() => semanticReviewsReady.value &&
  semanticReviews.value.some(item => item.judgments.some(judgment =>
    reviewedJudgments.value[item.caseIndex]?.[judgment.code]?.verdict === 'FAILED')))

watch(evaluation, (result) => {
  if (result?.submittedRunId) emit('evaluationChange', result.submittedRunId, result.status)
})

function chooseJudgment(caseIndex: number, code: string, verdict: Verdict) {
  reviewedJudgments.value[caseIndex] ??= {}
  // 结论发生变化时，原来针对另一结论的理由不能随之提交。
  if (reviewedJudgments.value[caseIndex][code]?.verdict !== verdict) {
    reviewedJudgments.value[caseIndex][code] = { verdict, overrideReason: '' }
  }
}

function canRetryCase(caseIndex: number) {
  const current = evaluation.value
  const cases = current?.cases
  const item = cases?.[caseIndex]
  return hasSemanticReview.value && current?.status === 'REVIEW_REQUIRED' &&
    cases?.length === current.totalCases && item?.status === 'REVIEW_REQUIRED' && !item.requiresReview
}

async function retryCase(caseIndex: number) {
  const id = evaluationRunId.value
  if (!id || reviewLoading.value || retryingCaseIndex.value !== null || !canRetryCase(caseIndex)) return
  const request = new AbortController()
  retryRequest = request
  retryingCaseIndex.value = caseIndex
  const isCurrent = () => !request.signal.aborted && evaluationRunId.value === id && submittedRunId.value === id
  try {
    const updated = await labApi.retryEvaluationCase(id, caseIndex, request.signal)
    if (!isCurrent()) return
    // 只清理重跑用例自己的选择，其他用例和复核意见可以继续使用。
    delete reviewedJudgments.value[caseIndex]
    evaluation.value = updated
    void refreshEvaluation()
    ElMessage.success('已安排重跑该用例')
  } catch (error) {
    if (!isCurrent()) return
    ElMessage.error(error instanceof Error ? error.message : '重跑用例失败')
    void refreshEvaluation()
  } finally {
    if (retryRequest === request) {
      retryRequest = undefined
      retryingCaseIndex.value = null
    }
  }
}

async function reviewEvaluation(passed: boolean) {
  const reason = reviewReason.value.trim()
  const id = evaluationRunId.value
  if (!id || !reason || reviewLoading.value || retryingCaseIndex.value !== null ||
    evaluation.value?.status !== 'REVIEW_REQUIRED' || !semanticReviewsReady.value || !overrideReasonsReady.value) return
  const request = new AbortController()
  reviewRequest = request
  reviewLoading.value = true
  const isCurrent = () => !request.signal.aborted && evaluationRunId.value === id && submittedRunId.value === id
  try {
    const caseReviews: EvaluationCaseReview[] = semanticReviews.value.map(item => ({
      caseIndex: item.caseIndex,
      judgments: item.judgments.map(judgment => {
        const decision = reviewedJudgments.value[item.caseIndex][judgment.code]
        return {
          code: judgment.code,
          passed: decision.verdict === 'PASSED',
          overrideReason: isOverride(judgment, decision.verdict) ? decision.overrideReason.trim() : undefined
        }
      })
    }))
    const saved = await labApi.reviewEvaluation(id, {
      passed, reason, studentFeedback: studentFeedback.value.trim() || undefined,
      ...(hasSemanticReview.value ? { caseReviews } : {})
    }, request.signal)
    if (!isCurrent()) return
    clearReviewDraft()
    reviewConflict.value = false
    evaluation.value = saved
    ElMessage.success('已保存复核结果')
  } catch (error) {
    if (!isCurrent()) return
    const response = isAxiosError<ApiResponse>(error) ? error.response : undefined
    const code = response?.data?.error?.code ?? (error instanceof Error && 'code' in error ? error.code : undefined)
    if (code === 'evaluation_review_conflict') {
      // 只重新读卷。回读失败时保留“重试”入口，旧表单不能再次写入。
      reviewConflict.value = true
      clearReviewDraft()
      evaluation.value = null
      await refreshEvaluation()
      return
    }
    if (code === '409' || response?.status === 409) {
      // 旧版 Lab 的数字业务码也用于证据不足，只有读到终判才丢弃教师的选择。
      evaluation.value = null
      await refreshEvaluation()
      if (!isCurrent()) return
      if (evaluationLoadFailed.value) {
        reviewConflict.value = true
        return
      }
      if (hasFinalVerdict.value) {
        clearReviewDraft()
        reviewConflict.value = true
        return
      }
    }
    ElMessage.error(error instanceof Error ? error.message : '复核失败')
  } finally {
    if (!request.signal.aborted) reviewLoading.value = false
  }
}

function clearReviewDraft() {
  reviewedJudgments.value = {}
  reviewReason.value = ''
  studentFeedback.value = ''
}

const graph = computed(() => {
  const snapshot = getGraphPayload(detail.value?.graphData)
  return snapshot?.nodes?.length ? { nodes: snapshot.nodes, edges: snapshot.edges ?? [] } : null
})
const selectedNode = computed(() => graph.value?.nodes.find(node => node.id === selectedNodeId.value))

const dataSections = computed(() => [
  { title: '输入', fields: dataFields(detail.value?.trace?.inputs), empty: '暂无运行输入' },
  {
    title: '输出',
    fields: dataFields(detail.value?.trace?.outputs ?? detail.value?.terminalOutputs),
    empty: '暂无运行输出'
  }
])

function dataFields(value: unknown): [string, unknown][] {
  if (value == null) return []
  if (typeof value === 'object' && !Array.isArray(value)) return Object.entries(value)
  return [['', value]]
}

function formatFieldValue(value: unknown) {
  return typeof value === 'string' ? value : formatJsonSafe(value, { nullPlaceholder: 'null' })
}

function selectNode(node: { id: string }) {
  selectedNodeId.value = node.id
}

async function loadDetail() {
  activeRequest?.abort()
  const request = new AbortController()
  activeRequest = request
  detail.value = null
  loadFailed.value = false
  loading.value = true
  try {
    // 使用列表中的交卷运行 ID，详情不读取学生当前的 graph 或 lastRunId。
    const result = await labApi.getTeacherSubmissionDetail(submittedRunId.value, request.signal)
    if (!request.signal.aborted) detail.value = result
  } catch {
    if (!request.signal.aborted) loadFailed.value = true
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

watch([visible, submittedRunId], ([open], previous) => {
  reviewRequest?.abort()
  retryRequest?.abort()
  retryRequest = undefined
  retryingCaseIndex.value = null
  clearReviewDraft()
  reviewConflict.value = false
  reviewLoading.value = false
  if (open) {
    if (!previous?.[0]) activeTab.value = 'graph'
    selectedNodeId.value = null
    loadDetail()
  } else {
    activeRequest?.abort()
  }
}, { immediate: true })

onBeforeUnmount(() => {
  activeRequest?.abort()
  reviewRequest?.abort()
  retryRequest?.abort()
})
</script>

<style scoped>
.submission-evaluation {
  display: grid;
  align-content: start;
  gap: 16px;
  min-height: 64px;
  height: 100%;
  overflow: auto;
  padding-bottom: 12px;
}

.submission-evaluation__header,
.submission-evaluation__checks li {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px 12px;
}

.submission-evaluation h3,
.submission-evaluation h4,
.submission-evaluation p {
  margin: 0;
}

.submission-evaluation h4 {
  font-size: .875rem;
}

.submission-evaluation__note {
  display: grid;
  gap: 4px;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.submission-evaluation__case {
  display: grid;
  gap: 12px;
  border: 1px solid var(--card-border);
  border-radius: 8px;
  padding: 12px;
}

.submission-evaluation__checks {
  display: grid;
  gap: 8px;
  list-style: none;
  margin: 0;
  padding: 0;
}

.submission-evaluation__evidence,
.submission-evaluation__judgments {
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.submission-evaluation__evidence li,
.submission-evaluation__judgments li {
  display: grid;
  gap: 6px;
  padding: 10px;
  border: 1px solid var(--panel-border);
  border-radius: 6px;
  background: var(--panel-surface);
}

.submission-evaluation__evidence pre,
.submission-evaluation__judgments pre {
  margin: 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  color: var(--panel-muted);
  font: inherit;
}

.submission-detail,
.submission-tabs {
  display: flex;
  min-height: 0;
  flex-direction: column;
  height: 100%;
}

.submission-summary {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 12px;
  padding-bottom: 16px;
}

.submission-summary h2,
.submission-data h3,
.submission-graph__node-head h3 {
  margin: 0;
  color: var(--panel-text);
}

.submission-summary h2 {
  font-size: 1.25rem;
}

.submission-summary > div {
  min-width: 0;
}

.submission-summary__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
  margin-top: 6px;
  color: var(--panel-muted);
  font-size: .875rem;
}

.submission-summary__run-id {
  margin-top: 6px;
  color: var(--panel-muted);
  font-size: .8125rem;
  overflow-wrap: anywhere;
}

.submission-tabs,
.submission-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
}

.submission-tabs :deep(.el-tab-pane) {
  height: 100%;
}

.submission-graph {
  display: flex;
  height: 100%;
  min-height: 0;
  border: 1px solid var(--panel-border);
  background: var(--panel-bg);
}

.submission-graph__canvas {
  flex: 1;
  min-width: 0;
}

.submission-graph__node {
  flex: 0 1 320px;
  min-width: 0;
  overflow: auto;
  padding: 14px;
  border-left: 1px solid var(--panel-border);
  background: var(--panel-surface);
}

.submission-graph__node-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.submission-graph__node-head h3,
.submission-data h3 {
  font-size: .95rem;
  overflow-wrap: anywhere;
}

.submission-data {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  align-items: start;
  gap: 14px;
  height: 100%;
  overflow: auto;
}

.submission-data__section {
  min-width: 0;
  padding: 16px;
  border: 1px solid var(--panel-border);
  border-radius: 8px;
  background: var(--panel-surface);
}

.submission-data__fields {
  display: grid;
  gap: 12px;
  margin: 12px 0 0;
}

.submission-data__fields dd {
  margin: 4px 0 0;
}

.submission-data__fields dt,
.submission-data__empty {
  color: var(--panel-muted);
  font-size: .8125rem;
  overflow-wrap: anywhere;
}

.submission-detail pre {
  margin: 0;
  padding: 10px;
  border-radius: 6px;
  color: var(--panel-text);
  background: var(--panel-bg);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font: inherit;
}

@media (max-width: 640px) {
  .submission-data { grid-template-columns: minmax(0, 1fr); }
  .submission-graph { flex-direction: column; }
  .submission-graph__node {
    flex: 0 1 auto;
    max-height: 42%;
    border-left: 0;
    border-top: 1px solid var(--panel-border);
  }
}
</style>
