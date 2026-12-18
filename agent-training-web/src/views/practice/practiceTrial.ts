import { computed, onScopeDispose, reactive, watch, type Ref } from 'vue'
import type labApi from '@/api/labApi'
import type { EvaluationCaseResult } from '@/api/labApi'
import type { GenericGradingCase, GenericGradingConfig } from '@/api/taskManageApi'
import type { Task } from '@/api/types'
import { deepClone, stableStringify } from '../../utils/workflowGraph.ts'
import type practiceApi from '@/api/practiceApi'
import { activeJob, probeSummary, type AuthoringReport } from './practiceJobs.ts'
import { randomUUID } from '../../utils/uuid.ts'

export function usePracticeTrial(
  task: Readonly<Ref<Task | null>>,
  config: Readonly<Ref<GenericGradingConfig | null>>,
  preview: typeof labApi.previewGenericEvaluation,
  background?: Pick<typeof practiceApi, 'startJobs' | 'jobs' | 'job' | 'controlJob'>,
  saved?: () => boolean
) {
  const state = reactive({
    generated: false,
    running: false,
    starter: false,
    stopping: false,
    error: '',
    report: undefined as AuthoringReport | undefined,
    pendingJob: '',
    loadingReport: false,
    rows: [] as Array<{ item: GenericGradingCase; result: EvaluationCaseResult }>
  })
  let request: AbortController | undefined
  let timer: ReturnType<typeof setTimeout> | undefined

  function reset() {
    request?.abort()
    clearTimeout(timer)
    state.report = undefined
    state.pendingJob = ''
    state.loadingReport = false
    state.running = false
    state.stopping = false
    state.error = ''
    state.rows = []
  }

  watch(() => task.value?.id, () => {
    reset()
    state.generated = false
  }, { immediate: true, flush: 'sync' })
  // 切换编辑步骤可以继续查看结果。变更画布或用例后，迟到的响应不得写回新草稿。
  watch(() => task.value?.publishStatus, status => {
    if (status === 'PUBLISHED') state.generated = false
  })
  watch([() => task.value?.templateGraph, () => task.value?.referenceGraph], reset)
  // 教师常在审核时改题号、提示或题解。只在影响执行或判分的内容变化时让结果失效。
  watch(() => {
    const current = config.value
    if (!current?.practice) return null
    const { enabled, cases, datasetId, judgeModelId, practice } = current
    const { maxSteps, maxTools, maxModels, maxMillis, maxTokens } = practice
    return stableStringify({ enabled, cases, datasetId, judgeModelId, maxSteps, maxTools, maxModels, maxMillis, maxTokens })
  }, reset)
  onScopeDispose(reset)

  async function loadReport(start = false) {
    const id = task.value?.id
    if (!background || !id || !config.value?.practice || state.running || state.loadingReport) return
    reset()
    const current = new AbortController()
    request = current
    state.starter = false
    state.loadingReport = true
    let observedActive = false
    async function poll(jobId: string) {
      try {
        const report = await background!.job(jobId, current.signal)
        if (current.signal.aborted || id !== task.value?.id || !config.value || report.job.taskId !== id) return
        const { job } = report
        state.report = report
        state.generated ||= job.generated && task.value?.publishStatus !== 'PUBLISHED'
        state.running = activeJob(job)
        state.pendingJob = state.running ? job.id : ''
        state.stopping = job.stopping
        const stale = job.stale || (observedActive && job.repaired)
        if (stale) {
          state.rows = []
          state.error = job.stale ? '上次试评后草稿已更改，请重新试评' : '参考图已自动修正，请重新打开最新草稿'
        } else {
          const answers = job.repaired ? report.retryAnswers : report.answers
          state.rows = answers.flatMap((answer, index) => {
            const item = config.value?.cases[index]
            return item && item.name === answer.result.name ? [{ item, result: answer.result }] : []
          })
          state.error = ['UNKNOWN', 'ERROR', 'CANCELLED'].includes(job.status)
            ? job.message || '已停止，可在题目管理页继续' : ''
        }
        if (state.running) {
          observedActive = true
          timer = setTimeout(() => void poll(jobId), 1500)
        }
      } catch {
        if (current.signal.aborted) return
        state.running = false
        state.error = '暂时无法获取试评进度，请在题目管理页核对'
      } finally {
        if (!current.signal.aborted) state.loadingReport = false
      }
    }
    try {
      // 只有教师明确发起试评时才创建任务，打开草稿和刷新只读取最近一次报告。
      const jobs = start
        ? await background.startJobs({ requestId: randomUUID(), taskId: id }, current.signal)
        : await background.jobs(id, current.signal)
      if (current.signal.aborted) return
      // 教师手动重测会新建记录。用最近一次结果，仍保留本题此前由 AI 生成的审核提醒。
      state.generated ||= task.value?.publishStatus !== 'PUBLISHED' && jobs.some(row => row.taskId === id && row.generated)
      if (jobs[0]) await poll(jobs[0].id)
    } catch {
      if (!current.signal.aborted) state.error = start ? '暂时无法确认试评是否创建，请先核对后台进度' : '未能加载后台试评记录'
    } finally {
      if (!current.signal.aborted) state.loadingReport = false
    }
  }

  async function stop() {
    state.stopping = true
    if (!state.pendingJob || !background) return
    const id = state.pendingJob
    try {
      await background.controlJob(id, 'stop')
    } catch {
      if (state.pendingJob === id) state.stopping = false
    }
  }

  async function run(starter: boolean) {
    const id = task.value?.id
    if (!id || state.running || state.loadingReport || !config.value?.practice || !config.value.cases.length) return
    if (!starter && background && saved?.()) return loadReport(true)
    reset()
    const { cases, datasetId, judgeModelId, practice } = deepClone(config.value)
    const current = new AbortController()
    request = current
    state.running = true
    state.starter = starter
    try {
      for (const item of cases) {
        if (state.stopping || current.signal.aborted) break
        const result = await preview(id, {
          testCase: item, datasetId, judgeModelId, practice, useTemplate: starter
        }, current.signal)
        if (current.signal.aborted) return
        state.rows.push({ item, result })
      }
    } catch (error) {
      // 请求失败时无法确认执行状态。保留前面各项的结果，不自动重放。
      if (!current.signal.aborted) state.error = error instanceof Error ? error.message : '试评请求失败'
    } finally {
      if (!current.signal.aborted) state.running = false
    }
  }

  const passed = computed(() => state.rows.filter(row => row.result.status === 'PASSED').length)
  const total = computed(() => config.value?.cases.length ?? 0)
  const review = computed(() => {
    if (state.starter || !state.rows.length) return '当前配置尚无参考图试评结果。'
    const incomplete = state.rows.length < total.value ? '试评未完成。' : ''
    return incomplete + '教师参考图通过 ' + passed.value + ' / ' + total.value + ' 条用例。'
  })
  const probes = computed(() => {
    const report = state.report
    return !report || report.job.stale ? [] : probeSummary(
      report.job.repaired ? report.retryAnswers : report.answers, report.job.total)
  })
  const awaitingTrial = computed(() => state.loadingReport || !!state.pendingJob || state.generated && (!config.value || state.running))
  return reactive({ state, run, stop, loadReport, probes, passed, review, awaitingTrial })
}

export type PracticeTrial = ReturnType<typeof usePracticeTrial>
