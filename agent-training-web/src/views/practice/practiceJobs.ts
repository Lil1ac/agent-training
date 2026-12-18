import type { EvaluationCaseResult } from '@/api/labApi'

export interface PracticeJobRequest {
  requestId: string
  requirement?: string
  modelId?: string
  datasetId?: string
  count?: number
  autoRepair?: boolean
  taskId?: string
}

// 只识别和出题动作相连的明确题量。样例数、题号和题面里的数字都不能增加模型请求。
export function requestedProblemCount(text: string) {
  const match = text.match(/(?:(?<!输)出|共|生成|编写|设计|需要|给我|创建|制作|提供)\s*([0-9]+|[一二三四五六七八九十两])\s*(?:道(?=[^，。！？、,!?\n]{0,24}(?:题|练习)|[，。,.]|$)|个\s*(?:题目|练习|试题)|题(?!目数))/)
  const word = match?.[1]?.replace('两', '二')
  if (!word) return 1
  return /^\d+$/.test(word) ? Number(word) : '一二三四五六七八九十'.indexOf(word) + 1
}

export interface PracticeJob {
  id: string
  requestId: string
  ordinal: number
  count: number
  taskId?: string | null
  title?: string | null
  status: 'QUEUED' | 'RUNNING' | 'PASSED' | 'REVIEW' | 'CANCELLED' | 'ERROR' | 'UNKNOWN'
  stage: 'GENERATING' | 'PREPARING' | 'TESTING' | 'REPAIRING' | 'RETESTING'
  stopping: boolean
  completed: number
  passed: number
  total: number
  message?: string | null
  repaired: boolean
  generated: boolean
  stale: boolean
  updatedAt: string
}

interface Probe {
  code: string
  name: string
  status: 'PASSED' | 'FAILED' | 'UNKNOWN'
  reason: string
}

export interface JobAnswer {
  result: EvaluationCaseResult
  probes: Probe[]
}

export interface AuthoringReport {
  job: PracticeJob
  answers: JobAnswer[]
  retryAnswers: JobAnswer[]
  analysis?: string | null
}

export function activeJob(job: PracticeJob) {
  return job.status === 'QUEUED' || job.status === 'RUNNING'
}

export function resumable(job: PracticeJob) {
  return !job.stale && ['CANCELLED', 'ERROR', 'UNKNOWN'].includes(job.status)
}

export function jobLabel(job: PracticeJob) {
  if (job.stopping) return '正在停止'
  if (job.stale) return '草稿已更改'
  if (activeJob(job)) {
    if (job.status === 'QUEUED' && job.stage === 'GENERATING') return '等待生成'
    return { GENERATING: '生成题目', PREPARING: '校验资料', TESTING: '试评参考图',
      REPAIRING: '分析并修正', RETESTING: '复试修正图' }[job.stage]
  }
  // 历史记录始终描述本次试评，题目后续的发布或下架状态由题目列表展示。
  return { PASSED: job.repaired ? '修正后通过' : '试评通过', REVIEW: '请检查', ERROR: '未完成',
    UNKNOWN: '结果待确认', CANCELLED: '已停止', RUNNING: '', QUEUED: '' }[job.status]
}

// 每个错误解法只要在一个用例上确定失败就被拦截。没跑完和未做语义评分均保留为未确认。
export function probeSummary(answers: JobAnswer[], total: number) {
  const groups = new Map<string, Array<Probe & { sample: string }>>()
  for (const { probes, result } of answers) {
    for (const probe of probes ?? []) {
      const group = groups.get(probe.code) ?? []
      group.push({ ...probe, sample: result.name })
      groups.set(probe.code, group)
    }
  }
  return Array.from(groups, ([code, checks]) => {
    const failure = checks.find(p => p.status === 'FAILED')
    const unknown = checks.find(p => p.status === 'UNKNOWN')
    const status = failure ? 'caught' : unknown || checks.length !== total ? 'unknown' : 'escaped'
    const detail = failure ? failure.sample + ' · ' + failure.reason
      : unknown ? unknown.reason : status === 'escaped' ? '这份解法通过了全部用例，请核对判分要求。' : '试评尚未完成'
    return { code, name: checks[0]!.name, status, detail }
  })
}
