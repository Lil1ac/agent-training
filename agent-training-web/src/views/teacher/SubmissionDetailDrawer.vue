<template>
  <el-drawer
    v-model="visible"
    title="提交详情"
    class="teacher-submission-drawer"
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
              <span>{{ practice ? '题库提交' : detail.mode === 'standard' ? '标准演练' : '自由实验' }}</span>
              <span v-if="detail.submittedAt">交卷于 {{ formatDateTime(detail.submittedAt) }}</span>
              <el-button v-if="detail.previousSubmittedRunId" link type="primary" :disabled="retryingCaseIndex !== null"
                @click="submittedRunId = detail.previousSubmittedRunId">上一份交卷</el-button>
            </div>
            <div class="submission-summary__run-id">交卷运行 ID <code>{{ detail.submittedRunId }}</code></div>
          </div>
          <el-tag :type="getStatusTagType(detail.status)" effect="plain">运行{{ traceStatusLabel(detail.status) }}</el-tag>
        </header>

        <el-tabs v-model="activeTab" class="submission-tabs">
          <!-- 查看评测时先不挂载隐藏画布，等容器有尺寸后再让 Vue Flow 定位节点。 -->
          <el-tab-pane label="工作流快照" name="graph" lazy>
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
              :workflow-mode="detail.workflowMode ?? undefined"
              :fetch-missing-snapshots="detail.auditDelivered"
            />
            <el-empty v-else :description="detail.auditDelivered ? '节点轨迹暂不可用' : '轨迹正在同步，落库后可回看'" :image-size="84">
              <el-button @click="loadDetail()">重新加载</el-button>
            </el-empty>
          </el-tab-pane>

          <el-tab-pane v-if="(practice || detail.mode === 'standard') && (evaluation?.status !== 'DISABLED' || activeTab === 'evaluation')"
            label="判题" name="evaluation" lazy>
            <div class="submission-evaluation">
              <EvaluationSummary :result="evaluation" :loading="evaluationLoading"
                :failed="evaluationLoadFailed" verdict-only @refresh="refreshEvaluation" />
              <p v-if="evaluation?.reason">{{ evaluation.reason }}</p>
              <p v-if="evaluation?.reviewReason" class="submission-evaluation__note"><strong>历史批改意见（仅教师可见）</strong>{{ evaluation.reviewReason }}</p>
              <p v-if="evaluation?.studentFeedback" class="submission-evaluation__note"><strong>历史反馈（学生可见）</strong>{{ evaluation.studentFeedback }}</p>
              <div v-if="evaluation?.cases?.length" class="submission-evaluation__list-heading">
                <h3>用例结果</h3>
                <span>共 {{ evaluation.totalCases ?? evaluation.cases.length }} 个用例</span>
              </div>
              <section v-for="(item, index) in evaluation?.cases" :key="index" class="submission-evaluation__case">
                <header class="submission-evaluation__header submission-evaluation__case-heading">
                  <span class="submission-evaluation__index" aria-hidden="true">{{ index + 1 }}</span>
                  <h4>{{ item.name }}</h4>
                  <el-tag size="small" :type="evaluationTagType(item.status)" effect="plain">{{ evaluationStatusLabels[item.status] }}</el-tag>
                  <el-button v-if="canRetryCase(index)" size="small" data-testid="retry-evaluation-case"
                    :data-case-index="index" :loading="retryingCaseIndex === index"
                    :disabled="retryingCaseIndex !== null" @click="retryCase(index)">
                    {{ item.retryMode === 'GRADE' ? '重评原答案' : '重跑该用例' }}
                  </el-button>
                </header>
                <p v-if="item.retryMode === 'UNAVAILABLE'" class="submission-evaluation__issue">未保存完整的原始评分材料，无法重评。</p>
                <dl class="submission-data__fields submission-evaluation__fields">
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
                <p v-if="item.reason" class="submission-evaluation__issue">{{ item.reason }}</p>
                <h4 v-if="item.checks?.length">规则检查</h4>
                <ul v-if="item.checks?.length" class="submission-evaluation__checks">
                  <li v-for="check in item.checks" :key="check.code">
                    <el-tag size="small" :type="evaluationTagType(check.status)" effect="plain">
                      {{ check.status === 'PASSED' ? '通过' : check.status === 'ERROR' ? '核验异常' : '未通过' }}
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
                  <h4>语义评分</h4>
                  <ul class="submission-evaluation__judgments">
                    <li v-for="judgment in item.judgments" :key="judgment.code">
                      <div class="submission-evaluation__header">
                        <strong>{{ judgmentLabel(judgment) }}</strong>
                        <el-tag size="small" :type="evaluationTagType(judgment.status)" effect="plain">
                          {{ judgmentStatusLabels[judgment.status] }}
                        </el-tag>
                        <el-tag v-if="judgment.confirmedStatus" size="small" :type="evaluationTagType(judgment.confirmedStatus)">
                          {{ isOverride(judgment, judgment.confirmedStatus) ? '教师改判' : '教师确认' }}{{ judgment.confirmedStatus === 'PASSED' ? '通过' : '未通过' }}
                        </el-tag>
                      </div>
                      <p v-if="judgment.criterion">评审要求　{{ judgment.criterion }}</p>
                      <pre v-if="judgment.referenceText">{{ judgment.referenceText }}</pre>
                      <div v-if="judgment.message">
                        <strong>{{ judgment.status === 'ERROR' ? '异常说明' : '模型理由' }}</strong>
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
                    </li>
                  </ul>
                </template>
              </section>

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
import labApi, { type EvaluationJudgment, type EvaluationStatus, type TeacherSubmissionDetail } from '@/api/labApi'
import ExecutionDetailPanel from '@/components/experiment-analysis/ExecutionDetailPanel.vue'
import { getGraphPayload } from '@/components/task-manage/graph/taskTemplateGraph'
import WorkflowCanvas from '@/components/workflow/WorkflowCanvas.vue'
import EvaluationSummary from '@/components/workflow/EvaluationSummary.vue'
import { evaluationStatusLabels, evaluationTagType, useEvaluationResult } from '@/components/workflow/composables/useEvaluationResult'
import { formatDateTime, formatJsonSafe, getStatusTagType, traceStatusLabel } from '@/utils/executionTraceFormat'

const visible = defineModel<boolean>({ required: true })
const submittedRunId = defineModel<string>('submittedRunId', { required: true })
const props = defineProps<{
  practice?: boolean
  initialTab?: "graph" | "evaluation"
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
let retryRequest: AbortController | undefined
const retryingCaseIndex = ref<number | null>(null)
const inputLabels: Record<string, string> = { topic: '会议主题', decisions: '会议决定', actions: '后续待办', question: '测试问题' }
const judgmentLabels: Record<string, string> = { CORRECTNESS: '答案正确', COMPLETENESS: '要点完整', GROUNDEDNESS: '依据充分' }
const judgmentStatusLabels = { PASSED: '通过', FAILED: '未通过', ERROR: '评分异常' }
type Verdict = NonNullable<EvaluationJudgment['confirmedStatus']>
const evaluationRunId = computed(() => visible.value && detail.value && (detail.value.mode === 'standard' || props.practice) ? detail.value.submittedRunId : '')
const {
  result: evaluation,
  loading: evaluationLoading,
  loadFailed: evaluationLoadFailed,
  refresh: refreshEvaluation
} = useEvaluationResult(evaluationRunId, labApi.getTeacherEvaluation)

const isKnowledgeEvaluation = computed(() => evaluation.value?.kind === 'KNOWLEDGE_QA')
const isGenericEvaluation = computed(() => evaluation.value?.kind === 'GENERIC')
const hasCaseRetry = computed(() => isKnowledgeEvaluation.value || isGenericEvaluation.value)
function judgmentLabel(judgment: EvaluationJudgment) {
  return judgment.label || (isKnowledgeEvaluation.value ? judgmentLabels[judgment.code] : undefined) || judgment.code
}
function isOverride(judgment: EvaluationJudgment, verdict?: Verdict) {
  return !!verdict && (judgment.status === 'PASSED' || judgment.status === 'FAILED') && verdict !== judgment.status
}
watch(evaluation, (result) => {
  if (result?.submittedRunId) emit('evaluationChange', result.submittedRunId, result.status)
})

function canRetryCase(caseIndex: number) {
  const current = evaluation.value
  const cases = current?.cases
  const item = cases?.[caseIndex]
  return hasCaseRetry.value && current?.status === 'ERROR' &&
    cases?.length === current.totalCases && item?.status === 'ERROR' &&
    (item.retryMode === 'RUN' || item.retryMode === 'GRADE')
}

async function retryCase(caseIndex: number) {
  const id = evaluationRunId.value
  if (!id || retryingCaseIndex.value !== null || !canRetryCase(caseIndex)) return
  const action = evaluation.value?.cases?.[caseIndex]?.retryMode === 'GRADE' ? '重评原答案' : '重跑该用例'
  const request = new AbortController()
  retryRequest = request
  retryingCaseIndex.value = caseIndex
  const isCurrent = () => !request.signal.aborted && evaluationRunId.value === id && submittedRunId.value === id
  try {
    const updated = await labApi.retryEvaluationCase(id, caseIndex, request.signal)
    if (!isCurrent()) return
    evaluation.value = updated
    void refreshEvaluation()
    ElMessage.success('已安排' + action)
  } catch (error) {
    if (!isCurrent()) return
    ElMessage.error(error instanceof Error ? error.message : action + '失败')
    void refreshEvaluation()
  } finally {
    if (retryRequest === request) {
      retryRequest = undefined
      retryingCaseIndex.value = null
    }
  }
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
    if (!request.signal.aborted) {
      detail.value = result
      if (!props.practice && result.mode !== 'standard' && activeTab.value === 'evaluation') activeTab.value = 'graph'
    }
  } catch {
    if (!request.signal.aborted) loadFailed.value = true
  } finally {
    if (!request.signal.aborted) loading.value = false
  }
}

watch([visible, submittedRunId], ([open], previous) => {
  retryRequest?.abort()
  retryRequest = undefined
  retryingCaseIndex.value = null
  if (open) {
    if (!previous?.[0]) activeTab.value = props.initialTab ?? 'graph'
    selectedNodeId.value = null
    loadDetail()
  } else {
    activeRequest?.abort()
  }
}, { immediate: true })

onBeforeUnmount(() => {
  activeRequest?.abort()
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
  padding-inline-end: 4px;
  scrollbar-gutter: stable;
}

.submission-evaluation__list-heading {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 8px;
  padding: 2px;
}

.submission-evaluation__list-heading span {
  color: var(--text-color-secondary);
  font-size: 13px;
}

.submission-evaluation__case-heading {
  margin: -14px -14px 0;
  padding: 11px 14px;
  border-bottom: 1px solid var(--card-border);
  background: var(--surface-muted);
}

.submission-evaluation__case-heading h4 {
  flex: 1;
  min-width: 120px;
  overflow-wrap: anywhere;
}

.submission-evaluation__index {
  display: grid;
  place-items: center;
  min-width: 26px;
  height: 26px;
  padding-inline: 3px;
  border-radius: 6px;
  color: var(--exam-accent);
  background: var(--exam-tint);
  font-size: 12px;
  font-weight: 650;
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
  border-radius: 12px;
  padding: 14px;
  overflow: hidden;
}

.submission-evaluation .submission-evaluation__fields {
  margin-top: 0;
  grid-template-columns: repeat(auto-fit, minmax(min(230px, 100%), 1fr));
}

.submission-evaluation__fields pre {
  max-height: 12rem;
  overflow: auto;
}

.submission-evaluation__issue {
  color: var(--text-color-secondary);
  background: var(--surface-muted);
  padding: 8px 12px;
  border-radius: 8px;
}

.submission-evaluation__checks {
  display: grid;
  gap: 8px;
  list-style: none;
  margin: 0;
  padding: 0;
}

.submission-evaluation__checks li {
  display: grid;
  grid-template-columns: 64px minmax(0, 1fr);
  align-items: start;
  gap: 8px;
}

.submission-evaluation__checks li .el-tag {
  justify-self: start;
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
 :global(.teacher-submission-drawer .el-drawer__header) {
  margin: 0; padding: 14px 20px; border-bottom: 1px solid var(--student-border); color: var(--student-text);
}
:global(.teacher-submission-drawer .el-drawer__body) { padding: clamp(12px, 2vw, 24px); }
.submission-summary { border-bottom: 1px solid var(--student-border); }
.submission-summary__run-id code { font-family: ui-monospace, Consolas, monospace; font-variant-numeric: tabular-nums; }
.submission-tabs :deep(.el-tabs__item) { font-size: 14px; }
</style>
