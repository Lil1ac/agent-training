<template>
  <section class="exam-page">
    <router-link class="exam-back-link" :to="{ name: teacherPage ? 'workspace-exams' : 'learning-exams' }">
      <el-icon aria-hidden="true"><ArrowLeft /></el-icon> 返回测试列表
    </router-link>
    <el-alert v-if="error" title="测试加载失败" type="error" :closable="false" show-icon>
      <el-button link @click="refresh()">重新加载</el-button>
    </el-alert>
    <el-skeleton v-if="!paper && !error" :rows="5" class="exam-panel exam-skeleton" animated />
    <template v-if="paper">
      <header class="exam-masthead">
        <div class="exam-masthead__intro">
          <span class="exam-mark" aria-hidden="true"><el-icon><Tickets /></el-icon></span>
          <div class="exam-room-title">
            <h1>{{ paper.title }}</h1>
            <p class="exam-room-meta">
              <span>{{ paper.questions.length }} 道题，满分 {{ totalPoints }} 分</span>
              <span v-if="!paper.publicTest && paper.endsAt">{{ examTime(paper.startsAt) }} 至 {{ examTime(paper.endsAt) }}</span>
              <span v-else-if="!managing && paper.seat != null">参与编号 {{ paper.seat }}</span>
            </p>
          </div>
        </div>
        <div v-if="!managing && paper.seat != null && paper.questions.length" class="exam-room-progress">
          <span>已交卷 {{ submittedCount }} / {{ paper.questions.length }} 题</span>
          <progress aria-label="交卷进度" :value="submittedCount" :max="paper.questions.length" />
        </div>
        <div v-else-if="canJoin || canFinalize" class="exam-actions">
          <el-button v-if="canJoin" type="primary" :loading="joining" @click="join">参加测试</el-button>
          <el-button v-else type="primary" :loading="finalizing" @click="finalize">发布最终成绩</el-button>
        </div>
      </header>

      <div class="exam-columns">
        <section class="exam-panel" aria-labelledby="exam-questions-heading">
          <header class="exam-section-head">
            <h2 id="exam-questions-heading">测试题目</h2>
            <span v-if="!paper.publicTest" class="exam-muted">已归档</span>
          </header>
          <p v-if="canJoin" class="exam-panel-note exam-muted">参加测试后即可进入答题。</p>
          <ol class="exam-questions">
            <li v-for="(question, index) in paper.questions" :key="question.taskId" class="exam-question">
              <span class="exam-index" aria-hidden="true">{{ index + 1 }}</span>
              <div class="exam-question__name">
                <h3>{{ question.title }}</h3>
                <p class="exam-muted">
                  <template v-if="question.points != null">得分 {{ points(question.points) }} / </template>
                  <template v-else>满分 </template>{{ question.maxPoints }} 分
                </p>
              </div>
              <div v-if="!managing" class="exam-question__actions">
                <template v-if="question.submittedRunId">
                  <el-tag class="exam-question__status" effect="light" :type="statusType(question.status)">
                    {{ statusLabel(question.status) }}
                  </el-tag>
                  <el-button link type="primary" :aria-label="'查看结果：' + question.title"
                    @click="selectedQuestion = question">查看结果</el-button>
                </template>
                <el-button v-else-if="canAnswer" plain type="primary" :icon="ArrowRight"
                  @click="answer(question.taskId)">进入答题</el-button>
              </div>
            </li>
          </ol>
        </section>

        <section class="exam-panel" aria-labelledby="exam-board-heading">
          <header class="exam-section-head">
            <h2 id="exam-board-heading">{{ board?.finalized ? '最终排行榜' : '实时排行榜' }}</h2>
            <el-tag v-if="board?.frozen" size="small" type="info">已封榜</el-tag>
          </header>
          <el-alert v-if="boardFailed" title="排行榜暂时无法更新" type="warning" :closable="false" show-icon>
            <el-button link @click="refresh()">重新加载</el-button>
          </el-alert>
          <div v-if="!managing && paper.seat != null && started" class="exam-personal">
            <span>我的名次</span>
            <strong v-if="board?.mine">第 {{ board.mine.rank }} 名，{{ points(board.mine.score) }} 分</strong>
            <strong v-else>尚无已确认分数</strong>
          </div>
          <table v-if="board?.top.length" class="exam-ranking" aria-labelledby="exam-board-heading">
            <thead>
              <tr>
                <th scope="col">排名</th>
                <th scope="col">参与编号</th>
                <th scope="col">总分</th>
                <th scope="col">已判题数</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in board.top" :key="row.seat" :class="{ 'is-mine': !managing && row.seat === paper.seat }">
                <td><span class="exam-ranking__rank" :class="{ 'exam-ranking__rank--top': row.rank <= 3 }">{{ row.rank }}</span></td>
                <td>{{ row.seat }}<span v-if="!managing && row.seat === paper.seat" class="exam-ranking__mine">我</span></td>
                <td><strong>{{ points(row.score) }}</strong></td>
                <td>{{ row.graded }}</td>
              </tr>
            </tbody>
          </table>
          <div v-else-if="!boardFailed" class="exam-empty exam-empty--compact">
            <el-icon class="exam-paper-icon" aria-hidden="true"><Trophy /></el-icon>
            <span class="exam-muted">暂无可公开的成绩</span>
          </div>
        </section>
      </div>

      <section v-if="managing" class="exam-panel exam-submissions" aria-labelledby="exam-submissions-heading">
        <header class="exam-section-head">
          <h2 id="exam-submissions-heading">正式答卷</h2>
          <span v-if="!scriptsFailed" class="exam-muted">共 {{ totalScripts }} 份</span>
        </header>
        <el-alert v-if="scriptsFailed" title="答卷列表暂时无法更新" type="warning" :closable="false" show-icon>
          <el-button link @click="refresh()">重新加载</el-button>
        </el-alert>
        <ResponsiveTable :data="scripts" empty-text="暂无交卷">
          <el-table-column prop="seat" label="参与编号" width="88" />
          <el-table-column prop="title" label="试题" min-width="140" />
          <el-table-column label="判题状态" width="110">
            <template #default="{ row }">
              <el-tag effect="light" :type="statusType(row.status)">{{ statusLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="得分" width="82">
            <template #default="{ row }">{{ row.points == null ? '—' : points(row.points) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="150">
            <template #default="{ row }">
              <div class="exam-table-actions">
                <el-button link type="primary" @click="openScript(row)">查看答卷</el-button>
                <el-button v-if="row.retryable" link :loading="retrying === row.submittedRunId" :disabled="!!retrying"
                  @click="retry(row)">重试判题</el-button>
              </div>
            </template>
          </el-table-column>
        </ResponsiveTable>
        <div v-if="totalScripts > 25" class="exam-pagination">
          <el-pagination v-model:current-page="scriptPage" :page-size="25" :total="totalScripts"
            layout="prev, pager, next" @current-change="refresh()" />
        </div>
      </section>
    </template>

    <SubmissionDetailDrawer v-if="scriptId" v-model="drawer" v-model:submitted-run-id="scriptId"
      :task-name="scriptTitle" :student-name="scriptStudent" initial-tab="evaluation" @evaluation-change="refresh()" />
    <el-dialog v-model="studentResultOpen" :title="selectedQuestion?.title || '评测结果'"
      width="min(480px, calc(100vw - 24px))" class="exam-dialog" align-center append-to-body>
      <EvaluationSummary :result="result" :loading="resultLoading" :failed="resultFailed" @refresh="refreshResult" />
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, ArrowRight, Tickets, Trophy } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { examApi, examTime, points, type ExamPaper, type ExamQuestion, type Board, type ScriptRow } from '@/api/examApi'
import labApi, { type EvaluationStatus } from '@/api/labApi'
import EvaluationSummary from '@/components/workflow/EvaluationSummary.vue'
import { evaluationStatusLabels, evaluationTagType, useEvaluationResult } from '@/components/workflow/composables/useEvaluationResult'
import ResponsiveTable from '@/components/common/ResponsiveTable.vue'
import SubmissionDetailDrawer from '@/views/teacher/SubmissionDetailDrawer.vue'

const route = useRoute()
const router = useRouter()
const id = computed(() => String(route.params.examId))
const teacherPage = computed(() => route.path.startsWith('/workspace/'))
const paper = ref<ExamPaper | null>(null)
const board = ref<Board | null>(null)
const scripts = ref<ScriptRow[]>([])
const scriptPage = ref(1)
const totalScripts = ref(0)
const error = ref(false)
const boardFailed = ref(false)
const scriptsFailed = ref(false)
const now = ref(Date.now())
const drawer = ref(false)
const scriptId = ref('')
const scriptTitle = ref('')
const scriptStudent = ref('')
const joining = ref(false)
const finalizing = ref(false)
const retrying = ref('')
const managing = computed(() => teacherPage.value && !!paper.value?.teacher)
const started = computed(() => !!paper.value && (paper.value.publicTest || now.value >= Date.parse(paper.value.startsAt)))
const ended = computed(() => !!paper.value?.endsAt && now.value >= Date.parse(paper.value.endsAt))
const canJoin = computed(() => paper.value?.publicTest && !managing.value && paper.value.seat == null)
const canAnswer = computed(() => paper.value?.publicTest && paper.value.seat != null && started.value && !ended.value)
const canFinalize = computed(() => !paper.value?.publicTest && managing.value && !paper.value?.finalizedAt && ended.value)
const totalPoints = computed(() => paper.value?.questions.reduce((sum, question) => sum + question.maxPoints, 0) ?? 0)
const submittedCount = computed(() => paper.value?.questions.filter(question => question.submittedRunId).length ?? 0)

const selectedQuestion = ref<ExamQuestion>()
const studentResultOpen = computed({
  get: () => !!selectedQuestion.value,
  set: open => { if (!open) selectedQuestion.value = undefined }
})
const resultId = computed(() => selectedQuestion.value?.submittedRunId ?? '')
const { result, loading: resultLoading, loadFailed: resultFailed, refresh: refreshResult } =
  useEvaluationResult(resultId, labApi.getMySubmissionEvaluation)

function statusLabel(status?: EvaluationStatus | null) {
  return status ? (evaluationStatusLabels[status] ?? '已交卷') : '已交卷'
}

function statusType(status?: EvaluationStatus | null) {
  return status ? evaluationTagType(status) : 'info'
}

let generation = 0
let timer: ReturnType<typeof setTimeout> | undefined
function openScript(row: ScriptRow) {
  scriptId.value = row.submittedRunId
  scriptTitle.value = row.title
  scriptStudent.value = '参与编号 ' + row.seat
  drawer.value = true
}

function answer(taskId: string) {
  return router.push({ name: 'learning-training-exam', params: { examId: id.value, taskId } })
}

async function refresh(full = true) {
  clearTimeout(timer)
  const ticket = ++generation
  const exam = id.value
  try {
    const previous = paper.value
    const justStarted = previous && !previous.publicTest &&
      now.value < Date.parse(previous.startsAt) && Date.now() >= Date.parse(previous.startsAt)
    const waitingForGrade = previous?.questions.some(question => question.submittedRunId && question.points == null)
    let info = full || !previous || justStarted || waitingForGrade ? await examApi.paper(exam) : previous
    const begun = info.publicTest || Date.now() >= Date.parse(info.startsAt)
    // 榜单和答卷独立读取，一项失败时仍可使用题目和另一个区域。
    const [scores, rows] = await Promise.allSettled([
      info.teacher || begun ? examApi.board(exam) : null,
      teacherPage.value && info.teacher ? examApi.scripts(exam, scriptPage.value) : null
    ])
    if (ticket !== generation) return
    if (!full && scores.status === 'fulfilled' &&
        (scores.value?.mine?.graded !== board.value?.mine?.graded || scores.value?.finalized !== board.value?.finalized)) {
      info = await examApi.paper(exam)
    }
    if (ticket !== generation) return
    paper.value = info
    boardFailed.value = scores.status === 'rejected'
    scriptsFailed.value = rows.status === 'rejected'
    if (scores.status === 'fulfilled') board.value = scores.value
    if (rows.status === 'fulfilled') {
      scripts.value = rows.value?.items ?? []
      totalScripts.value = rows.value?.total ?? 0
    }
    now.value = Date.now()
    error.value = false
  } catch {
    if (ticket === generation) error.value = true
  } finally {
    if (ticket === generation && !paper.value?.finalizedAt) timer = setTimeout(() => void refresh(false), 5000)
  }
}

async function join() {
  if (joining.value) return
  const test = id.value
  joining.value = true
  try {
    await examApi.join(test)
    if (id.value === test) await refresh()
  } catch {
    // 请求层已展示失败原因，保留参加按钮供用户重试。
  } finally {
    joining.value = false
  }
}

async function retry(row: ScriptRow) {
  if (retrying.value) return
  retrying.value = row.submittedRunId
  const exam = id.value
  try {
    await examApi.retry(exam, row.submittedRunId)
    if (id.value === exam) {
      ElMessage.success('已安排重新判题')
      await refresh()
    }
  } catch {
    // 旧列表可能仍显示可重试，回读当前结论。
    if (id.value === exam) await refresh()
  } finally {
    retrying.value = ''
  }
}

async function finalize() {
  if (finalizing.value) return
  const exam = id.value
  finalizing.value = true
  try {
    await examApi.finalize(exam)
    if (id.value === exam) await refresh()
  } catch {
    // 请求层已展示封榜条件。
  } finally {
    finalizing.value = false
  }
}

watch([id, teacherPage], () => {
  scriptPage.value = 1
  paper.value = null
  board.value = null
  scripts.value = []
  totalScripts.value = 0
  error.value = false
  boardFailed.value = false
  scriptsFailed.value = false
  drawer.value = false
  scriptId.value = ''
  selectedQuestion.value = undefined
  void refresh()
}, { immediate: true })

onBeforeUnmount(() => {
  generation++
  clearTimeout(timer)
})
</script>

<style scoped src="./exam.css"></style>
